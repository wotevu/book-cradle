package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A bordered block without fill, for the few standalone items on a screen. Most content has no
 * container and is separated by [Rule]s.
 */
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(14.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) =
    Column(
        modifier
            .fillMaxWidth()
            .clip(Shapes.card)
            .border(1.dp, Look.colors.frame, Shapes.card)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )

/**
 * Night sky: light from one corner, dark below, with stars. [seed] fixes the star positions.
 * [into]: colour the sky fades to at the bottom, where the stars thin out; null for no fade.
 */
@Composable
fun Modifier.nightSky(seed: Long = 7, count: Int = 34, into: Color? = null): Modifier {
    val c = Look.colors
    return drawWithCache {
        // A radial gradient squashed into an oval, centred slightly above the right corner.
        val across = size.width * 1.3f
        val flat = size.height * (if (into != null) 1f else .9f) / across
        val at = Offset(size.width * .85f, size.height * if (into != null) -.14f else -.1f)
        val brush =
            if (into != null)
                Brush.radialGradient(
                    0f to c.sky1,
                    .38f to c.sky2,
                    .72f to c.sky3,
                    1f to into,
                    center = Offset.Zero,
                    radius = across,
                )
            else
                Brush.radialGradient(
                    0f to c.sky1,
                    .42f to c.sky2,
                    1f to c.sky3,
                    center = Offset.Zero,
                    radius = across,
                )
        val r = Dice(seed)
        class Star(val at: Offset, val size: Float, val light: Float)
        val stars =
            List(count) {
                val at =
                    Offset(
                        size.width * (.02f + r.nextFloat() * .96f),
                        size.height * (.03f + r.nextFloat() * .93f),
                    )
                // Stars fade out towards the screen background.
                val left =
                    if (into != null) ((.96f - at.y / size.height) / .46f).coerceIn(0f, 1f) else 1f
                Star(
                    at,
                    listOf(.4f, .4f, .55f, .75f)[r.nextInt(4)].dp.toPx(),
                    listOf(.35f, .5f, .7f, .9f)[r.nextInt(4)] * left,
                )
            }
        onDrawBehind {
            clipRect {
                withTransform({
                    translate(at.x, at.y)
                    scale(1f, flat, Offset.Zero)
                }) {
                    drawRect(
                        brush,
                        Offset(-at.x, -at.y / flat - 1),
                        Size(size.width, size.height / flat + 2),
                    )
                }
            }
            for (s in stars) drawCircle(c.star, s.size, s.at, alpha = s.light)
        }
    }
}

/**
 * Full-width night sky, as a header or a section. Content on it uses the sky colours, in light
 * themes too. [clock]: extends behind the status bar and pads for it. [fades]: fades into the
 * screen background at the bottom, only if the background is dark too.
 */
@Composable
fun NightBand(
    modifier: Modifier = Modifier,
    seed: Long = 7,
    count: Int = 54,
    clock: Boolean = false,
    fades: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Look.colors
    val sky = c.onSky()
    Column(
        modifier
            .fillMaxWidth()
            .nightSky(seed, count, if (fades && !c.light) c.bg else null)
            .then(
                if (sky.paper)
                    Modifier.drawWithCache {
                        onDrawBehind {
                            drawRect(
                                sky.line,
                                Offset(0f, size.height - 1.dp.toPx()),
                                Size(size.width, 1.dp.toPx()),
                            )
                        }
                    }
                else Modifier
            )
            .then(if (clock) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)
    ) {
        OnSky { content() }
    }
}

/** Applies on-dark colours to its content. */
@Composable
fun OnSky(content: @Composable () -> Unit) {
    val sky = Look.colors.onSky()
    CompositionLocalProvider(
        LocalPalette provides sky,
        LocalContentColor provides sky.text,
        content = content,
    )
}

/** Section heading, with a link or a short note at the end. */
@Composable
fun SectionHead(
    name: String,
    modifier: Modifier = Modifier,
    link: String? = null,
    note: String? = null,
    onLink: () -> Unit = {},
) =
    Row(
        modifier.fillMaxWidth().padding(top = 26.dp, bottom = 12.dp),
        Arrangement.SpaceBetween,
        Alignment.CenterVertically,
    ) {
        Text(name, Modifier.weight(1f).semantics { heading() }, style = Look.type.section)
        if (link != null)
            Row(
                Modifier.clip(Shapes.tag).clickable(onClick = onLink),
                Arrangement.spacedBy(2.dp),
                Alignment.CenterVertically,
            ) {
                Text(link, color = Look.colors.accent, style = Look.type.smallStrong)
                Icon(Icons.next, null, Modifier.size(15.dp), Look.colors.accent)
            }
        else if (note != null) Text(note, color = Look.colors.soft, style = Look.type.small)
    }

/** Divider between sections, without vertical padding. [inset]: padding at both ends. */
@Composable
fun Rule(modifier: Modifier = Modifier, inset: Dp = EDGE) =
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = inset)
            .height(1.dp)
            .background(Look.colors.line)
    )

/** Divider between list rows, with a little vertical padding. */
@Composable
fun Hairline(modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().padding(vertical = 10.dp).height(1.dp).background(Look.colors.line))

/** Thin progress bar. */
@Composable
fun Bar(part: Float, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(3.dp).background(Look.colors.card3)) {
        Box(
            Modifier.fillMaxWidth(part.coerceIn(0f, 1f)).height(3.dp).background(Look.colors.accent)
        )
    }
