package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Edge
import io.github.wotevu.bookcradle.stage.Stage
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A layer on top of the screen; Back closes it. Composed only while shown. */
class Over internal constructor(val a: Stage, internal val firm: Boolean = false) {
    internal var open = true

    /** Ignores a second call, so a double tap closes one layer only, not the one below too. */
    fun close() = then {}

    /** Closes, then runs [what]. */
    fun then(what: () -> Unit) {
        if (open) {
            a.pop()
            what()
        }
    }
}

private fun Stage.show(
    edge: Edge,
    clear: Boolean = false,
    firm: Boolean = false,
    closed: () -> Unit = {},
    content: @Composable (Over) -> Unit,
): Over {
    val o = Over(this, firm)
    push(
        edge,
        clear,
        firm,
        {
            o.open = false
            closed()
        },
    ) {
        content(o)
    }
    return o
}

/**
 * Shows a sheet over the lower part of the screen. With [clear] the background is not dimmed, so
 * the page being changed is visible. [closed] is called however it closes. A [firm] sheet closes
 * only by its own buttons.
 */
fun Stage.sheet(
    clear: Boolean = false,
    closed: () -> Unit = {},
    firm: Boolean = false,
    content: @Composable Over.() -> Unit,
): Over = show(Edge.BOTTOM, clear, firm, closed) { it.content() }

/** Shows a panel from the top edge over the dimmed page, without animation. */
fun Stage.hanging(closed: () -> Unit = {}, content: @Composable (Over) -> Unit): Over =
    show(Edge.TOP, closed = closed, content = content)

/** Shows a full-screen page. */
fun Stage.whole(closed: () -> Unit = {}, content: @Composable ColumnScope.(Over) -> Unit): Over =
    show(Edge.ALL, closed = closed) { o ->
        Box(
            Modifier.fillMaxSize()
                .background(Look.colors.bg)
                .windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout))
                .imePadding(),
            Alignment.TopCenter,
        ) {
            Column(Modifier.widthIn(max = WIDE).fillMaxSize()) { content(o) }
        }
    }

/** Shows a layer over the whole screen that draws its own background. */
internal fun Stage.over(closed: () -> Unit, content: @Composable (Over) -> Unit): Over =
    show(Edge.ALL, closed = closed, content = content)

/** Longer text lines are hard to read, and wider sliders hard to use. */
internal val WIDE = 620.dp

/**
 * Sheet body: a drag handle, a fixed [head], scrolling content and a [foot] with buttons. [part]:
 * maximum share of the screen height; [full]: always take that height, whatever the content.
 */
@Composable
fun Over.SheetBody(
    part: Float = .88f,
    full: Boolean = false,
    scrolls: Boolean = true,
    head: (@Composable ColumnScope.() -> Unit)? = null,
    foot: (@Composable RowScope.() -> Unit)? = null,
    tab: Any? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Look.colors
    val still = Look.still
    val tall =
        LocalWindowInfo.current.containerDpSize.let {
            it.height * if (it.width > it.height) .92f else part
        }
    var pulled by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxWidth(), Alignment.BottomCenter) {
        Column(
            Modifier.offset { IntOffset(0, if (still) 0 else pulled.toInt()) }
                .imePadding()
                .widthIn(max = WIDE)
                .fillMaxWidth()
                .then(if (full) Modifier.height(tall) else Modifier.heightIn(max = tall))
                .clip(Shapes.sheet)
                .background(c.card)
                .border(
                    1.dp,
                    Brush.verticalGradient(0f to c.rim, .12f to Color.Transparent),
                    Shapes.sheet,
                )
                .windowInsetsPadding(WindowInsets.keysAtRest)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .then(
                        if (firm) Modifier
                        else
                            Modifier.pointerInput(Unit) {
                                val far = 64.dp.toPx()
                                detectVerticalDragGestures(
                                    onDragEnd = { if (pulled > far) close() else pulled = 0f },
                                    onDragCancel = { pulled = 0f },
                                ) { e, d ->
                                    e.consume()
                                    pulled = (pulled + d).coerceAtLeast(0f)
                                }
                            }
                    )
                    .padding(horizontal = 16.dp)
            ) {
                if (firm) Spacer(Modifier.height(20.dp))
                else
                    Box(
                        Modifier.align(Alignment.CenterHorizontally)
                            .padding(top = 10.dp, bottom = 13.dp)
                            .size(34.dp, 3.dp)
                            .clip(Shapes.bar)
                            .background(c.card3)
                    )
                head?.invoke(this)
            }
            key(tab) {
                SheetRoom { frame ->
                    Column(
                        Modifier.weight(1f, fill = full)
                            .then(frame)
                            .then(
                                if (scrolls) Modifier.verticalScroll(rememberScrollState())
                                else Modifier
                            )
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                bottom = if (foot == null) 22.dp else 8.dp,
                            )
                    ) {
                        Rows { content() }
                    }
                }
            }
            if (foot != null)
                Row(
                    Modifier.fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 18.dp),
                    Arrangement.spacedBy(10.dp, Alignment.End),
                    Alignment.CenterVertically,
                    foot,
                )
        }
    }
}

/** Sheet title. */
@Composable
fun SheetTitle(text: String, about: String? = null) =
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(2.dp)) {
        Text(text, Modifier.semantics { heading() }, style = Look.type.title)
        if (about != null) Text(about, color = Look.colors.soft, style = Look.type.small)
    }

/** The two footer buttons of a sheet; the first cancels. */
@Composable
fun RowScope.NoYes(
    no: String,
    onNo: () -> Unit,
    yes: String,
    onYes: () -> Unit,
    enabled: Boolean = true,
) {
    CradleButton(no, onNo, Modifier.weight(1f), ButtonKind.TONAL)
    CradleButton(yes, onYes, Modifier.weight(1f), enabled = enabled)
}

/** A confirmation or message dialog sheet. */
fun Stage.ask(
    title: String?,
    text: String,
    yes: String,
    no: String = say(Res.string.cancel),
    onNo: () -> Unit = {},
    done: () -> Unit,
) = sheet {
    SheetBody(
        head = title?.let { { SheetTitle(it) } },
        foot = { NoYes(no, { then(onNo) }, yes, { then(done) }) },
    ) {
        Text(text, style = Look.type.body)
    }
}

fun Stage.tell(title: String?, text: String) = sheet {
    SheetBody(
        head = title?.let { { SheetTitle(it) } },
        foot = {
            CradleButton(
                stringResource(Res.string.reader_fine),
                ::close,
                Modifier.weight(1f),
                ButtonKind.TONAL,
            )
        },
    ) {
        Text(text, style = Look.type.body)
    }
}

/** Single-choice list sheet. */
fun <T> Stage.choose(
    title: String,
    options: List<T>,
    chosen: T,
    clear: Boolean = false,
    name: @Composable (T) -> String,
    done: (T) -> Unit,
) =
    sheet(clear) {
        SheetBody(head = { SheetTitle(title) }) {
            for (o in options) Choice(name(o), o == chosen) { then { done(o) } }
        }
    }

fun Stage.choose(
    title: StringResource,
    options: List<StringResource>,
    chosen: Int,
    clear: Boolean = false,
    done: (Int) -> Unit,
) =
    choose(
        say(title),
        options.indices.toList(),
        chosen,
        clear,
        { stringResource(options[it]) },
        done,
    )
