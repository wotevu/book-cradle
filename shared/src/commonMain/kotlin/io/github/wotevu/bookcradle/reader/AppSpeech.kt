package io.github.wotevu.bookcradle.reader

import io.github.wotevu.bookcradle.core.Aloud
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.Reciter
import io.github.wotevu.bookcradle.core.Rules
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.Stats
import io.github.wotevu.bookcradle.core.Voice
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.reader.menu.SpokenVoice

/**
 * A voice of the system. What it does is told to the [Heard] it was made with, on the screen's
 * thread.
 */
interface SystemVoice : Voice {
    interface Heard {
        fun started(id: String)

        fun finished(id: String)

        fun failed(id: String)
    }

    /** Follows the settings from the next piece on. [volume] is in percent. */
    fun tune(speed: Float, pitch: Float, voice: String, volume: Int)

    suspend fun voices(): List<SpokenVoice>

    /** Frees what it uses; the next piece starts it again. */
    fun rest()
}

/** Read aloud for systems where it lives as long as the app does. */
class AppSpeech(make: (SystemVoice.Heard) -> SystemVoice) : Speech, SystemVoice.Heard {
    val voice = make(this)
    override var reciter: Reciter? = null
        private set

    override val listeners = LinkedHashSet<Speech.Listener>()
    override var pages: (Int) -> IntArray? = { null }
    override val state
        get() = reciter?.state ?: Reciter.State.STOPPED

    override val loudest = 20
    override var volume = 20
        set(v) {
            field = v.coerceIn(0, loudest)
            tune()
            reciter?.again()
        }

    private val rebuild = { reciter?.rebuild() ?: Unit }

    /**
     * The rest of the app asks for read aloud through [Aloud] and others: from now on, this one.
     */
    fun open() {
        Aloud.stop = ::stop
        Aloud.rebuild = rebuild
        Aloud.on = { on }
        Stats.aloud = { state == Reciter.State.SPEAKING }
        Rules.spoken = rebuild
        S.listeners += settings
    }

    override fun start(s: Session, index: Int, letter: Int) {
        end()
        val r = Reciter(s, voice) { pages(it) }
        reciter = r
        r.onPiece = { c, p ->
            // The place is kept even when no screen is listening.
            if (listeners.isEmpty()) {
                val part = p.range.first / c.text.length.coerceAtLeast(1).toFloat()
                s.moved(c, p.range.first, s.percent(c.index, part))
            }
            listeners.toList().forEach { it.piece(c, p.range) }
        }
        r.onState = {
            if (reciter === r) {
                if (r.state == Reciter.State.STOPPED) end()
                changed()
            }
        }
        r.onProblem = { t -> listeners.toList().forEach { it.problem(t) } }
        tune()
        clock()
        r.begin(index, letter)
    }

    override fun stop() {
        if (reciter == null) return
        end()
        changed()
    }

    override fun say(word: String) {
        if (on) return
        voice.tune(1f, 1f, S.voice(), volume * 100 / loudest)
        voice.say(word, "word", true)
    }

    private fun changed() = listeners.toList().forEach { it.state() }

    private fun end() {
        val r = reciter ?: return
        reciter = null
        r.stop()
        r.session.send()
        timeUp?.cancel()
        voice.rest()
    }

    private fun tune() =
        voice.tune(S.speed() / 10f, S.pitch() / 10f, S.voice(), volume * 100 / loudest)

    private val settings: (Pref<*>) -> Unit = { p ->
        when (p) {
            S.speed,
            S.pitch,
            S.voice -> {
                tune()
                reciter?.again()
            }
            S.stopAfter,
            S.stopMinutes -> clock()
        }
    }

    private var timeUp: Work.Later? = null

    /** The sleep timer. */
    private fun clock() {
        timeUp?.cancel()
        if (S.stopAfter() && reciter != null)
            timeUp =
                Work.later(S.stopMinutes() * 60_000L) {
                    if (S.stopPauses()) reciter?.pause() else stop()
                }
    }

    override fun started(id: String) {
        reciter?.started(id)
    }

    override fun finished(id: String) {
        reciter?.finished(id)
    }

    override fun failed(id: String) {
        reciter?.failed(id)
    }
}
