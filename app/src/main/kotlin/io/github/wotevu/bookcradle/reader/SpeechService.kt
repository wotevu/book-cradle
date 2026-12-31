package io.github.wotevu.bookcradle.reader

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.IBinder
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import io.github.wotevu.bookcradle.R
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.Reciter
import io.github.wotevu.bookcradle.core.Rules
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.Voice
import io.github.wotevu.bookcradle.core.Work

/** Controls read-aloud from the page, the notification and the headset. */
object Speaker : Speech {
    var service: SpeechService? = null
    /** Set at app start. */
    lateinit var app: Context
    override val listeners = LinkedHashSet<Speech.Listener>()
    override var pages: (Int) -> IntArray? = { null }
    private var wanted: Triple<Session, Int, Int>? = null

    /** While still starting (between the tap and the first word) it already counts as on. */
    override val state
        get() =
            if (wanted != null || service?.starting == true) Reciter.State.LOADING
            else service?.reciter?.state ?: Reciter.State.STOPPED

    override val reciter
        get() = service?.reciter

    override fun start(s: Session, index: Int, letter: Int) {
        wanted = Triple(s, index, letter)
        service?.let { take(it) }
            ?: app.startForegroundService(Intent(app, SpeechService::class.java))
    }

    /** Speaks single words; it lives for one of them. */
    private var teller: TextToSpeech? = null

    override fun say(word: String) {
        if (on) return
        teller?.shutdown()
        var t: TextToSpeech? = null
        t =
            TextToSpeech(
                app,
                { code ->
                    Work.toScreen {
                        val v = t ?: return@toScreen
                        if (code != TextToSpeech.SUCCESS || v !== teller) return@toScreen
                        S.voice().let { name ->
                            try {
                                v.voices?.firstOrNull { it.name == name }?.let { v.voice = it }
                            } catch (_: RuntimeException) {}
                        }
                        v.speak(word, TextToSpeech.QUEUE_FLUSH, null, "word")
                    }
                },
                S.engine().ifEmpty { null },
            )
        teller = t
    }

    private val sound
        get() = app.getSystemService(AudioManager::class.java)

    override val loudest
        get() = sound.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    override var volume: Int
        get() = sound.getStreamVolume(AudioManager.STREAM_MUSIC)
        set(v) = sound.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0)

    fun take(s: SpeechService) {
        wanted?.let { (session, i, l) ->
            wanted = null
            s.speak(session, i, l)
        }
    }

    override fun stop() {
        wanted = null
        service?.end()
    }

    fun changed() = listeners.toList().forEach { it.state() }
}

class SpeechService : Service(), Voice {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var engine = ""
    var reciter: Reciter? = null
        private set

    var starting = false
        private set

