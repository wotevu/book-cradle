package io.github.wotevu.bookcradle.library

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import io.github.wotevu.bookcradle.core.BadBook
import io.github.wotevu.bookcradle.core.Files
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.book
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.QuietPage
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.ui.lookAtPhone
import okio.Path.Companion.toOkioPath
import org.jetbrains.compose.resources.stringResource

/**
 * "Open with" from another app: imports the file and passes it to the reader, which also asks for
 * the fingerprint if enabled.
 */
class OpenFile : ComponentActivity() {
    /** Error message, once opening has failed. */
    private var wrong by mutableStateOf<String?>(null)

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        lookAtPhone()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            BookCradleTheme {
                val light = Look.colors.light
                SideEffect {
                    WindowCompat.getInsetsController(window, window.decorView).run {
                        isAppearanceLightStatusBars = light
                        isAppearanceLightNavigationBars = light
                    }
                }
                Opening(wrong, ::finish)
            }
        }
        val from = intent.data ?: return finish()
        Work.run(
            {
                val f = PhoneFiles.bring(this, from, intent.type)
                try {
                    Files.book(f)
                } catch (e: BadBook) {
                    LocalFiles.discard(f.toOkioPath())
                    throw e
                }
            },
            ::failed,
        ) { b ->
            if (isFinishing || isDestroyed) return@run
            // Start in the app's own task and reuse an open reader: two readers would share one
            // voice and one open book.
            startActivity(
                Intent(this, ReaderActivity::class.java)
                    .putExtra("book", b.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
            finish()
        }
    }

    /** Errors caused by the other app must not crash this one. */
    private fun failed(e: Exception) {
        wrong =
            if (e is SecurityException) say(Res.string.open_refused)
            else e.message ?: e.javaClass.simpleName
    }
}

/** The app logo animates until the book is ready or opening fails. */
@Composable
private fun Opening(wrong: String?, onClose: () -> Unit) =
    Box(
        Modifier.fillMaxSize()
            .background(Look.colors.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        Alignment.Center,
    ) {
        val waiting = stringResource(Res.string.open_waiting)
        if (wrong == null)
            AppMark(112.dp, Modifier.semantics { contentDescription = waiting }, rocking = true)
        else
            QuietPage(stringResource(Res.string.open_failed), wrong) {
                CradleButton(
                    stringResource(Res.string.reader_close),
                    onClose,
                    kind = ButtonKind.TONAL,
                )
            }
    }
