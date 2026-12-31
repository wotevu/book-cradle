package io.github.wotevu.bookcradle.look

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.StringResource

/**
 * Every colour a screen may use, by purpose. Only this file defines colours; everything drawn uses
 * [Look.colors].
 */
@Immutable
data class Palette(
    /** Screen background and three surface levels, each more elevated. */
    val bg: Color,
    val card: Color,
    val card2: Color,
    val card3: Color,
    val line: Color,
    val text: Color,
    val soft: Color,
    val faint: Color,
    /**
     * Accent colour for text, icons, buttons and the moon. [accent2]: darker, for an enabled
     * switch; [accentBg]: tint behind icons; [onAccent]: content on the accent.
     */
    val accent: Color,
    val accent2: Color,
    val accentBg: Color,
    val onAccent: Color,
    val blue: Color,
    val green: Color,
    val red: Color,
    /** Scrim behind bottom sheets. */
    val scrim: Color,
    /**
     * Night sky card gradient, from the light corner down, and its content colours. Dark in light
     * themes too, so it has its own accent and on-accent colours.
     */
    val sky1: Color,
    val sky2: Color,
    val sky3: Color,
    val onSky: Color,
    val onSkySoft: Color,
    val skyAccent: Color,
    val onSkyAccent: Color,
    val star: Color,
    /** Light theme: dark system bar icons. */
    val light: Boolean,
    /** E-ink: black on white. Shades cannot separate surfaces there, so they get a real border. */
    val paper: Boolean = false,
) {
    /** Hairline around filled surfaces: bottom sheets, menus. */
    val edge
        get() = if (paper) line else text.copy(alpha = if (light) .08f else .04f)

    /** Thin border of a tile. */
    val frame
        get() = if (paper) line else text.copy(alpha = if (light) .2f else .15f)

    /** Border of secondary buttons and text fields; [wash] is their faint fill. */
    val outline
        get() = if (paper) line else text.copy(alpha = if (light) .3f else .24f)

    val wash
        get() = if (paper) bg else text.copy(alpha = .05f)

    /** Cover shadow and spine fold. */
    val shade
        get() = Color.Black

    /** Dark side of a moon, and the thin ring around it. */
    val unlit
        get() = if (paper) bg else text.copy(alpha = .11f)

    val rim
        get() = if (paper) line else text.copy(alpha = .22f)

    /** Colours for content on the sky card, or on the dark disc behind a cover badge. */
    fun onSky() =
        copy(
            bg = sky3,
            card = sky2,
            card2 = onSky.copy(alpha = .11f),
            card3 = onSky.copy(alpha = .2f),
            line = if (paper) line else onSky.copy(alpha = .2f),
            text = onSky,
            soft = onSkySoft,
            faint = onSkySoft,
            accent = skyAccent,
            onAccent = onSkyAccent,
            green = if (light && !paper) lerp(green, Color.White, .5f) else green,
            light = paper,
        )

    /**
     * Colours for the book screen, which has its own background: [back] is the background and [ink]
     * the text. The accent stays, lightened or darkened as needed.
     */
    fun onPage(back: Color, ink: Color): Palette {
        if (paper) return this
        val bright = back.luminance() > ink.luminance()
        val near = mix(back, ink, .1f)
        val nearer = mix(back, ink, .16f)
        val words = readable(ink, !bright) { listOf(back, near, nearer) }
        return copy(
                bg = back,
                card = near,
                card2 = nearer,
                card3 = mix(back, ink, .24f),
                line = mix(back, ink, .26f),
                text = words,
                soft = readable(mix(words, back, .3f), !bright) { listOf(near) },
                faint = mix(words, back, .45f),
                light = bright,
            )
            .accented(accent)
    }

    /**
     * AMOLED variant of a dark theme: pure black background and nearly black cards. Light themes
     * are unchanged.
     */
    fun black() =
        if (light) this
        else
            copy(
                bg = Color.Black,
                card = lerp(card, Color.Black, .42f),
                card2 = lerp(card2, Color.Black, .25f),
                card3 = lerp(card3, Color.Black, .15f),
                line = lerp(line, Color.Black, .15f),
            )

    /**
     * This theme with the user's accent colour, lightened or darkened only as far as readability
     * requires.
     */
    fun accented(c: Color): Palette {
        // The selection tint is derived from the accent, and the accent must be readable on it too.
        fun wash(x: Color) = mix(card, x, .18f)
        val a = readable(c, !light) { listOf(bg, card, card2, wash(it)) }
        // Either white or black is always readable.
        fun on(x: Color, own: Color) =
            listOf(own, Color.White, Color.Black).first {
                contrast(it, x) >= 4.5
            }
        val sky = readable(c, true) { listOf(sky1, sky2, sky3) }
        return copy(
            accent = a,
            accent2 = mix(a, Color.Black, .12f),
            accentBg = wash(a),
            onAccent = on(a, onAccent),
            skyAccent = sky,
            onSkyAccent = on(sky, onSkyAccent),
        )
    }

    /** Steps [c] towards white or black until it is readable on every background it is used on. */
    private fun readable(c: Color, lighten: Boolean, on: (Color) -> List<Color>): Color {
        val end = if (lighten) Color.White else Color.Black
        return (0..40)
            .map { mix(c, end, it / 40f) }
            .firstOrNull { x ->
                on(x).all { contrast(x, it) >= 4.5 }
            } ?: end
    }
}

