package io.github.wotevu.bookcradle.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.wotevu.bookcradle.CradleWindow
import io.github.wotevu.bookcradle.core.Db
import io.github.wotevu.bookcradle.stage.Backs
import kotlinx.coroutines.runBlocking

fun main() {
    DesktopFolders.open()
    openDesktop()
    application {
        fun leave() {
            runBlocking { Db.close() }
            exitApplication()
        }
        Window(
            ::leave,
            rememberWindowState(width = 1100.dp, height = 800.dp),
            title = "Book Cradle",
            onKeyEvent = {
                it.type == KeyEventType.KeyDown && it.key == Key.Escape && Backs.back()
            },
        ) {
            CradleWindow(remember { DesktopStage(::leave) { window } })
        }
    }
}
