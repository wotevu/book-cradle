package io.github.wotevu.bookcradle.look

import io.github.wotevu.bookcradle.core.S

/**
 * A day theme and a night theme. The active one is chosen manually or follows the system dark mode.
 * The system applies only when its mode changes, so a manual choice in between stays until then.
 * The reading page has its own day and night.
 */
object DayNight {
    private fun wear(night: Boolean) {
        S.appNight.set(night)
        S.appTheme.set(if (night) S.nightTheme() else S.dayTheme())
    }

    /** Switches between the day and night themes. */
    fun swap() = wear(!S.appNight())

    fun now(night: Boolean) {
        if (night != S.appNight()) wear(night)
    }

    fun byDay(t: AppTheme) {
        S.dayTheme.set(t.id)
        if (!S.appNight()) wear(false)
    }

    fun byNight(t: AppTheme) {
        S.nightTheme.set(t.id)
        if (S.appNight()) wear(true)
    }

    /**
     * Applies [t] at once. When following the system, it is stored for the current half; otherwise
     * a light theme becomes the day theme and a dark one the night theme.
     */
    fun choose(t: AppTheme) {
        val night = if (S.followPhone()) S.appNight() else !t.palette.light
        (if (night) S.nightTheme else S.dayTheme).set(t.id)
        wear(night)
    }

    fun follow(on: Boolean, dark: Boolean) {
        S.followPhone.set(on)
        S.phonePeriod.set("")
        phone(dark)
    }

    /** The system dark mode was switched on or off. */
    fun phone(dark: Boolean) {
        val period = if (dark) "night" else "day"
        if (!S.followPhone() || S.phonePeriod() == period) return
        S.phonePeriod.set(period)
        wear(dark)
    }
}
