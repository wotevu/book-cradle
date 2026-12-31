package io.github.wotevu.bookcradle.config

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.Api
import io.github.wotevu.bookcradle.core.Crashes
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Title
import io.github.wotevu.bookcradle.stage.LocalStage
import org.jetbrains.compose.resources.stringResource

private const val ISSUES = "https://github.com/wotevu/book-cradle/issues/new"

/** Longer addresses are refused there. The first lines of a crash say the most. */
private const val MOST = 3000

/** A new issue with the report already in it; the user still has to send it. */
internal fun issue(report: String): String {
    val kind = report.substringAfter("\n\n").lineSequence().first().substringBefore(':').trim()
    val text =
        "What were you doing when it happened?\n\n\n\n```\n${report.take(MOST).trimEnd()}\n```\n"
    return "$ISSUES?labels=bug&title=${Api.encode("Crash: " + kind.substringAfterLast('.'))}" +
        "&body=${Api.encode(text)}"
}

/** The last crash, to look through and send, or to delete. */
@Composable
internal fun CrashReport(close: () -> Unit) {
    val report = remember { Crashes.last() } ?: return
    val links = LocalUriHandler.current
    val stage = LocalStage.current
    Title(stringResource(Res.string.crash_title))
    Text(stringResource(Res.string.crash_about), color = Look.colors.soft)
    Column(Modifier.fillMaxWidth().padding(top = 18.dp), Arrangement.spacedBy(8.dp)) {
        CradleButton(
            stringResource(Res.string.crash_github),
            { links.openUri(issue(report)) },
            Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            CradleButton(
                stringResource(Res.string.delete),
                {
                    Crashes.forget()
                    close()
                },
                Modifier.weight(1f),
                ButtonKind.TONAL,
            )
            CradleButton(
                stringResource(Res.string.words_share),
                { stage?.share(report) },
                Modifier.weight(1f),
                ButtonKind.TONAL,
            )
        }
    }
    Text(
        report,
        Modifier.padding(top = 18.dp),
        Look.colors.soft,
        style = Look.type.tiny,
    )
}
