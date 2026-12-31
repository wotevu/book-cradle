package io.github.wotevu.bookcradle.desktop

import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.reader.menu.voiceList
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Handed
import io.github.wotevu.bookcradle.stage.Picked
import io.github.wotevu.bookcradle.stage.WindowStage
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.io.IOException
import java.net.URLConnection
import okio.BufferedSink
import okio.Path
import okio.buffer
import okio.sink
import okio.use

/** The app on Windows, Mac and Linux. [window] owns the file dialogs. */
class DesktopStage(private val leave: () -> Unit, private val window: () -> Frame?) :
    WindowStage() {
    private fun ask(mode: Int, name: String? = null): File? {
        val d = FileDialog(window(), "", mode)
        if (name != null) d.file = name
        d.isVisible = true
        return d.files.firstOrNull()
    }

    override fun pick(type: String, done: (Picked) -> Unit) {
        val f = ask(FileDialog.LOAD) ?: return
        val kind = URLConnection.guessContentTypeFromName(f.name) ?: "application/octet-stream"
        Work.run({ Picked(f.name, kind, f.readBytes()) }, ::failed, done)
    }

    override fun save(name: String, type: String, data: () -> ByteArray) {
        val f = ask(FileDialog.SAVE, name) ?: return
        Work.run({ f.writeBytes(data()) }, ::failed)
    }

    override fun saveLarge(
        name: String,
        begun: () -> Unit,
        write: suspend (BufferedSink) -> Unit,
        fail: (Exception) -> Unit,
        done: () -> Unit,
    ) {
        val f = ask(FileDialog.SAVE, name) ?: return
        begun()
        Work.run(
            {
                try {
                    f.sink().buffer().use { write(it) }
                } catch (e: Exception) {
                    // A partial file with the right name is worse than none.
                    f.delete()
                    throw e
                }
            },
            fail,
        ) {
            done()
        }
    }

    override fun copy(text: String) =
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)

    /** There is no common way to share on a computer: a text is copied, files are saved. */
    override fun share(text: String) = copy(text)

    override fun share(files: List<Handed>, title: String?, fail: (Exception) -> Unit) =
        files.forEach { f ->
            Work.run({ f.read() }, fail) { data -> save(f.name, f.type) { data } }
        }

    override fun outside(file: Path, share: Boolean) =
        try {
            Desktop.getDesktop().open(if (share) file.toFile().parentFile else file.toFile())
        } catch (e: IOException) {
            failed(e)
        }

    override val speech
        get() = io.github.wotevu.bookcradle.desktop.speech

    override fun voices() =
        Work.run({ speech.voice.voices() }, ::failed) { l ->
            voiceList(emptyList(), l.sortedWith(compareBy({ it.language }, { it.name })))
        }

    override fun exit() = leave()

    private fun failed(e: Exception) = toast(e.message ?: say(Res.string.did_not_work))
}