/** A selectable app theme. [id] is stored in the settings, so it must never change. */
@Immutable class AppTheme(val id: String, val name: StringResource, val palette: Palette)

object AppThemes {
    /** Indigo and gold; the default. */
    val night =
        AppTheme(
            "night",
            Res.string.theme_night,
            Palette(
                bg = Color(0xFF0D0F16),
                card = Color(0xFF171A26),
                card2 = Color(0xFF1F2333),
                card3 = Color(0xFF282D42),
                line = Color(0xFF2A2F44),
                text = Color(0xFFF4EFE4),
                soft = Color(0xFFA2A8BD),
                faint = Color(0xFF757B96),
                accent = Color(0xFFF3BE6B),
                accent2 = Color(0xFFD99A3F),
                accentBg = Color(0xFF3A2E1A),
                onAccent = Color(0xFF221706),
                blue = Color(0xFF9DB4FF),
                green = Color(0xFF8FD6A0),
                red = Color(0xFFF0907F),
                scrim = Color(0xB805060B),
                sky1 = Color(0xFF34407F),
                sky2 = Color(0xFF1A2150),
                sky3 = Color(0xFF0F1330),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFF4EFE4),
                onSkySoft = Color(0xB8FFFFFF),
                skyAccent = Color(0xFFF3BE6B),
                onSkyAccent = Color(0xFF221706),
                light = false,
            ),
        )

    /** True black for AMOLED screens, with a silver accent. */
    val midnight =
        AppTheme(
            "midnight",
            Res.string.theme_midnight,
            Palette(
                bg = Color(0xFF000000),
                card = Color(0xFF0E0F13),
                card2 = Color(0xFF17181E),
                card3 = Color(0xFF23252D),
                line = Color(0xFF1E2028),
                text = Color(0xFFF2F0EA),
                soft = Color(0xFFA3A6B3),
                faint = Color(0xFF737582),
                accent = Color(0xFFE9E5D8),
                accent2 = Color(0xFFBFBBAE),
                accentBg = Color(0xFF2B2B30),
                onAccent = Color(0xFF15161B),
                blue = Color(0xFF9DB4FF),
                green = Color(0xFF8FD6A0),
                red = Color(0xFFF0907F),
                scrim = Color(0xC4000000),
                sky1 = Color(0xFF3A3D4D),
                sky2 = Color(0xFF191A22),
                sky3 = Color(0xFF0B0B0F),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFF2F0EA),
                onSkySoft = Color(0xB8FFFFFF),
                skyAccent = Color(0xFFE9E5D8),
                onSkyAccent = Color(0xFF15161B),
                light = false,
            ),
        )

    /** Warm charcoal and amber. */
    val lantern =
        AppTheme(
            "lantern",
            Res.string.theme_lantern,
            Palette(
                bg = Color(0xFF1A1614),
                card = Color(0xFF262120),
                card2 = Color(0xFF312B29),
                card3 = Color(0xFF3E3633),
                line = Color(0xFF3D3532),
                text = Color(0xFFF7F1E8),
                soft = Color(0xFFB3A79D),
                faint = Color(0xFF8B8077),
                accent = Color(0xFFFFB05C),
                accent2 = Color(0xFFE38A33),
                accentBg = Color(0xFF44291A),
                onAccent = Color(0xFF2A1403),
                blue = Color(0xFF9DB4FF),
                green = Color(0xFF8FD6A0),
                red = Color(0xFFF0907F),
                scrim = Color(0xB80A0706),
                sky1 = Color(0xFF8A4A3C),
                sky2 = Color(0xFF4A2632),
                sky3 = Color(0xFF22151E),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFF7F1E8),
                onSkySoft = Color(0xB8FFFFFF),
                skyAccent = Color(0xFFFFB05C),
                onSkyAccent = Color(0xFF2A1403),
                light = false,
            ),
        )

    /** Deep forest and leaf green. */
    val pine =
        AppTheme(
            "pine",
            Res.string.theme_pine,
            Palette(
                bg = Color(0xFF0D1411),
                card = Color(0xFF151F1A),
                card2 = Color(0xFF1C2922),
                card3 = Color(0xFF26362D),
                line = Color(0xFF23322A),
                text = Color(0xFFEEF3E8),
                soft = Color(0xFFA0B2A5),
                faint = Color(0xFF728376),
                accent = Color(0xFFA9DC9F),
                accent2 = Color(0xFF7CBD76),
                accentBg = Color(0xFF1F3726),
                onAccent = Color(0xFF0B2010),
                blue = Color(0xFF9DB4FF),
                green = Color(0xFF7FD6C0),
                red = Color(0xFFF0907F),
                scrim = Color(0xB8040806),
                sky1 = Color(0xFF2F7058),
                sky2 = Color(0xFF164232),
                sky3 = Color(0xFF0B231A),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFEEF3E8),
                onSkySoft = Color(0xB8FFFFFF),
                skyAccent = Color(0xFFA9DC9F),
                onSkyAccent = Color(0xFF0B2010),
                light = false,
            ),
        )

    /** Aubergine and rose. */
    val plum =
        AppTheme(
            "plum",
            Res.string.theme_plum,
            Palette(
                bg = Color(0xFF140F18),
                card = Color(0xFF1F1826),
                card2 = Color(0xFF292032),
                card3 = Color(0xFF362A41),
                line = Color(0xFF32273D),
                text = Color(0xFFF6EFF5),
                soft = Color(0xFFB5A7BA),
                faint = Color(0xFF867A8D),
                accent = Color(0xFFF5A8C2),
                accent2 = Color(0xFFD97FA0),
                accentBg = Color(0xFF402233),
                onAccent = Color(0xFF2C0A18),
                blue = Color(0xFF9DB4FF),
                green = Color(0xFF8FD6A0),
                red = Color(0xFFF0907F),
                scrim = Color(0xB808050A),
                sky1 = Color(0xFF74408A),
                sky2 = Color(0xFF3C2056),
                sky3 = Color(0xFF1C102C),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFF6EFF5),
                onSkySoft = Color(0xB8FFFFFF),
                skyAccent = Color(0xFFF5A8C2),
                onSkyAccent = Color(0xFF2C0A18),
                light = false,
            ),
        )

    /** Deep sea and aqua. */
    val tide =
        AppTheme(
            "tide",
            Res.string.theme_tide,
            Palette(
                bg = Color(0xFF091316),
                card = Color(0xFF101E23),
                card2 = Color(0xFF172930),
                card3 = Color(0xFF20373F),
                line = Color(0xFF1D333A),
                text = Color(0xFFEAF4F3),
                soft = Color(0xFF9DB5B8),
                faint = Color(0xFF688287),
                accent = Color(0xFF7EDBD0),
                accent2 = Color(0xFF4FB9AD),
                accentBg = Color(0xFF143A3A),
                onAccent = Color(0xFF03211D),
                blue = Color(0xFF8FC3FF),
                green = Color(0xFF8FD6A0),
                red = Color(0xFFF0907F),
                scrim = Color(0xB803080A),
                sky1 = Color(0xFF1F6F80),
                sky2 = Color(0xFF104555),
                sky3 = Color(0xFF07232E),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFEAF4F3),
                onSkySoft = Color(0xB8FFFFFF),
                skyAccent = Color(0xFF7EDBD0),
                onSkyAccent = Color(0xFF03211D),
                light = false,
            ),
        )

    /** Cream and rust, for daylight. */
    val paper =
        AppTheme(
            "paper",
            Res.string.theme_paper,
            Palette(
                bg = Color(0xFFF6F1E8),
                card = Color(0xFFFFFDF8),
                card2 = Color(0xFFEFE7D8),
                card3 = Color(0xFFE2D8C6),
                line = Color(0xFFDDD3C2),
                text = Color(0xFF1F1B16),
                soft = Color(0xFF5E564E),
                faint = Color(0xFF736B63),
                accent = Color(0xFF9C4A0C),
                accent2 = Color(0xFFC2691C),
                accentBg = Color(0xFFF3DCB8),
                onAccent = Color(0xFFFFFFFF),
                blue = Color(0xFF3D5BC4),
                green = Color(0xFF2E7D4F),
                red = Color(0xFFB8442F),
                scrim = Color(0x701A1410),
                sky1 = Color(0xFF4A4F8F),
                sky2 = Color(0xFF2B2F66),
                sky3 = Color(0xFF1D2048),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFF4EFE4),
                onSkySoft = Color(0xFFC9CCE0),
                skyAccent = Color(0xFFF3BE6B),
                onSkyAccent = Color(0xFF221706),
                light = true,
            ),
        )

    /** Rose white and violet. */
    val dawn =
        AppTheme(
            "dawn",
            Res.string.theme_dawn,
            Palette(
                bg = Color(0xFFFBF3F1),
                card = Color(0xFFFFFFFF),
                card2 = Color(0xFFF5E7E4),
                card3 = Color(0xFFEAD7D3),
                line = Color(0xFFEEDCD8),
                text = Color(0xFF241A21),
                soft = Color(0xFF64555E),
                faint = Color(0xFF796A73),
                accent = Color(0xFF5546C0),
                accent2 = Color(0xFF7767DD),
                accentBg = Color(0xFFE5E0FB),
                onAccent = Color(0xFFFFFFFF),
                blue = Color(0xFF3D5BC4),
                green = Color(0xFF2E7D4F),
                red = Color(0xFFB8442F),
                scrim = Color(0x701A1410),
                sky1 = Color(0xFFAD4864),
                sky2 = Color(0xFF6F4296),
                sky3 = Color(0xFF33286E),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFF4EFE4),
                onSkySoft = Color(0xFFC9CCE0),
                skyAccent = Color(0xFFFFD9A0),
                onSkyAccent = Color(0xFF2A1A05),
                light = true,
            ),
        )

    /** Pale green and forest. */
    val sage =
        AppTheme(
            "sage",
            Res.string.theme_sage,
            Palette(
                bg = Color(0xFFF0F4EA),
                card = Color(0xFFFCFDF9),
                card2 = Color(0xFFE3EADB),
                card3 = Color(0xFFD3DDCA),
                line = Color(0xFFD5DECB),
                text = Color(0xFF1A211A),
                soft = Color(0xFF4E5B4E),
                faint = Color(0xFF657065),
                accent = Color(0xFF2C6A43),
                accent2 = Color(0xFF3F8558),
                accentBg = Color(0xFFCFE6D2),
                onAccent = Color(0xFFFFFFFF),
                blue = Color(0xFF3D5BC4),
                green = Color(0xFF2A7A6A),
                red = Color(0xFFB8442F),
                scrim = Color(0x701A1410),
                sky1 = Color(0xFF2F7058),
                sky2 = Color(0xFF1B4A3E),
                sky3 = Color(0xFF10302A),
                star = Color(0xFFFFFFFF),
                onSky = Color(0xFFF4EFE4),
                onSkySoft = Color(0xFFC9CCE0),
                skyAccent = Color(0xFFE8D48A),
                onSkyAccent = Color(0xFF231C04),
                light = true,
            ),
        )

    /**
     * E-ink palette, overriding the chosen theme: pure black on white, with one grey for selected
     * or pressable things.
     */
    val ink =
        Palette(
            bg = Color(0xFFFFFFFF),
            card = Color(0xFFFFFFFF),
            card2 = Color(0xFFE6E6E6),
            card3 = Color(0xFFD0D0D0),
            line = Color(0xFF000000),
            text = Color(0xFF000000),
            soft = Color(0xFF333333),
            faint = Color(0xFF333333),
            accent = Color(0xFF000000),
            accent2 = Color(0xFF000000),
            accentBg = Color(0xFFD0D0D0),
            onAccent = Color(0xFFFFFFFF),
            blue = Color(0xFF000000),
            green = Color(0xFF000000),
            red = Color(0xFF000000),
            scrim = Color(0x70000000),
            sky1 = Color(0xFFFFFFFF),
            sky2 = Color(0xFFFFFFFF),
            sky3 = Color(0xFFFFFFFF),
            star = Color(0xFFFFFFFF),
            onSky = Color(0xFF000000),
            onSkySoft = Color(0xFF333333),
            skyAccent = Color(0xFF000000),
            onSkyAccent = Color(0xFFFFFFFF),
            light = true,
            paper = true,
        )

    val all = listOf(night, midnight, lantern, pine, plum, tide, paper, dawn, sage)

    /** Falls back to night for an unknown id, for example from a newer version's backup. */
    fun of(id: String) = all.firstOrNull { it.id == id } ?: night

    /** The active theme; [DayNight] decides which. */
    fun chosen() = of(S.appTheme())

    /** Colours of [t] with the settings applied: AMOLED black and the user's accent colour. */
    fun dressed(t: AppTheme): Palette =
        t.palette
            .let { if (S.amoled()) it.black() else it }
            .let { if (S.accent() == 0) it else it.accented(Color(S.accent()).copy(alpha = 1f)) }

    /** Colours for everything currently shown. */
    fun palette(): Palette = if (S.eink()) ink else dressed(chosen())
}

/** Preset accent colours. Each theme lightens or darkens them as needed for readability. */
class Accent(val name: StringResource, val color: Color)

val accents =
    listOf(
        Accent(Res.string.accent_gold, Color(0xFFF3BE6B)),
        Accent(Res.string.accent_amber, Color(0xFFFFB05C)),
        Accent(Res.string.accent_red, Color(0xFFE5615A)),
        Accent(Res.string.accent_rose, Color(0xFFF5A8C2)),
        Accent(Res.string.accent_violet, Color(0xFFC9A8FF)),
        Accent(Res.string.accent_blue, Color(0xFF9DB4FF)),
        Accent(Res.string.accent_sky, Color(0xFF63C3F7)),
        Accent(Res.string.accent_aqua, Color(0xFF7EDBD0)),
        Accent(Res.string.accent_green, Color(0xFFA9DC9F)),
        Accent(Res.string.accent_silver, Color(0xFFB0BEC5)),
    )

/** Night is also the default for content composed outside the theme. */
val LocalPalette = staticCompositionLocalOf { AppThemes.night.palette }
