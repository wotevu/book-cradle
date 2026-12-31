package io.github.wotevu.bookcradle.stage

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import io.github.wotevu.bookcradle.core.Folders

actual fun keyName(number: Int): String =
    KeyEvent.keyCodeToString(number)
        .removePrefix("KEYCODE_")
        .replace('_', ' ')
        .lowercase()
        .replaceFirstChar { it.uppercase() }

actual fun freeSpace(): Long = Folders.files.toFile().usableSpace

@Composable
actual fun rememberBack(): () -> Unit {
    val owner = LocalOnBackPressedDispatcherOwner.current
    return { owner?.onBackPressedDispatcher?.onBackPressed() }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun AsTyped(content: @Composable () -> Unit) =
    InterceptPlatformTextInput(
        { request, next ->
            next.startInputMethod(
                object : PlatformTextInputMethodRequest {
                    override fun createInputConnection(outAttributes: EditorInfo) =
                        request.createInputConnection(outAttributes).also {
                            outAttributes.inputType =
                                outAttributes.inputType and
                                    InputType.TYPE_TEXT_FLAG_AUTO_CORRECT.inv() or
                                    InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        }
                }
            )
        },
        content,
    )
