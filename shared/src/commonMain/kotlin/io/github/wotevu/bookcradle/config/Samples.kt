package io.github.wotevu.bookcradle.config

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Api
import io.github.wotevu.bookcradle.core.Copies
import io.github.wotevu.bookcradle.core.Keep
import io.github.wotevu.bookcradle.core.Needs
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.fileSize
import io.github.wotevu.bookcradle.core.older
import io.github.wotevu.bookcradle.core.version
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.stringResource

/** Storage used by downloaded books. */
@Composable
internal fun Room() {
    val l by Copies.flow.collectAsStateWithLifecycle()
    fun size(kept: Boolean) =
        fileSize(l.filter { it.complete && it.kept == kept }.sumOf { it.bytes })
    ListRow(
        stringResource(Res.string.set_room),
        icon = Icons.server,
        about = stringResource(Res.string.lib_room_says, size(true), size(false)),
    )
}

@Composable
internal fun SignedIn() {
    var version by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { Work.run({ Api(Keep.server).version() }) { version = it } }
    val needs = Needs.FILTERS.version
    ListRow(
        stringResource(Res.string.set_signed_in_as, Keep.user),
        icon = Icons.server,
        about =
            listOfNotNull(
                    Keep.server,
                    version?.let { stringResource(Res.string.set_server_version, it) },
                    if (older(version, needs)) stringResource(Res.string.set_server_old, needs)
                    else null,
                )
                .joinToString("\n"),
    )
}
