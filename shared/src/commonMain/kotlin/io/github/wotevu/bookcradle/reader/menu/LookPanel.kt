package io.github.wotevu.bookcradle.reader.menu

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.wotevu.bookcradle.core.Layout
import io.github.wotevu.bookcradle.core.Layouts
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Theme
import io.github.wotevu.bookcradle.core.Themes
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.fixed
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Stage
import kotlin.math.roundToInt
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The three tabs of the appearance panel. */
enum class LookPart(val label: StringResource) {
    TEXT(Res.string.look_text),
    PAGE(Res.string.look_page),
    THEMES(Res.string.look_themes),
}

/** All page appearance settings. The page stays visible above and updates live. */
fun Stage.lookPanel(part: LookPart = LookPart.TEXT, closed: () -> Unit = {}) =
    sheet(clear = true, closed) {
        var now by rememberSaveable { mutableStateOf(part) }
        SheetBody(
            .64f,
            full = true,
            head = {
                Segments(LookPart.entries, now, { now = it }, Modifier.padding(bottom = 8.dp)) {
                    stringResource(it.label)
                }
            },
            tab = now,
        ) {
            when (now) {
                LookPart.TEXT -> TextPart()
                LookPart.PAGE -> PagePart()
                LookPart.THEMES -> ThemesPart()
            }
        }
    }

// ---- Text

@Composable
private fun Over.TextPart() {
    Group(stringResource(Res.string.look_layouts), first = true)
    LayoutTiles()
    Group(stringResource(Res.string.look_font))
    FontTiles()
    Slide(
        stringResource(Res.string.look_size),
        (now(S.fontSize) * 10).roundToInt(),
        60..600,
        5,
        { (it / 10f).fixed(1) },
        fine = 1,
        { Letter(13) },
        { Letter(22) },
    ) {
        S.fontSize.set(it / 10f)
    }
    Slide(
        stringResource(Res.string.look_weight),
        now(S.fontWeight),
        100..900,
        100,
        { weightName(it) },
        less = { Letter(16, "B", FontWeight.Light) },
        more = { Letter(16, "B", FontWeight.Bold) },
    ) {
        S.fontWeight.set(it)
    }
    Group(stringResource(Res.string.look_paragraph_group))
    Number(stringResource(Res.string.look_lines), S.lineSpace, -3..12)
    Number(stringResource(Res.string.look_paragraphs), S.paragraphSpace, 0..300, 10) { "$it%" }
    Switch(stringResource(Res.string.set_indent), S.indent)
    OnlyIf(now(S.indent)) {
        Slide(
            stringResource(Res.string.text_indent_size),
            (now(S.indentSize) * 10).roundToInt(),
            0..80,
            5,
            { (it / 10f).fixed(1) },
        ) {
            S.indentSize.set(it / 10f)
        }
    }
    Switch(stringResource(Res.string.look_justify), S.justify)
    Switch(
        stringResource(Res.string.look_hyphens),
        S.hyphenate,
        stringResource(Res.string.look_hyphens_about),
    )
    Switch(stringResource(Res.string.set_trim), S.trimBlank)
    Switch(stringResource(Res.string.set_trim_top), S.trimTop)
    Group(stringResource(Res.string.look_more_text))
    Number(stringResource(Res.string.look_letters), S.fontSpace, -5..20)
    Number(stringResource(Res.string.look_width), S.fontScale, -30..100, 5)
    Switch(stringResource(Res.string.look_bold), S.bold)
    Switch(stringResource(Res.string.look_italic), S.italic)
    OnlyIf(now(S.italic)) {
        Slide(
            stringResource(Res.string.set_slant),
            (-now(S.italicSkew) * 100).roundToInt(),
            0..60,
            1,
            { "$it" },
        ) {
            S.italicSkew.set(-it / 100f)
        }
    }
    Switch(stringResource(Res.string.look_underline), S.underline)
    Switch(stringResource(Res.string.look_shadow), S.shadow)
    Switch(stringResource(Res.string.look_smooth), S.smooth)
    Group(stringResource(Res.string.keep_from_book), stringResource(Res.string.keep_about))
    for (k in keeps) Switch(stringResource(k.name), k.pref)
    Group(stringResource(Res.string.look_notes_numbers))
    Switch(stringResource(Res.string.set_footnotes), S.footnotes)
    Switch(
        stringResource(Res.string.set_print_pages),
        S.printPages,
        stringResource(Res.string.text_print_pages_about),
    )
    Resets(
        stringResource(Res.string.look_reset_text),
        S.fontSize,
        S.fontName,
        S.fontWeight,
        S.italicSkew,
        S.bold,
        S.italic,
        S.underline,
        S.shadow,
        S.smooth,
        S.justify,
        S.hyphenate,
        S.paragraphSpace,
        S.lineSpace,
        S.fontSpace,
        S.fontScale,
        S.indent,
        S.indentSize,
        S.trimBlank,
        S.trimTop,
        *keeps.map { it.pref }.toTypedArray(),
    )
}

