package io.github.wotevu.bookcradle.reader

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import io.github.wotevu.bookcradle.core.S
import kotlin.math.abs

/**
 * Plays the [Rustle] while a page moves. Uses the media volume, so it is audible on a silenced
 * phone too.
 */
object Sounds {
    private const val RATE = 44100
    private const val STEP = 256
    @Volatile private var speed = 0f
    @Volatile private var last = 0L
    @Volatile private var landed = false
    private var thread: Thread? = null

    /**
     * Setting is 0 to 100. Squared because hearing is logarithmic, which gives finer steps at the
     * quiet end.
     */
    fun gain(setting: Int): Float {
        val x = setting.coerceIn(0, 100) / 100f
        return x * x
    }

    /** The page is moving at [pages] per second. */
    fun move(pages: Float) {
        speed = abs(pages)
        last = SystemClock.uptimeMillis()
        wake()
    }

    /** The page has stopped. */
    fun land() {
        speed = 0f
        landed = true
        last = SystemClock.uptimeMillis()
        wake()
    }

    @Synchronized
    private fun wake() {
        if (thread == null)
            thread =
                Thread(::play, "paper").apply {
                    priority = Thread.MAX_PRIORITY
                    start()
                }
    }

    @Synchronized
    private fun over(): Boolean {
        if (SystemClock.uptimeMillis() - last < 400) return false
        thread = null
        return true
    }

    private fun play() {
        val track =
            try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(
                        maxOf(
                            AudioTrack.getMinBufferSize(
                                RATE,
                                AudioFormat.CHANNEL_OUT_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                            ),
                            STEP * 4,
                        )
                    )
                    .build()
            } catch (_: RuntimeException) {
                synchronized(this) { thread = null }
                return
            }
        val rustle = Rustle(RATE, SystemClock.uptimeMillis())
        val part = FloatArray(STEP)
        val out = ShortArray(STEP)
        try {
            track.play()
            do {
                if (landed) {
                    landed = false
                    rustle.land()
                }
                // A resting finger sends no updates, so go silent.
                rustle.fill(part, if (SystemClock.uptimeMillis() - last > 50) 0f else speed)
                val g = gain(S.turnSoundLevel()) * 32767
                for (i in part.indices) out[i] =
                    (part[i] * g).toInt().coerceIn(-32768, 32767).toShort()
                if (track.write(out, 0, STEP) < 0) break
            } while (!rustle.quiet || !over())
        } catch (_: IllegalStateException) {} finally {
            track.release()
            synchronized(this) { if (thread === Thread.currentThread()) thread = null }
        }
    }
}