    private lateinit var media: MediaSession
    private lateinit var audio: AudioManager
    private lateinit var wake: PowerManager.WakeLock
    private var focus: AudioFocusRequest? = null
    private var resumeLater = false
    private var waiting: (() -> Unit)? = null
    private val attributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        audio = getSystemService(AudioManager::class.java)
        wake =
            getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "bookcradle:voice")
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(
                NotificationChannel("voice", "Read aloud", NotificationManager.IMPORTANCE_LOW)
            )
        media =
            MediaSession(this, "bookcradle").apply {
                setCallback(
                    object : MediaSession.Callback() {
                        override fun onPlay() {
                            reciter?.resume()
                        }

                        override fun onPause() {
                            reciter?.pause()
                        }

                        override fun onSkipToNext() {
                            reciter?.step(1)
                        }

                        override fun onSkipToPrevious() {
                            reciter?.step(-1)
                        }

                        override fun onFastForward() {
                            reciter?.goChapter(1)
                        }

                        override fun onRewind() {
                            reciter?.goChapter(-1)
                        }

                        override fun onStop() = end()
                    }
                )
                setSessionActivity(
                    PendingIntent.getActivity(
                        this@SpeechService,
                        0,
                        Intent(this@SpeechService, ReaderActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        PendingIntent.FLAG_IMMUTABLE,
                    )
                )
            }
        registerReceiver(unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
        S.listeners += settings
        Speaker.service = this
        Rules.spoken = spoken
    }

    private val spoken: () -> Unit = { reciter?.rebuild() }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (android.os.Build.VERSION.SDK_INT >= 29)
            startForeground(1, note(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(1, note())
        when (i?.action) {
            "toggle" -> reciter?.toggle()
            "next" -> reciter?.step(1)
            "back" -> reciter?.step(-1)
            "stop" -> end()
            else -> Speaker.take(this)
        }
        if (reciter == null && i?.action != null) end()
        return START_NOT_STICKY
    }

    fun speak(s: Session, index: Int, letter: Int) {
        starting = true
        val before = reciter
        reciter = null
        before?.stop()
        val r = Reciter(s, this) { Speaker.pages(it) }
        reciter = r
        r.onPiece = { c, p ->
            if (!wake.isHeld) wake.acquire(4 * 3600_000L)
            // Save the reading position even when no screen is listening.
            if (Speaker.listeners.isEmpty())
                s.moved(
                    c,
                    p.range.first,
                    s.percent(c.index, p.range.first / c.text.length.coerceAtLeast(1).toFloat()),
                )
            Speaker.listeners.toList().forEach { it.piece(c, p.range) }
            show()
        }
        r.onState = {
            if (r.state == Reciter.State.STOPPED) {
                if (reciter === r) end()
            } else {
                if (r.state == Reciter.State.SPEAKING) hold()
                else if (r.state == Reciter.State.PAUSED && wake.isHeld) wake.release()
                show()
                Speaker.changed()
            }
        }
        r.onProblem = { t -> Speaker.listeners.toList().forEach { it.problem(t) } }
        media.isActive = true
        clock()
        prepare {
            starting = false
            if (askFocus()) r.begin(index, letter)
            else {
                Speaker.listeners.toList().forEach { it.problem("Another app is using the sound") }
                end()
            }
        }
        Speaker.changed()
    }

    // Speech engine

    private fun prepare(then: () -> Unit) {
        if (tts != null && ready && engine == S.engine()) {
            tune()
            then()
            return
        }
        waiting = then
        if (tts != null && engine == S.engine()) return
        tts?.shutdown()
        ready = false
        engine = S.engine()
        tts =
            TextToSpeech(
                this,
                { code ->
                    Work.toScreen {
                        if (code == TextToSpeech.SUCCESS) {
                            ready = true
                            tts?.setAudioAttributes(attributes)
                            tts?.setOnUtteranceProgressListener(progress)
                            tune()
                            waiting?.invoke()
                            waiting = null
                        } else {
                            Speaker.listeners.toList().forEach {
                                it.problem(
                                    "This phone has no voice installed. Android settings: Text-to-speech."
                                )
                            }
                            end()
                        }
                    }
                },
                engine.ifEmpty { null },
            )
    }

    private fun tune() {
        val t = tts ?: return
        t.setPitch((S.pitch() / 10f).coerceIn(.1f, 4f))
        t.setSpeechRate((S.speed() / 10f).coerceIn(.1f, 10f))
        val v = S.voice()
        if (v.isNotEmpty())
            try {
                t.voices?.firstOrNull { it.name == v }?.let { t.voice = it }
            } catch (_: RuntimeException) {}
    }

    private val progress =
        object : UtteranceProgressListener() {
            override fun onStart(id: String) = Work.toScreen { reciter?.started(id) }

            override fun onDone(id: String) = Work.toScreen { reciter?.finished(id) }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String) = Work.toScreen { reciter?.failed(id) }

            override fun onError(id: String, code: Int) = Work.toScreen { reciter?.failed(id) }
        }

    override fun say(text: String, id: String, first: Boolean) {
        val r =
            tts?.speak(
                text,
                if (first) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD,
                null,
                id,
            )
        if (r != TextToSpeech.SUCCESS) Work.toScreen { reciter?.failed(id) }
    }

    override fun silence(ms: Int, id: String) {
        tts?.playSilentUtterance(ms.toLong(), TextToSpeech.QUEUE_ADD, id)
    }

    override fun quiet() {
        tts?.stop()
    }

    fun engines(): List<Pair<String, String>> =
        tts?.engines?.map { it.name to it.label } ?: emptyList()

    fun voices(): List<android.speech.tts.Voice> =
        try {
            tts?.voices?.toList() ?: emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }

    private val settings: (Pref<*>) -> Unit = { p ->
        when (p) {
            S.pitch,
            S.speed,
            S.voice -> {
                tune()
                reciter?.again()
            }
            S.engine -> {
                val r = reciter
                r?.pause()
                prepare { r?.resume() }
            }
            S.stopAfter,
            S.stopMinutes -> clock()
        }
    }

    // Audio focus, headset, sleep timer

    private fun askFocus(): Boolean {
        if (S.noFocus()) return true
        val f =
            focus
                ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attributes)
                    .setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener { change ->
                        when (change) {
                            AudioManager.AUDIOFOCUS_LOSS -> {
                                resumeLater = false
                                reciter?.pause()
                            }
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                                if (reciter?.state == Reciter.State.SPEAKING) {
                                    resumeLater = true
                                    reciter?.pause()
                                }
                            AudioManager.AUDIOFOCUS_GAIN ->
                                if (resumeLater) {
                                    resumeLater = false
                                    reciter?.resume()
                                }
                        }
                    }
                    .build()
                    .also { focus = it }
        return audio.requestAudioFocus(f) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun hold() {
        if (!wake.isHeld) wake.acquire(4 * 3600_000L)
        if (!resumeLater) askFocus()
    }

    private val unplugged =
        object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                reciter?.pause()
            }
        }

    private var timeUp: Work.Later? = null

    private fun clock() {
        timeUp?.cancel()
        if (S.stopAfter())
            timeUp =
                Work.later(S.stopMinutes() * 60_000L) {
                    if (S.stopPauses()) reciter?.pause() else end()
                }
    }

    // Notification and media session

    private fun show() {
        val r = reciter ?: return
        val speaking = r.state == Reciter.State.SPEAKING || r.state == Reciter.State.LOADING
        media.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_STOP or
                        PlaybackState.ACTION_FAST_FORWARD or
                        PlaybackState.ACTION_REWIND
                )
                .setState(
                    if (speaking) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    1f,
                )
                .build()
        )
        media.setMetadata(
            MediaMetadata.Builder()
                .putString(
                    MediaMetadata.METADATA_KEY_TITLE,
                    r.chapter?.let { r.session.chapterName(it.index) } ?: r.session.book.title,
                )
                .putString(MediaMetadata.METADATA_KEY_ARTIST, r.session.book.title)
                .build()
        )
        getSystemService(NotificationManager::class.java).notify(1, note())
    }

    private fun button(icon: Int, name: String, action: String) =
        Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(this, icon),
                name,
                PendingIntent.getService(
                    this,
                    action.hashCode(),
                    Intent(this, SpeechService::class.java).setAction(action),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()

    private fun note(): Notification {
        val r = reciter
        val paused = r?.state == Reciter.State.PAUSED
        return Notification.Builder(this, "voice")
            .setSmallIcon(R.drawable.ic_speak)
            .setContentTitle(
                r?.chapter?.let { r.session.chapterName(it.index) }
                    ?: r?.session?.book?.title
                    ?: "Read aloud"
            )
            .setContentText(r?.session?.book?.title ?: "")
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, ReaderActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE,
                )
            )
            .setOngoing(!paused)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setShowWhen(false)
            .addAction(button(R.drawable.ic_rewind, "Back", "back"))
            .addAction(
                button(
                    if (paused) R.drawable.ic_play else R.drawable.ic_pause,
                    if (paused) "Play" else "Pause",
                    "toggle",
                )
            )
            .addAction(button(R.drawable.ic_forward, "Next", "next"))
            .addAction(button(R.drawable.ic_stop, "Stop", "stop"))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(media.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    fun end() {
        val r = reciter
        reciter = null
        starting = false
        r?.stop()
        r?.session?.send()
        timeUp?.cancel()
        focus?.let { audio.abandonAudioFocusRequest(it) }
        if (wake.isHeld) wake.release()
        media.isActive = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        if (Speaker.service === this) Speaker.service = null // a new start gets a new service
        Speaker.changed()
    }

    override fun onDestroy() {
        S.listeners -= settings
        if (Rules.spoken === spoken) Rules.spoken = {}
        unregisterReceiver(unplugged)
        tts?.shutdown()
        tts = null
        media.release()
        if (wake.isHeld) wake.release()
        if (Speaker.service === this) Speaker.service = null
        Speaker.changed()
        super.onDestroy()
    }
}
