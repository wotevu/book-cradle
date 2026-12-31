package io.github.wotevu.bookcradle.look

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.PlatformContext
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.library.Covers

/**
 * Book cover, 1.5 times as tall as [width], with its badges. While loading, or without an image, it
 * shows the title on a coloured background. [name] is the content description, needed only where
 * the cover stands alone. [moon]: reading progress, 0 to 1. [number]: number in the series.
 * [dimmed]: already read, among unread ones. [here]: the current book. [coming]: a download is in
 * progress. [rating]: stars, 0 for none.
 */
@Composable
fun Cover(
    book: Book,
    width: Dp,
    modifier: Modifier = Modifier,
    name: String? = null,
    moon: Float? = null,
    onPhone: Boolean = false,
    pinned: Boolean = false,
    number: String? = null,
    dimmed: Boolean = false,
    here: Boolean = false,
    coming: Boolean = false,
    rating: Int = 0,
) {
    val c = Look.colors
    val round = corner(width)
    val shape = RoundedCornerShape(round)
    val context = LocalPlatformContext.current
    val cloth = rememberCloth(book)
    val picture = remember(book) { Covers.ask(context, book) }
    Box(
        modifier
            .size(width, width * 1.5f)
            .then(if (here) Modifier.outline(c.accent, round) else Modifier)
            .then(
                if (Look.still) Modifier
                else
                    Modifier.dropShadow(
                        shape,
                        Shadow(
                            radius = 10.dp,
                            color = c.shade,
                            offset = DpOffset(0.dp, 3.dp),
                            alpha = if (c.light) .3f else .6f,
                        ),
                    )
            )
            .clip(shape)
    ) {
        AsyncImage(
            picture,
            name,
            Covers.loader,
            Modifier.fillMaxSize(),
            placeholder = cloth,
            error = cloth,
            contentScale = ContentScale.Crop,
        )
        // Spine fold and a thin highlight.
        Box(
            Modifier.fillMaxHeight()
                .fillMaxWidth(.045f)
                .background(
                    Brush.horizontalGradient(
                        listOf(c.shade.copy(alpha = .33f), c.shade.copy(alpha = 0f))
                    )
                )
        )
        Box(Modifier.fillMaxSize().border(1.dp, c.star.copy(alpha = .1f), shape))
        if (dimmed) Box(Modifier.fillMaxSize().background(c.bg.copy(alpha = .6f)))
        if (moon != null)
            Disc(
                24.dp,
                Modifier.align(Alignment.BottomEnd)
                    .padding(end = width * .05f, bottom = width * .06f),
            ) {
                Moon(moon, 18.dp)
            }
        if (pinned)
            Disc(
                22.dp,
                Modifier.align(Alignment.TopStart)
                    .padding(start = width * .05f, top = width * .06f),
            ) {
                Icon(Icons.pin, null, Modifier.size(13.dp))
            }
        if (onPhone)
            Disc(
                22.dp,
                Modifier.align(Alignment.TopEnd).padding(end = width * .05f, top = width * .06f),
            ) {
                Icon(Icons.check, null, Modifier.size(14.dp), Look.colors.green)
            }
        else if (coming)
            Disc(
                22.dp,
                Modifier.align(Alignment.TopEnd).padding(end = width * .05f, top = width * .06f),
            ) {
                Icon(Icons.download, null, Modifier.size(13.dp), Look.colors.soft)
            }
        if (rating > 0)
            OnSky {
                Text(
                    "★ $rating",
                    Modifier.align(Alignment.BottomStart)
                        .padding(start = width * .05f, bottom = width * .06f)
                        .background(Look.colors.sky3.copy(alpha = .88f), Shapes.tag)
                        .padding(horizontal = 5.dp, vertical = 3.dp),
                    Look.colors.accent,
                    style = Look.type.badge,
                    maxLines = 1,
                )
            }
        if (number != null) NumberTag(number, Modifier.offset(y = width * .12f))
    }
}

/** Cover corner radius: nearly square, smaller on small covers. */
private fun corner(width: Dp) = minOf(width * .045f, 4.dp)

