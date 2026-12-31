package io.github.wotevu.bookcradle.shell

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.BackHandler
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.getString

/**
 * Lets Back leave a secondary screen, on systems where the navigation does not hear of Back by
 * itself. Composed before the screens, so that these are asked first.
 */
@Composable internal expect fun WayBack(nav: NavHostController)

/** Whether Back can leave the app on this system. */
internal expect val backLeaves: Boolean

/** Back leaves the app only when it is pressed twice; the first time says so in [passing]. */
@Composable
internal fun TwiceToLeave(on: Boolean, passing: SnackbarHostState) {
    val scope = rememberCoroutineScope()
    var sure by remember { mutableStateOf(false) }
    BackHandler(on && backLeaves && !sure) {
        sure = true
        scope.launch {
            try {
                passing.currentSnackbarData?.dismiss()
                withTimeoutOrNull(2_000) {
                    passing.showSnackbar(
                        getString(Res.string.back_again),
                        duration = SnackbarDuration.Indefinite,
                    )
                }
            } finally {
                sure = false
            }
        }
    }
}
