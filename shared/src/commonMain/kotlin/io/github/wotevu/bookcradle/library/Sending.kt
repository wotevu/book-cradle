package io.github.wotevu.bookcradle.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.Bar
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.reader.menu.Over
import io.github.wotevu.bookcradle.reader.menu.SheetBody
import io.github.wotevu.bookcradle.reader.menu.SheetTitle
import io.github.wotevu.bookcradle.reader.menu.sheet
import io.github.wotevu.bookcradle.reader.menu.tell
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okio.IOException
import okio.Path
import org.jetbrains.compose.resources.stringResource

/** Upload progress: file [nth] of [of], and percent sent. */
data class SendState(val name: String, val nth: Int, val of: Int, val part: Int? = null)

/** Uploads files to the server's bookdrop one by one and reports the result. */
class Sending(
    private val a: Stage,
    private val api: Api?,
    private val files: List<Path>,
    private val problem: (Exception) -> Unit,
) {
    @Volatile private var stopped = false
    @Volatile private var call: Transfer? = null
    private val now = MutableStateFlow(SendState(files.firstOrNull()?.name ?: "", 1, files.size))

    fun start() {
        val api = api ?: return NeedServer.tell(a, say(Res.string.send_needs_server))
        // Only the button closes it: an outside touch or Back would stop the upload unintentionally
        // or leave it running unseen.
        val over =
            a.sheet(firm = true) {
                SendSheet(now) {
                    stopped = true
                    call?.cancel()
                    close()
                }
            }
        val sent = ArrayList<Path>()
        val failed = ArrayList<Pair<Path, String>>()
        Work.run(
            {
                for ((i, f) in files.withIndex()) {
                    if (stopped) break
                    now.value = SendState(f.name, i + 1, files.size)
                    try {
                        one(api, f)
                        sent += f
                    } catch (e: SignedOut) {
                        throw e
                    } catch (e: IOException) {
                        if (stopped) break
                        failed += f to NeedServer.said(e)
                        // Do not retry an unreachable server for every file.
                        if (e !is ServerError && disk.exists(f)) break
                    }
                }
            },
            { e ->
                over.close()
                if (!a.gone) problem(e)
            },
        ) {
            over.close()
            if (!a.gone) tell(sent, failed)
        }
    }

    private suspend fun one(api: Api, f: Path) =
        api.addBook(
            f.name,
            (disk.metadataOrNull(f)?.size ?: 0),
            { disk.source(f) },
            {
                call = it
                if (stopped) it.cancel()
            },
        ) { have, all ->
            now.value = now.value.copy(part = if (all <= 0) 100 else (have * 100 / all).toInt())
        }

    private fun tell(sent: List<Path>, failed: List<Pair<Path, String>>) {
        if (stopped && sent.isEmpty() && failed.isEmpty())
            return a.toast(say(Res.string.send_nothing))
        val good =
            when (sent.size) {
                0 -> null
                1 -> say(Res.string.lib_in_inbox, sent[0].name)
                else -> say(Res.plurals.send_in_inbox, sent.size, sent.size)
            }
        val rest = files.size - sent.size - failed.size
        a.tell(
            say(Res.string.send_to_server),
            (listOf(good) +
                    failed.map { (f, why) -> say(Res.string.send_failed, f.name, why) } +
                    if (rest > 0) say(Res.plurals.send_rest, rest, rest) else null)
                .filterNotNull()
                .joinToString("\n\n"),
        )
    }
}

/** The current upload and a cancel button. */
@Composable
fun Over.SendSheet(states: StateFlow<SendState>, onCancel: () -> Unit) {
    val s by states.collectAsStateWithLifecycle()
    SheetBody(
        head = { SheetTitle(stringResource(Res.string.send_to_server)) },
        foot = {
            CradleButton(
                stringResource(Res.string.cancel),
                onCancel,
                Modifier.weight(1f),
                ButtonKind.TONAL,
            )
        },
    ) {
        Text(s.name, style = Look.type.strong, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Bar((s.part ?: 0) / 100f, Modifier.padding(top = 14.dp, bottom = 8.dp))
        val nth = if (s.of > 1) stringResource(Res.string.send_nth, s.nth, s.of) else null
        val part =
            s.part?.let {
                if (it < 100) stringResource(Res.string.percent, it)
                else stringResource(Res.string.send_waiting)
            }
        Text(
            if (nth != null && part != null) stringResource(Res.string.two_things, nth, part)
            else nth ?: part ?: "",
            Modifier.fillMaxWidth(),
            Look.colors.soft,
            style = Look.type.small,
        )
    }
}
