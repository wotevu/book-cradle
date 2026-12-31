package io.github.wotevu.bookcradle.ui

import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.QuietPage
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.stringResource

/**
 * "Ask for fingerprint or PIN at start": the system prompt reports only success or failure. Asks
 * again after a minute away.
 */
object Gate {
    private var open = false
    private var away = 0L
    private var cover: View? = null

    fun check(a: Screen) {
        if (!S.askAtStart()) {
            open = true
            return
        }
        if (open && (away == 0L || SystemClock.elapsedRealtime() - away < 60_000)) {
            away = 0
            return
        }
        open = false
        if (cover?.context === a) return
        // Above every layer of the screen, including later ones. It has the page colour before the
        // first draw.
        val v =
            a.look { Locked { ask(a) } }
                .apply {
                    setBackgroundColor(AppThemes.palette().bg.toArgb())
                    elevation = a.dpf(30)
                }
        cover = v
        a.root.addView(v, frame())
        ask(a)
    }

    fun left(a: Screen) {
        if (open) away = SystemClock.elapsedRealtime()
        if (cover?.context === a) {
            a.root.removeView(cover)
            cover = null
        }
    }

    private fun ask(a: Screen) {
        question(
            a,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(r: BiometricPrompt.AuthenticationResult?) {
                    pass(a)
                }

                // A phone with no screen lock has nothing to ask for.
                override fun onAuthenticationError(code: Int, text: CharSequence?) {
                    if (code == BiometricPrompt.BIOMETRIC_ERROR_NO_DEVICE_CREDENTIAL) pass(a)
                }
            },
        )
    }

    /** The system prompt. Tests replace it. */
    internal var question: (Screen, BiometricPrompt.AuthenticationCallback) -> Unit = ::prompt

    internal fun prompt(a: Screen, answer: BiometricPrompt.AuthenticationCallback) {
        val b = BiometricPrompt.Builder(a).setTitle(say(Res.string.app_name))
        if (android.os.Build.VERSION.SDK_INT >= 30)
            b.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        else @Suppress("DEPRECATION") b.setDeviceCredentialAllowed(true)
        b.build().authenticate(CancellationSignal(), a.mainExecutor, answer)
    }

    private fun pass(a: Screen) {
        open = true
        away = 0
        cover?.let { (it.parent as? android.view.ViewGroup)?.removeView(it) }
        cover = null
    }
}

/** Covers the screen until authentication succeeds. */
@Composable
private fun Locked(onUnlock: () -> Unit) =
    Box(
        Modifier.fillMaxSize()
            .background(Look.colors.bg)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        Alignment.Center,
    ) {
        QuietPage(stringResource(Res.string.lock_title), stringResource(Res.string.lock_text)) {
            CradleButton(stringResource(Res.string.lock_open), onUnlock, icon = Icons.unlock)
        }
    }
