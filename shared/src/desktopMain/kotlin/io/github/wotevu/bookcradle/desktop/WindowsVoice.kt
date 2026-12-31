package io.github.wotevu.bookcradle.desktop

import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.reader.SystemVoice
import io.github.wotevu.bookcradle.reader.menu.SpokenVoice
import java.io.BufferedWriter
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.io.path.deleteIfExists
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The voices of Windows. Java cannot reach them, so a small script of Windows' own shell speaks and
 * tells what it does. [silent]: everything but the sound, for tests.
 */
internal class WindowsVoice(
    private val heard: SystemVoice.Heard,
    private val silent: Boolean = false,
) : SystemVoice {
    private var process: Process? = null
    private var orders: BufferedWriter? = null
    private var tuned = ""

    private val found = ArrayList<SpokenVoice>()
    private var asked: CompletableDeferred<List<SpokenVoice>>? = null

    @Synchronized
    private fun order(line: String) {
        try {
            val w = orders ?: begin()
            w.write(line)
            w.newLine()
            w.flush()
        } catch (_: IOException) {
            // It ended without being asked to; the next order starts it again.
            rest()
        }
    }

    private fun begin(): BufferedWriter {
        val script = Files.createTempFile("book-cradle-voice", ".ps1")
        javaClass.getResourceAsStream("/speech/windows.ps1")!!.use {
            Files.copy(it, script, StandardCopyOption.REPLACE_EXISTING)
        }
        val command =
            listOf("powershell", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass") +
                listOf("-File", "$script") +
                if (silent) listOf("-Silent") else emptyList()
        val p = ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        process = p
        thread(isDaemon = true, name = "voice") {
            p.inputStream.bufferedReader().forEachLine(::told)
            script.deleteIfExists()
        }
        return p.outputStream.bufferedWriter().also {
            orders = it
            if (tuned.isNotEmpty()) it.write("$tuned\n")
        }
    }

    private fun told(line: String) {
        val w = line.split(' ')
        when (w[0]) {
            "started" -> Work.toScreen { heard.started(w[1]) }
            "finished" -> Work.toScreen { heard.finished(w[1]) }
            "failed" -> Work.toScreen { heard.failed(w[1]) }
            "voice" ->
                found +=
                    SpokenVoice(
                        String(Base64.getDecoder().decode(w[1])),
                        Locale.forLanguageTag(w[2]).displayName,
                        internet = false,
                    )
            "voices" -> {
                asked?.complete(found.toList())
                found.clear()
            }
        }
    }

    private fun pack(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())

    override fun say(text: String, id: String, first: Boolean) {
        if (first) order("quiet")
        order("say $id ${pack(text)}")
        if (process?.isAlive != true) Work.toScreen { heard.failed(id) }
    }

    override fun silence(ms: Int, id: String) = order("silence $id $ms")

    override fun quiet() {
        if (process != null) order("quiet")
    }

    override fun tune(speed: Float, pitch: Float, voice: String, volume: Int) {
        // Windows counts from -10 to 10, a third of the usual speed to three times that.
        val rate = (10 * ln(speed.coerceAtLeast(.1f)) / ln(3f)).roundToInt().coerceIn(-10, 10)
        val high = ((pitch - 1) * 50).roundToInt().coerceIn(-50, 50)
        tuned = "tune $rate $high $volume ${pack(voice)}"
        if (process != null) order(tuned)
    }

    override suspend fun voices(): List<SpokenVoice> {
        val a = CompletableDeferred<List<SpokenVoice>>()
        asked = a
        order("voices")
        return withTimeoutOrNull(15_000) { a.await() } ?: emptyList()
    }

    @Synchronized
    override fun rest() {
        try {
            orders?.close()
        } catch (_: IOException) {}
        orders = null
        process?.destroy()
        process = null
    }
}
