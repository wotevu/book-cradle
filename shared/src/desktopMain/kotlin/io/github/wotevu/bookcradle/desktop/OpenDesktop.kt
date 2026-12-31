package io.github.wotevu.bookcradle.desktop

import coil3.PlatformContext
import io.github.wotevu.bookcradle.core.Fetcher
import io.github.wotevu.bookcradle.core.Folders
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.databaseIn
import io.github.wotevu.bookcradle.core.noteCrashes
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.openApp
import io.github.wotevu.bookcradle.reader.AppSpeech
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

/** Opens what is kept in the folders of [DesktopFolders], before the window is shown. */
fun openDesktop() {
    val files = Folders.files
    noteCrashes(System.getProperty("os.name") + " " + System.getProperty("os.version"))
    runBlocking {
        openApp(DesktopFolders::kept, FileVault((files / "key").toFile())) {
            databaseIn("$files")
        }
    }
    Covers.open(PlatformContext.INSTANCE)
    speech.open()
    Fetcher.open(wifi = { true }) { Work.run({ download() }) }
}

/** Read aloud with the voices of this computer. */
val speech by lazy {
    val os = System.getProperty("os.name").lowercase()
    AppSpeech { heard ->
        when {
            os.startsWith("windows") -> WindowsVoice(heard)
            os.startsWith("mac") -> CommandVoice(heard, MacVoices)
            else -> CommandVoice(heard, LinuxVoices)
        }
    }
}

/** Downloads go on as long as the app runs. */
private suspend fun download() {
    var round = 0
    while (!Fetcher.run(round, { false }, { _, _, _ -> }, { _, _ -> })) {
        delay((1 shl minOf(round, 5)).minutes)
        round++
    }
}
