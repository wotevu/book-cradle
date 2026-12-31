package io.github.wotevu.bookcradle.look

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.Font

/**
 * All text styles, by purpose. Lora (serif) for titles and large numbers; the system font
 * otherwise.
 */
@Immutable
class Lettering(book: FontFamily) {
    private fun text(
        size: Double,
        weight: Int = 400,
        line: Double = 1.35,
        family: FontFamily = FontFamily.Default,
        space: TextUnit = TextUnit.Unspecified,
        slant: FontStyle? = null,
    ) =
        TextStyle(
            fontFamily = family,
            fontSize = size.sp,
            fontWeight = FontWeight(weight),
            lineHeight = (size * line).sp,
            letterSpacing = space,
            fontStyle = slant,
            // Line height is centred, so text sits in the middle of its button.
            lineHeightStyle =
                LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        )

    /** Tab title. */
    val page = text(26.0, 600, 1.15, book)
    /** Top bar title of a secondary screen. */
    val bar = text(20.0, 600, 1.2, book)
    /** Current book title, below the sky on Home. */
    val open = text(21.0, 600, 1.18, book)
    /** Book title at the head of a screen or sheet. */
    val title = text(19.0, 600, 1.18, book)
    /** Section heading. */
    val section = text(18.0, 600, 1.3, book)
    /** Series, shelf or badge card. */
    val card = text(15.5, 600, 1.35, book)
    /** Quotes from a book. */
    val quote = text(14.0, 400, 1.4, book, slant = FontStyle.Italic)
    /** List row title or card header. */
    val strong = text(15.0, 500)
    val body = text(14.0)
    val small = text(12.5)
    val smallStrong = text(12.5, 500, 1.25)
    val tiny = text(11.5)
    /** Small caps line above a title. The caller uppercases the text. */
    val over = text(11.0, 500, space = .09.em)
    val button = text(15.0, 500)
    val buttonSmall = text(13.5, 500)
    val chip = text(13.0)
    val chipSmall = text(12.0)
    val tab = text(11.0)
    val badge = text(11.0, 700, 1.2)
    val tag = text(10.0, 700, 1.2, space = .06.em)
}

/** Corner shapes. Corners are only slightly rounded; no pill shapes. */
object Shapes {
    /** Bordered tiles and blocks. */
    val card = RoundedCornerShape(8.dp)
    val sheet = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    val tile = RoundedCornerShape(6.dp)
    val button = RoundedCornerShape(6.dp)
    /** Menus and snackbars. */
    val choice = RoundedCornerShape(8.dp)
    val chosen = RoundedCornerShape(4.dp)
    val tag = RoundedCornerShape(3.dp)
    val bar = RoundedCornerShape(1.dp)
    /** Only for round things: moons, knobs, colour dots, icon ripples. */
    val pill = CircleShape
}

/** Horizontal screen padding. */
val EDGE = 18.dp

private val LocalLettering = staticCompositionLocalOf { Lettering(FontFamily.Serif) }
private val LocalStill = staticCompositionLocalOf { false }

/** Theme values for everything inside [BookCradleTheme]. */
object Look {
    val colors: Palette
        @Composable @ReadOnlyComposable get() = LocalPalette.current

    val type: Lettering
        @Composable @ReadOnlyComposable get() = LocalLettering.current

    /** E-ink mode: no animations. Check this before animating anything. */
    val still: Boolean
        @Composable @ReadOnlyComposable get() = LocalStill.current
}

/**
 * A value derived from the settings, recomputed whenever one changes, so the UI updates at once.
 */
@Composable
fun <T> fromSettings(make: () -> T): T {
    var now by remember { mutableStateOf(make()) }
    DisposableEffect(Unit) {
        val listener: (Pref<*>) -> Unit = { now = make() }
        S.listeners += listener
        now = make() // something may have changed since the first composition
        onDispose { S.listeners -= listener }
    }
    return now
}

@OptIn(ExperimentalTextApi::class)
@Composable
private fun rememberLettering(): Lettering {
    @Composable
    fun lora(weight: Int, slant: Boolean = false) =
        Font(
            if (slant) Res.font.lora_italic else Res.font.lora,
            FontWeight(weight),
            if (slant) FontStyle.Italic else FontStyle.Normal,
            FontVariation.Settings(FontVariation.weight(weight)),
        )
    val family = FontFamily(lora(400), lora(600), lora(700), lora(400, slant = true))
    return remember(family) { Lettering(family) }
}

/**
 * Applies the theme from the settings. Material components get these colours too, so none show the
 * default purple.
 */
@Composable
fun BookCradleTheme(
    palette: Palette = fromSettings { AppThemes.palette() },
    still: Boolean = fromSettings { S.eink() },
    content: @Composable () -> Unit,
) {
    val p = palette
    val scheme =
        (if (p.light) lightColorScheme() else darkColorScheme()).copy(
            primary = p.accent,
            onPrimary = p.onAccent,
            primaryContainer = p.accentBg,
            onPrimaryContainer = p.accent,
            inversePrimary = p.accent2,
            secondary = p.accent2,
            onSecondary = p.onAccent,
            secondaryContainer = p.accentBg,
            onSecondaryContainer = p.accent,
            tertiary = p.blue,
            onTertiary = p.bg,
            tertiaryContainer = p.card2,
            onTertiaryContainer = p.text,
            background = p.bg,
            onBackground = p.text,
            surface = p.bg,
            onSurface = p.text,
            surfaceVariant = p.card2,
            onSurfaceVariant = p.soft,
            surfaceTint = p.card,
            surfaceContainerLowest = p.bg,
            surfaceContainerLow = p.card,
            surfaceContainer = p.card,
            surfaceContainerHigh = p.card2,
            surfaceContainerHighest = p.card3,
            surfaceBright = p.card3,
            surfaceDim = p.bg,
            inverseSurface = p.text,
            inverseOnSurface = p.bg,
            error = p.red,
            onError = p.bg,
            outline = p.faint,
            outlineVariant = p.line,
            scrim = p.scrim,
        )
    val lettering = rememberLettering()
    MaterialTheme(colorScheme = scheme, motionScheme = Quickly) {
        CompositionLocalProvider(
            LocalPalette provides p,
            LocalLettering provides lettering,
            LocalStill provides still,
            LocalContentColor provides p.text,
            LocalTextStyle provides lettering.body,
            LocalTextSelectionColors provides
                TextSelectionColors(p.accent, p.accent.copy(alpha = .35f)),
            content = content,
        )
    }
}

/** The sheets of Material take their time from here. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private object Quickly : MotionScheme by MotionScheme.standard() {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        tween(QUICK, easing = LinearOutSlowInEasing)
}
