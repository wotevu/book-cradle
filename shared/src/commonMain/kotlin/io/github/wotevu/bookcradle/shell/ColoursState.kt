package io.github.wotevu.bookcradle.shell

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.AppTheme
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.DayNight
import io.github.wotevu.bookcradle.look.Palette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A theme with its current colours, including the accent colour and AMOLED settings. */
@Immutable data class ThemeItem(val theme: AppTheme, val palette: Palette)

/** State of the colour screen. [accent] is 0 for the theme's own. */
@Immutable
data class ColoursState(
    val themes: List<ThemeItem>,
    val chosen: AppTheme,
    val day: AppTheme,
    val night: AppTheme,
    val isNight: Boolean,
    val follow: Boolean,
    val accent: Int,
    val black: Boolean,
    val paper: Boolean,
) {
    companion object {
        fun now() =
            ColoursState(
                AppThemes.all.map { ThemeItem(it, AppThemes.dressed(it)) },
                AppThemes.chosen(),
                AppThemes.of(S.dayTheme()),
                AppThemes.of(S.nightTheme()),
                S.appNight(),
                S.followPhone(),
                S.accent(),
                S.amoled(),
                S.eink(),
            )
    }
}

/** Every change is stored as a setting at once, so there is nothing to save. */
class ColoursViewModel : ViewModel() {
    private val now = MutableStateFlow(ColoursState.now())
    val state: StateFlow<ColoursState> = now.asStateFlow()
    private val set: (Pref<*>) -> Unit = { now.value = ColoursState.now() }

    init {
        S.listeners += set
    }

    override fun onCleared() {
        S.listeners -= set
    }

    fun choose(t: AppTheme) = DayNight.choose(t)

    fun half(night: Boolean, t: AppTheme) = if (night) DayNight.byNight(t) else DayNight.byDay(t)

    fun wear(night: Boolean) = DayNight.now(night)

    fun follow(on: Boolean, dark: Boolean) = DayNight.follow(on, dark)

    fun accent(c: Int) = S.accent.set(c)

    fun black(on: Boolean) = S.amoled.set(on)

    fun paper(on: Boolean) = S.eink.set(on)
}
