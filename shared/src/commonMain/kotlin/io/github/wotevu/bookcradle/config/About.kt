package io.github.wotevu.bookcradle.config

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.Dictionaries
import io.github.wotevu.bookcradle.core.appVersion
import io.github.wotevu.bookcradle.look.AppMark
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.NightBand
import io.github.wotevu.bookcradle.res.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Bundled fonts, each with its license file. */
private val fonts =
    listOf(
        "Lora" to "Lora-OFL.txt",
        "Literata" to "Literata-OFL.txt",
        "Atkinson Hyperlegible" to "Atkinson-OFL.txt",
    )
/** Libraries the app is built with under the MIT License, each with its license file. */
private val small =
    listOf("foliate-js" to "John Factotum", "Ksoup" to "Fleek Soft, Jonathan Hedley")
/** Libraries the app is built with under the Apache License 2.0. */
private val parts =
    listOf(
        "AndroidX, Jetpack Compose, Room, WorkManager" to Res.string.set_by_android,
        "Kotlin, Coroutines, Markdown" to Res.string.set_by_kotlin,
        "OkHttp, Okio" to Res.string.set_by_square,
        "Coil" to Res.string.set_by_coil,
    )

/** About screen: the app, its version, what is new, and credits. */
@Composable
internal fun About(ways: SettingsWays) = Column {
    val scope = rememberCoroutineScope()
    val page = Modifier.padding(horizontal = EDGE)
    val list = Modifier.padding(horizontal = BESIDE)
    NightBand {
        AppMark(
            92.dp,
            Modifier.padding(top = 22.dp).align(Alignment.CenterHorizontally),
            ground = false,
        )
        Text(
            stringResource(Res.string.app_name),
            Modifier.padding(top = 10.dp).align(Alignment.CenterHorizontally),
            style = Look.type.page,
        )
        Text(
            stringResource(Res.string.set_version, appVersion),
            Modifier.padding(bottom = 26.dp).align(Alignment.CenterHorizontally),
            Look.colors.soft,
            style = Look.type.small,
        )
    }
    Text(stringResource(Res.string.set_about_text), page.padding(top = 16.dp))
    Over(stringResource(Res.string.set_whats_new), list)
    Text(stringResource(Res.string.set_news), page.padding(top = 4.dp))
    Over(stringResource(Res.string.set_fonts), list)
    Column(list) {
        fonts.forEachIndexed { i, (name, file) ->
            if (i > 0) Between()
            ListRow(
                name,
                about = stringResource(Res.string.set_ofl),
                onClick = {
                    scope.launch {
                        val text = Res.readBytes("files/fonts/$file").decodeToString()
                        ways.ask(Ask.Paper(name, text))
                    }
                },
            ) {
                Further()
            }
        }
    }
    Over(stringResource(Res.string.set_dictionaries), list)
    Column(list) {
        Dictionaries.offers.forEachIndexed { i, o ->
            if (i > 0) Between()
            ListRow(
                o.name,
                about = stringResource(o.license),
                onClick = {
                    scope.launch {
                        val text = Res.readBytes("files/dictionaries/${o.id}.txt").decodeToString()
                        ways.ask(Ask.Paper(o.name, text))
                    }
                },
            ) {
                Further()
            }
        }
    }
    Over(stringResource(Res.string.set_built_with), list)
    Column(list) {
        parts.forEachIndexed { i, (name, by) ->
            if (i > 0) Between()
            ListRow(name, about = stringResource(by))
        }
        for ((name, by) in small) {
            Between()
            ListRow(
                name,
                about = by,
                onClick = {
                    scope.launch {
                        val file = "files/licenses/${name.lowercase()}.txt"
                        ways.ask(Ask.Paper(name, Res.readBytes(file).decodeToString()))
                    }
                },
            ) {
                Further()
            }
        }
    }
    Text(
        stringResource(Res.string.set_apache),
        page.padding(top = 8.dp),
        Look.colors.soft,
        style = Look.type.small,
    )
}
