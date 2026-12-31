package io.github.wotevu.bookcradle.desktop

import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.beside
import io.github.wotevu.bookcradle.reader.SystemVoice
import io.github.wotevu.bookcradle.reader.menu.SpokenVoice
import java.io.IOException
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread
import kotlinx.coroutines.withContext

/** A program of the system that speaks one text and then ends. */
internal interface Speaking {
    fun command(text: String, speed: Float, pitch: Float, voice: String, volume: Int): List<String>

    fun voices(): List<SpokenVoice>
}

/** The voices of Mac and Linux: a program is started for each piece. */
internal class CommandVoice(
    private val heard: SystemVoice.Heard,
    private val program: Speaking,
) : SystemVoice {
    private class Piece(val id: String, val command: List<String>, val pause: Long, val run: Int)

    private val line = LinkedBlockingQueue<Piece>()
    @Volatile private var run = 0
    @Volatile private var process: Process? = null
    private var set: (String) -> List<String> = { program.command(it, 1f, 1f, "", 100) }

    init {
        thread(isDaemon = true, name = "voice") { while (true) speak(line.take()) }
    }

    private fun speak(p: Piece) {
        fun tell(what: (String) -> Unit) = Work.toScreen { if (p.run == run) what(p.id) }
        if (p.run != run) return
        if (p.pause > 0) {
            Thread.sleep(p.pause)
            return
        }
        try {
            process = ProcessBuilder(p.command).start()
            tell(heard::started)
            val code = process!!.waitFor()
            tell(if (code == 0) heard::finished else heard::failed)
        } catch (_: IOException) {
            tell(heard::failed)
        }
        process = null
    }

    override fun say(text: String, id: String, first: Boolean) {
        if (first) quiet()
        line += Piece(id, set(text), 0, run)
    }

    override fun silence(ms: Int, id: String) {
        line += Piece(id, emptyList(), ms.toLong(), run)
    }

    override fun quiet() {
        run++
        line.clear()
        process?.destroy()
    }

    override fun tune(speed: Float, pitch: Float, voice: String, volume: Int) {
        set = { program.command(it, speed, pitch, voice, volume) }
    }

    override suspend fun voices() =
        withContext(beside) {
            try {
                program.voices()
            } catch (_: IOException) {
                emptyList()
            }
        }

    override fun rest() = quiet()
}

private fun lines(vararg command: String) =
    ProcessBuilder(*command).redirectErrorStream(true).start().inputStream.bufferedReader().use {
        it.readLines()
    }

/** "say" of the Mac. */
internal object MacVoices : Speaking {
    override fun command(
        text: String,
        speed: Float,
        pitch: Float,
        voice: String,
        volume: Int,
    ) =
        listOf("say", "-r", "${(175 * speed).toInt()}") +
            (if (voice.isEmpty()) emptyList() else listOf("-v", voice)) +
            listOf("--", "[[volm ${volume / 100f}]] $text")

    /** "Samantha en_US # Hello! My name is Samantha." */
    override fun voices() =
        lines("say", "-v", "?").mapNotNull { l ->
            Regex("(.+?)\\s+([a-z]{2,3}_\\w+)\\s+#.*").matchEntire(l)?.let {
                SpokenVoice(it.groupValues[1], language(it.groupValues[2]), false)
            }
        }
}

/** "spd-say" of the speech service that most Linux desktops have. */
internal object LinuxVoices : Speaking {
    private fun percent(by: Float) = "${((by - 1) * 100).toInt().coerceIn(-100, 100)}"

    override fun command(
        text: String,
        speed: Float,
        pitch: Float,
        voice: String,
        volume: Int,
    ) =
        listOf("spd-say", "--wait", "-r", percent(speed), "-p", percent(pitch)) +
            listOf("-i", "${volume * 2 - 100}") +
            (if (voice.isEmpty()) emptyList() else listOf("-y", voice)) +
            listOf("--", text)

    /** A table: name, language, variant. */
    override fun voices() =
        lines("spd-say", "-L").drop(1).mapNotNull { l ->
            val w = l.trim().split(Regex("\\s{2,}"))
            if (w.size < 2) null else SpokenVoice(w[0], language(w[1]), false)
        }
}

private fun language(code: String) =
    java.util.Locale.forLanguageTag(code.replace('_', '-')).displayName