/** Small badge on a cover edge: series number, or book count of a stack. */
@Composable
fun NumberTag(text: String, modifier: Modifier = Modifier) =
    Text(
        text,
        modifier
            .background(Look.colors.accent, RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
            .padding(start = 6.dp, end = 7.dp, top = 2.dp, bottom = 2.dp),
        Look.colors.onAccent,
        style = Look.type.badge,
        maxLines = 1,
    )

/** Dark disc behind a cover badge icon, so it stays visible on any cover colour. */
@Composable
internal fun Disc(size: Dp, modifier: Modifier, content: @Composable BoxScope.() -> Unit) =
    Box(
        modifier.size(size).background(Look.colors.sky3.copy(alpha = .88f), Shapes.pill),
        Alignment.Center,
    ) {
        OnSky { content() }
    }

/** Outline around the cover with a small gap. Drawn outside the bounds, so leave 5 dp. */
private fun Modifier.outline(color: Color, round: Dp) = drawBehind {
    val away = 3.75.dp.toPx()
    val r = round.toPx() + away
    drawRoundRect(
        color,
        Offset(-away, -away),
        Size(size.width + 2 * away, size.height + 2 * away),
        CornerRadius(r),
        Stroke(2.5.dp.toPx()),
    )
}

/** Placeholder for a book that belongs here but is not in the library. */
@Composable
fun MissingCover(width: Dp, text: String, modifier: Modifier = Modifier) {
    val line = Look.colors.faint
    Box(
        modifier
            .size(width, width * 1.5f)
            .drawBehind {
                val pen = 1.5.dp.toPx()
                drawRoundRect(
                    line,
                    Offset(pen / 2, pen / 2),
                    Size(size.width - pen, size.height - pen),
                    CornerRadius(corner(width).toPx()),
                    Stroke(
                        pen,
                        pathEffect =
                            PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                    ),
                )
            }
            .padding(4.dp),
        Alignment.Center,
    ) {
        Text(text, color = line, style = Look.type.tab, textAlign = TextAlign.Center)
    }
}

/**
 * Header background of the book screen: the [cover] colour, darkened or lightened until all theme
 * colours are readable on it.
 */
fun Palette.behind(cover: Color): Color {
    val c = cover.hsl()
    return Color.hsl(c.hue, c.saturation.coerceIn(0f, .46f), if (light) .9f else .2f)
}

/** Average colour of the cover; null until the image has loaded. */
@Composable
fun coverColor(book: Book): Color? {
    val context = LocalPlatformContext.current
    val cloth = rememberCloth(book)
    var color by remember(book.id, book.coverStamp) { mutableStateOf<Color?>(null) }
    LaunchedEffect(book.id, book.coverStamp) {
        val picture = Covers.load(context, book)?.asPainter(context) ?: cloth
        val s = ImageBitmap(8, 12)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(s), Size(8f, 12f)) {
            with(picture) { draw(size) }
        }
        val dots = s.toPixelMap()
        var red = 0f
        var green = 0f
        var blue = 0f
        var all = 0f
        // Saturated pixels are weighted more than white and black ones.
        for (x in 0 until dots.width) for (y in 0 until dots.height) {
            val c = dots[x, y]
            val w = .05f + maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)
            red += c.red * w
            green += c.green * w
            blue += c.blue * w
            all += w
        }
        color = Color(red / all, green / all, blue / all)
    }
    return color
}

/**
 * The cover as a bitmap, for use outside of the app. [words] measures the title if there is none.
 */
suspend fun coverPicture(context: PlatformContext, book: Book, words: TextMeasurer): ImageBitmap {
    val picture = Covers.load(context, book)?.asPainter(context) ?: Cloth(book.title, words)
    val size = picture.intrinsicSize
    val s = ImageBitmap(size.width.toInt(), size.height.toInt())
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(s), size) {
        with(picture) { draw(size) }
    }
    return s
}

/** Placeholder cover: the title on a cloth of its own colour. */
@Composable
private fun rememberCloth(book: Book): Painter {
    val words = rememberTextMeasurer(0)
    return remember(book.id, book.title, words) { Cloth(book.title, words) }
}

private class Cloth(title: String, words: TextMeasurer) : Painter() {
    override val intrinsicSize = Size(240f, 350f)
    private val ground = Color.hsv((title.hashCode() and 0xFFFF) % 360f, .28f, .42f)
    private val text by lazy {
        words.measure(
            title,
            TextStyle(
                Color(0xFFF2EBDD),
                27.sp,
                FontWeight.Bold,
                fontFamily = FontFamily.Serif,
                textAlign = TextAlign.Center,
            ),
            TextOverflow.Ellipsis,
            maxLines = 7,
            constraints = Constraints.fixedWidth(188),
            density = Density(1f),
        )
    }

    override fun DrawScope.onDraw() =
        scale(size.width / 240f, size.height / 350f, Offset.Zero) {
            drawRect(ground, size = intrinsicSize)
            drawRect(
                Brush.horizontalGradient(
                    listOf(Color(0x60000000), Color(0x10FFFFFF), Color(0x30000000)),
                    0f,
                    26f,
                ),
                size = Size(26f, 350f),
            )
            drawText(
                text,
                topLeft = Offset(34f, (350 * .42f - text.size.height / 2f).coerceAtLeast(20f)),
            )
        }
}