/** A part of the book's own formatting that can be used instead of the reader's settings. */
internal class Kept(val pref: Pref<Boolean>, val name: StringResource)

internal val keeps =
    listOf(
        Kept(S.keepStyles, Res.string.keep_styles),
        Kept(S.keepAlign, Res.string.keep_align),
        Kept(S.bookFonts, Res.string.keep_fonts),
        Kept(S.keepSizes, Res.string.keep_sizes),
        Kept(S.keepColours, Res.string.keep_colours),
        Kept(S.keepIndents, Res.string.keep_indents),
        Kept(S.keepSpacing, Res.string.keep_spacing),
    )

@Composable
private fun Letter(size: Int, letter: String = "A", weight: FontWeight = FontWeight.Normal) =
    Text(
        letter,
        color = if (size > 20) Look.colors.text else Look.colors.soft,
        style =
            (if (letter == "A") Look.type.section else Look.type.body).copy(
                fontSize = size.sp,
                fontWeight = weight,
            ),
    )

@Composable
fun weightName(w: Int) =
    stringResource(
        when (w) {
            100 -> Res.string.weight_1
            200 -> Res.string.weight_2
            300 -> Res.string.weight_3
            400 -> Res.string.weight_4
            500 -> Res.string.weight_5
            600 -> Res.string.weight_6
            700 -> Res.string.weight_7
            800 -> Res.string.weight_8
            else -> Res.string.weight_9
        }
    )

/** Built-in and user layouts, each as a small page preview. */
@Composable
private fun Over.LayoutTiles() {
    LayoutGrid(Modifier.padding(top = 6.dp)) { a.layoutMenu(it) }
    // Always there, or everything below would move with the first change to a layout.
    Words(
        stringResource(Res.string.layout_save),
        Modifier.padding(top = 4.dp),
        Icons.plus,
        enabled = fromSettings { Layouts.list().none { Layouts.worn(it) } },
    ) {
        a.saveLayout()
    }
}

/** All layouts as tiles. [onHold] is called for the user's own ones. */
@Composable
internal fun LayoutGrid(modifier: Modifier = Modifier, onHold: ((Layout) -> Unit)? = null) {
    val kept = now(S.layouts)
    val list = remember(kept) { Layouts.list() }
    val worn = fromSettings { Layouts.list().firstOrNull { Layouts.worn(it) }?.name }
    val own = remember(kept) { Layouts.mine().map { it.name } }
    val back = now(S.backColor) or 0xFF000000.toInt()
    val ink = now(S.fontColor) or 0xFF000000.toInt()
    Column(modifier.selectableGroup(), Arrangement.spacedBy(8.dp)) {
        for (three in list.chunked(3)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (l in three) {
                val on = l.name == worn
                val hold = if (onHold != null && l.name in own) ({ onHold(l) }) else null
                Column(
                    Modifier.weight(1f)
                        .clip(Shapes.tile)
                        .combinedClickable(
                            role = Role.RadioButton,
                            onLongClickLabel =
                                if (hold != null) stringResource(Res.string.reader_hold) else null,
                            onLongClick = hold,
                        ) {
                            Layouts.apply(l)
                        }
                        .semantics { selected = on },
                    Arrangement.spacedBy(4.dp),
                    Alignment.CenterHorizontally,
                ) {
                    Canvas(
                        Modifier.fillMaxWidth()
                            .height(76.dp)
                            .clip(Shapes.tile)
                            .background(Color(back))
                            .border(
                                if (on) 2.dp else 1.dp,
                                if (on) Look.colors.accent else Look.colors.line,
                                Shapes.tile,
                            )
                    ) {
                        page(l, Color(ink))
                    }
                    Text(
                        layoutName(l.name),
                        color = if (on) Look.colors.accent else Look.colors.soft,
                        style = chosenIn(Look.type.tab, on),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun layoutName(name: String) =
    when (name) {
        "Standard" -> Res.string.layout_standard
        "Compact" -> Res.string.layout_compact
        "Airy" -> Res.string.layout_airy
        "Printed book" -> Res.string.layout_book
        "Web novel" -> Res.string.layout_web
        "Large print" -> Res.string.layout_large
        else -> null
    }?.let { stringResource(it) } ?: name

/**
 * Draws lines instead of text, with this layout's thickness, spacing and margins, on a page a third
 * of the phone's width.
 */
private fun DrawScope.page(l: Layout, ink: Color) {
    val k = size.width / 330f
    val em = l.of(S.fontSize) * k
    val pitch = em * 1.28f + 5 * l.of(S.lineSpace) * k
    val a = l.of(S.marginLeft) * 1.6f * k
    val b = size.width - l.of(S.marginRight) * 1.6f * k
    val thick = em * (.34f + l.of(S.fontWeight) / 4000f)
    var y = (l.of(S.marginTop) + 16) * k + em * .5f
    val lengths = floatArrayOf(1f, .96f, .62f, 1f, .98f, .93f, .4f, 1f, .95f, .97f, .7f)
    var n = 0
    while (y < size.height + em) {
        val last = n % lengths.size in setOf(2, 6, 10)
        val first = n == 0 || (n - 1) % lengths.size in setOf(2, 6, 10)
        val from = a + if (first && l.of(S.indent)) l.of(S.indentSize) * em else 0f
        val full = if (l.of(S.justify) && !last) 1f else lengths[n % lengths.size]
        drawLine(ink.copy(alpha = .62f), Offset(from, y), Offset(a + (b - a) * full, y), thick)
        y += pitch * if (last) 1 + l.of(S.paragraphSpace) / 100f else 1f
        n++
    }
}

fun Stage.saveLayout() =
    askWords(
        say(Res.string.layout_save),
        generateSequence(1) { it + 1 }
            .map {
                if (it == 1) say(Res.string.layout_mine) else say(Res.string.layout_mine_more, it)
            }
            .first { n -> Layouts.list().none { it.name == n } },
    ) { n ->
        // Built-in layout names are reserved.
        val name = n.trim()
        if (Layouts.ours.any { it.name.equals(name, true) }) toast(say(Res.string.layout_taken))
        else {
            Layouts.save(name)
            toast(say(Res.string.layout_saved))
        }
    }

private fun Stage.layoutMenu(l: Layout) =
    sheet(clear = true) {
        SheetBody(head = { SheetTitle(l.name) }) {
            Further(
                stringResource(Res.string.layout_replace),
                stringResource(Res.string.layout_replace_about),
                Icons.refresh,
            ) {
                then { Layouts.save(l.name) }
            }
            Further(stringResource(Res.string.reader_rename), icon = Icons.edit) {
                then {
                    a.askWords(say(Res.string.reader_rename), l.name) { n ->
                        if (Layouts.ours.none { it.name.equals(n.trim(), true) })
                            Layouts.rename(l.name, n.trim())
                        else a.toast(say(Res.string.layout_taken))
                    }
                }
            }
            Further(stringResource(Res.string.delete), icon = Icons.trash) {
                then { Layouts.drop(l.name) }
            }
        }
    }

/**
 * The app's three fonts, the user's added ones, the selected one whatever it is, and links to more.
 */
@Composable
private fun Over.FontTiles() {
    val chosen = now(S.fontName)
    var files by remember { mutableIntStateOf(0) }
    val names =
        remember(chosen, files) {
            val own = Fonts.own().map { it.substringBeforeLast('.') }
            (Fonts.names().take(3) + own).let {
                if (chosen in it || chosen !in Fonts.names()) it else listOf(chosen) + it
            }
        }
    Row(
        Modifier.fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 6.dp)
            .selectableGroup(),
        Arrangement.spacedBy(8.dp),
    ) {
        for (n in names) {
            val mine = Fonts.removable(n) != null
            FontTile(
                n.removeSuffix(" Hyperlegible"),
                family(n),
                n == chosen,
                if (mine) ({ a.askFont(n) { files++ } }) else null,
            ) {
                S.fontName.set(n)
            }
        }
        FontTile(stringResource(Res.string.font_add), null, false, icon = Icons.plus) {
            a.addFont { files++ }
        }
        FontTile(stringResource(Res.string.font_all), null, false, icon = Icons.search) {
            a.fontList()
        }
    }
}

@Composable
private fun FontTile(
    name: String,
    family: FontFamily?,
    on: Boolean,
    onHold: (() -> Unit)? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit,
) {
    val c = Look.colors
    Column(
        Modifier.width(88.dp)
            .height(63.dp)
            .clip(Shapes.tile)
            .border(if (on) 2.dp else 1.dp, if (on) c.accent else c.frame, Shapes.tile)
            .combinedClickable(
                role = if (icon == null) Role.RadioButton else Role.Button,
                onLongClickLabel =
                    if (onHold != null) stringResource(Res.string.reader_hold) else null,
                onLongClick = onHold,
                onClick = onClick,
            )
            .semantics { if (icon == null) selected = on },
        Arrangement.Center,
        Alignment.CenterHorizontally,
    ) {
        if (icon != null) Icon(icon, null, Modifier.height(28.dp).size(20.dp), c.text)
        else
            Text(
                "Ag",
                color = c.text,
                style =
                    Look.type.body.copy(fontFamily = family, fontSize = 20.sp, lineHeight = 28.sp),
            )
        Text(
            name,
            Modifier.padding(horizontal = 4.dp),
            if (on) c.accent else c.soft,
            style = chosenIn(Look.type.tiny, on),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable private fun family(name: String): FontFamily = Fonts.rememberFamily(name, 400)

/** Imports a font file of the user and selects it. */
fun Stage.addFont(done: (String) -> Unit) =
    pick("*/*") { f ->
        Work.run({ Fonts.add(f.name, f.bytes) }) { name ->
            if (name == null) toast(say(Res.string.font_wrong))
            else {
                S.fontName.set(name)
                done(name)
            }
        }
    }

private fun Stage.askFont(name: String, done: () -> Unit) =
    ask(name, say(Res.string.font_delete_about), say(Res.string.delete)) {
        Fonts.remove(name)
        if (S.fontName() == name) S.fontName.reset()
        done()
    }

/** All fonts, each rendered in itself. */
fun Stage.fontList() =
    sheet(clear = true) {
        var find by rememberSaveable { mutableStateOf("") }
        var files by remember { mutableIntStateOf(0) }
        val chosen = now(S.fontName)
        val names =
            remember(files, find) { Fonts.names().filter { it.contains(find.trim(), true) } }
        SheetBody(
            .64f,
            full = true,
            scrolls = false,
            head = {
                SheetTitle(stringResource(Res.string.font_all_title))
                SearchField(
                    find,
                    { find = it },
                    stringResource(Res.string.font_search),
                    Modifier.padding(bottom = 6.dp),
                )
            },
        ) {
            LazyColumn(Modifier.weight(1f).selectableGroup()) {
                items(names, key = { it }) { n ->
                    val mine = remember(n) { Fonts.removable(n) != null }
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(Shapes.tag)
                            .combinedClickable(role = Role.RadioButton) { S.fontName.set(n) }
                            .semantics { selected = n == chosen }
                            .heightIn(min = 48.dp),
                        Arrangement.spacedBy(8.dp),
                        Alignment.CenterVertically,
                    ) {
                        Text(
                            n,
                            Modifier.weight(1f),
                            if (n == chosen) Look.colors.accent else Look.colors.text,
                            style =
                                Look.type.body.copy(
                                    fontFamily = family(n),
                                    fontSize = 18.sp,
                                    lineHeight = 26.sp,
                                ),
                        )
                        if (mine)
                            IconTap(
                                Icons.trash,
                                stringResource(Res.string.font_delete, n),
                                { a.askFont(n) { files++ } },
                                tint = Look.colors.soft,
                            )
                        if (n == chosen)
                            Icon(Icons.check, null, Modifier.size(20.dp), Look.colors.accent)
                    }
                }
            }
            Words(stringResource(Res.string.font_add_about), icon = Icons.plus) {
                a.addFont { files++ }
            }
        }
    }

// ---- Page

@Composable
private fun Over.PagePart() {
    BrightnessLines()
    Group(stringResource(Res.string.look_margins))
    Number(stringResource(Res.string.margin_left), S.marginLeft, 0..120)
    Number(stringResource(Res.string.margin_right), S.marginRight, 0..120)
    Number(stringResource(Res.string.margin_top), S.marginTop, 0..120)
    Number(stringResource(Res.string.margin_bottom), S.marginBottom, 0..120)
    Resets(
        stringResource(Res.string.look_reset_margins),
        S.marginLeft,
        S.marginRight,
        S.marginTop,
        S.marginBottom,
    )
    Group(stringResource(Res.string.look_layout))
    Further(
        stringResource(Res.string.reading_mode),
        icon = Icons.pages,
        value = stringResource(modeName(fromSettings { ReadingMode.now })),
    ) {
        a.readingModeSettings()
    }
    Further(
        stringResource(Res.string.setting_bottom),
        stringResource(Res.string.set_line_about),
        Icons.info,
    ) {
        a.bottomLineSettings()
    }
    Group(stringResource(Res.string.look_focus))
    Switch(stringResource(Res.string.look_first_word), S.firstWord)
    Switch(stringResource(Res.string.look_first_letters), S.firstChars)
    Group(stringResource(Res.string.look_eyes))
    Switch(
        stringResource(Res.string.look_warm),
        S.blueFilter,
        stringResource(Res.string.look_warm_about),
    )
    OnlyIf(now(S.blueFilter)) {
        Slide(
            stringResource(Res.string.look_warm_strength),
            now(S.blueFilterStrength),
            5..80,
            5,
            { "$it%" },
        ) {
            S.blueFilterStrength.set(it)
        }
    }
    Group(stringResource(Res.string.look_screen))
    Switch(stringResource(Res.string.look_clock_bar), S.systemBar)
    Switch(
        stringResource(Res.string.look_full),
        S.fullScreen,
        stringResource(Res.string.look_full_about),
    )
    Switch(stringResource(Res.string.look_notch), S.fitNotch)
    Switch(stringResource(Res.string.look_awake), S.keepAwake)
    OnlyIf(now(S.keepAwake)) {
        val forGood = stringResource(Res.string.look_awake_always)
        val times = listOf(1, 2, 5, 10, 30, 0)
        Further(
            stringResource(Res.string.look_awake_time),
            value = awake(now(S.awakeMinutes), forGood),
        ) {
            a.choose(
                say(Res.string.look_awake),
                times,
                S.awakeMinutes(),
                true,
                { awake(it, forGood) },
            ) {
                S.awakeMinutes.set(it)
            }
        }
    }
}

@Composable
private fun awake(minutes: Int, always: String) =
    if (minutes == 0) always else stringResource(Res.string.after_minutes, minutes)

internal val rotations =
    listOf(
        Res.string.rotate_auto,
        Res.string.rotate_wide,
        Res.string.rotate_tall,
        Res.string.rotate_wide_back,
        Res.string.rotate_tall_back,
        Res.string.rotate_wide_both,
        Res.string.rotate_tall_both,
    )

fun Stage.askRotation(clear: Boolean = false) =
    choose(Res.string.look_rotation, rotations, S.orientation(), clear) { S.orientation.set(it) }

/** Page brightness. */
@Composable
fun Over.BrightnessLines() {
    val now = now(S.brightness)
    Slide(
        stringResource(Res.string.brightness),
        if (now < 0) 50 else now,
        0..100,
        1,
        { if (now < 0) stringResource(Res.string.brightness_auto) else "$it%" },
        less = { Icon(Icons.sun, null, Modifier.size(15.dp), Look.colors.soft) },
        more = { Icon(Icons.sun, null, Modifier.size(22.dp), Look.colors.text) },
        live = true,
    ) {
        S.brightness.set(it)
    }
    Switch(
        stringResource(Res.string.brightness_auto),
        now < 0,
        stringResource(Res.string.brightness_auto_about),
    ) {
        S.brightness.set(if (it) -1 else 50)
    }
    val minutes = now(S.autoBrightMinutes)
    Switch(
        stringResource(Res.string.brightness_resume),
        S.autoBrightResume,
        stringResource(Res.string.brightness_resume_about, minutes),
    )
    OnlyIf(now(S.autoBrightResume)) {
        Number(stringResource(Res.string.minutes), S.autoBrightMinutes, 5..240, 5)
    }
    Switch(stringResource(Res.string.brightness_edge), S.edgeBright)
    OnlyIf(now(S.edgeBright)) {
        val l = stringResource(Res.string.side_left)
        val r = stringResource(Res.string.side_right)
        Segments(listOf(false, true), now(S.edgeBrightRight), { S.edgeBrightRight.set(it) }) {
            if (it) r else l
        }
    }
}

fun Stage.brightnessPanel() = sheet(clear = true) { SheetBody { BrightnessLines() } }

// Page themes

/** Display names of the built-in themes. */
@Composable
fun themeName(name: String): String =
    when (name) {
        Themes.DAY -> Res.string.page_day
        Themes.NIGHT -> Res.string.page_night
        "Pure white" -> Res.string.page_white
        "Old paper" -> Res.string.page_old
        "Light weave" -> Res.string.page_weave
        "True black" -> Res.string.page_black
        "Deep blue" -> Res.string.page_blue
        "Slate" -> Res.string.page_slate
        "Meadow" -> Res.string.page_meadow
        "Rose" -> Res.string.page_rose
        "Parchment" -> Res.string.page_parchment
        "Leather" -> Res.string.page_leather
        "Cradle night" -> Res.string.page_cradle_night
        "Cradle day" -> Res.string.page_cradle_day
        "Night weave" -> Res.string.page_night_weave
        else -> null
    }?.let { stringResource(it) } ?: name

/** A repeating background tile; null while loading and for no background. */
@Composable
private fun rememberTile(id: String): ImageBitmap? {
    return produceState<ImageBitmap?>(null, id) {
            value = null
            Work.run({ Textures.tile(id) }, {}) { value = it }
        }
        .value
}

@Composable
internal fun Modifier.paper(id: String, color: Int): Modifier {
    val tile = rememberTile(id)
    val own = id.startsWith("file:")
    val brush =
        remember(tile) {
            tile?.let { ShaderBrush(ImageShader(it, TileMode.Repeated, TileMode.Repeated)) }
        }
    return drawBehind {
        drawRect(Color(color or 0xFF000000.toInt()))
        if (own && tile != null) {
            val k = maxOf(size.width / tile.width, size.height / tile.height)
            drawImage(
                tile,
                dstSize =
                    androidx.compose.ui.unit.IntSize(
                        (tile.width * k).toInt(),
                        (tile.height * k).toInt(),
                    ),
            )
        } else if (brush != null) drawRect(brush)
    }
}

@Composable
private fun Over.ThemesPart() {
    PagePreview(sampleText(), Modifier.padding(top = 6.dp).fillMaxWidth().height(150.dp))
    ChosenTheme(Modifier.padding(top = 10.dp))
    PageThemes { t ->
        if (t.name == Themes.DAY || t.name == Themes.NIGHT) null else ({ a.themeMenu(t) })
    }
    Text(
        stringResource(Res.string.theme_hold),
        Modifier.padding(top = 8.dp),
        Look.colors.soft,
        style = Look.type.tiny,
    )
    OnlyIf(now(S.texture).isNotEmpty()) {
        var open by rememberSaveable { mutableStateOf(false) }
        ListRow(stringResource(Res.string.theme_ground), onClick = { open = !open }) {
            Icon(
                Icons.down,
                null,
                Modifier.size(18.dp).rotate(if (open) 180f else 0f),
                Look.colors.faint,
            )
        }
        if (open) {
            Slide(
                stringResource(Res.string.background_clear),
                100 - now(S.textureAlpha),
                0..100,
                1,
                { "$it%" },
            ) {
                S.textureAlpha.set(100 - it)
            }
            Slide(
                stringResource(Res.string.background_blur),
                now(S.textureBlur),
                0..100,
                1,
                { "$it" },
            ) {
                S.textureBlur.set(it)
            }
            Resets(stringResource(Res.string.look_reset_background), S.textureAlpha, S.textureBlur)
        }
    }
    Words(stringResource(Res.string.theme_picture_add), icon = Icons.image) { a.addPicture() }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        Arrangement.spacedBy(12.dp),
    ) {
        Words(stringResource(Res.string.theme_save), icon = Icons.plus) { a.saveTheme() }
        Words(stringResource(Res.string.reader_import), icon = Icons.download) {
            a.pick("*/*") { f ->
                a.toast(
                    try {
                        val n = Themes.import(f.bytes.decodeToString())
                        say(Res.plurals.themes_added, n, n)
                    } catch (_: io.github.wotevu.bookcradle.json.JSONException) {
                        say(Res.string.theme_file_wrong)
                    }
                )
            }
        }
        Words(stringResource(Res.string.reader_export), icon = Icons.send) {
            a.save("book-cradle-themes.json", "application/json") {
                Themes.export().encodeToByteArray()
            }
        }
    }
    Switch(
        stringResource(Res.string.theme_colours_only),
        S.themeColorsOnly,
        stringResource(Res.string.theme_colours_only_about),
    )
    Group(stringResource(Res.string.theme_own))
    ColourLine(stringResource(Res.string.colour_text), S.fontColor)
    ColourLine(stringResource(Res.string.colour_page), S.backColor)
    ColourLine(stringResource(Res.string.set_link_day), S.linkDay)
    ColourLine(stringResource(Res.string.colour_links_night), S.linkNight)
    Resets(
        stringResource(Res.string.look_reset_colours),
        S.fontColor,
        S.backColor,
        S.texture,
        S.textureAlpha,
        S.textureBlur,
        S.linkDay,
        S.linkNight,
    )
    Hairline()
    Further(
        stringResource(Res.string.set_day_night),
        icon = Icons.moon,
        about = stringResource(Res.string.day_night_page_about),
    ) {
        a.dayNightSettings()
    }
    Further(
        stringResource(Res.string.setting_pictures),
        icon = Icons.image,
        about = stringResource(Res.string.setting_pictures_about),
    ) {
        a.pictureSettings()
    }
}

/** Text input sheet. */
fun Stage.askWords(
    title: String,
    was: String,
    lines: Int = 1,
    yes: String = say(Res.string.save),
    done: (String) -> Unit,
) = sheet {
    var t by rememberSaveable { mutableStateOf(was) }
    SheetBody(
        head = { SheetTitle(title) },
        foot = {
            NoYes(
                stringResource(Res.string.cancel),
                ::close,
                yes,
                { then { done(t) } },
                t.isNotBlank(),
            )
        },
    ) {
        Field(
            t,
            { t = it },
            title,
            Modifier.typeHere(),
            lines = lines,
            onAction = { if (t.isNotBlank()) then { done(t) } },
        )
    }
}

fun Stage.saveTheme() =
    askWords(
        say(Res.string.theme_save),
        if (S.theme() in setOf(Themes.DAY, Themes.NIGHT)) say(Res.string.theme_mine) else S.theme(),
    ) {
        Themes.save(Themes.current(it.trim()))
        S.theme.set(it.trim())
        toast(say(Res.string.theme_saved))
    }

private fun Stage.themeMenu(t: Theme) =
    sheet(clear = true) {
        SheetBody(head = { SheetTitle(themeName(t.name)) }) {
            Further(
                stringResource(Res.string.theme_replace),
                stringResource(Res.string.theme_replace_about),
                Icons.refresh,
            ) {
                then { Themes.save(Themes.current(t.name)) }
            }
            Further(stringResource(Res.string.reader_rename), icon = Icons.edit) {
                then {
                    a.askWords(say(Res.string.reader_rename), t.name) { n ->
                        val on = S.theme() == t.name
                        Themes.drop(t.name)
                        Themes.save(Theme(n.trim(), t.text, t.back, t.texture, t.all))
                        if (on) S.theme.set(n.trim())
                    }
                }
            }
            Further(stringResource(Res.string.delete), icon = Icons.trash) {
                then {
                    Themes.drop(t.name)
                    Textures.tidy()
                }
            }
        }
    }

/** Makes a theme from a picture on the phone, with a readable text colour. */
fun Stage.addPicture() =
    pick("image/*") { f ->
        val made = Textures.add(f.bytes)
        if (made == null) toast(say(Res.string.background_wrong))
        else {
            val (id, dark) = made
            val names = Themes.list().map { it.name }
            val name =
                generateSequence(1) { it + 1 }
                    .map { say(Res.string.theme_picture, it) }
                    .first { it !in names }
            val t =
                if (dark) Theme(name, 0xFFCCCCCC.toInt(), 0xFF000000.toInt(), id)
                else Theme(name, 0xFF222222.toInt(), 0xFFFFFFFF.toInt(), id)
            Themes.save(t)
            Themes.apply(t)
            toast(say(Res.string.theme_picture_done))
        }
    }
