package io.github.wotevu.bookcradle.config

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.ReadingMode
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.look.ButtonKind
import io.github.wotevu.bookcradle.look.CradleButton
import io.github.wotevu.bookcradle.look.EDGE
import io.github.wotevu.bookcradle.look.IconTap
import io.github.wotevu.bookcradle.look.Icons
import io.github.wotevu.bookcradle.look.ListRow
import io.github.wotevu.bookcradle.look.Look
import io.github.wotevu.bookcradle.look.Shapes
import io.github.wotevu.bookcradle.look.Toggle
import io.github.wotevu.bookcradle.look.fromSettings
import io.github.wotevu.bookcradle.reader.Zones
import io.github.wotevu.bookcradle.res.*
import kotlin.math.abs
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** A rectangle in fractions of the diagram. */
class Frame(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    operator fun contains(p: Pair<Float, Float>) =
        p.first > left && p.first < right && p.second > top && p.second < bottom
}

/**
 * A tappable area of the diagram: its position, label and action. [put] is null if the action
 * cannot be changed.
 */
class Spot(
    val frames: List<Frame>,
    val name: StringResource,
    val act: Act,
    val put: ((Act) -> Unit)?,
)

/** The diagrams; each keeps its own selection. */
enum class Field {
    NINE,
    ZONES,
    SWIPES,
}

/** The nine squares and preset layouts as the reader uses them ([Zones]). */
object Squares {
    val names =
        listOf(
            Res.string.set_sq_1,
            Res.string.set_sq_2,
            Res.string.set_sq_3,
            Res.string.set_sq_4,
            Res.string.set_sq_5,
            Res.string.set_sq_6,
            Res.string.set_sq_7,
            Res.string.set_sq_8,
            Res.string.set_sq_9,
        )

    /** Initial squares: the top and bottom rows take over the zones' actions. */
    fun first(): List<Act> =
        List(9) {
            if (it < 3) Act.of(S.tapTop()) else if (it > 5) Act.of(S.tapBottom()) else Act.NONE
        }

    private const val T = 1 / 3f

    /** An unassigned middle square opens the menu, so that it can always be opened. */
    fun nine(acts: List<Act>): List<Spot> = acts.mapIndexed { i, a ->
        val x = i % 3
        val y = i / 3
        Spot(
            listOf(Frame(x * T, y * T, (x + 1) * T, (y + 1) * T)),
            names[i],
            if (i == 4 && a == Act.NONE) Act.MENU else a,
        ) { new ->
            S.save(
                S.grid,
                (Zones.grid() ?: first()).toMutableList().also { it[i] = new }.map { it.name },
            )
        }
    }

    fun zones(layout: Int): List<Spot> =
        Zones.layouts[layout.coerceIn(Zones.layouts.indices)].map { z ->
            val p: Pref<String>? =
                when (z.part) {
                    Zones.Part.UP -> S.tapTop
                    Zones.Part.DOWN -> S.tapBottom
                    Zones.Part.MENU -> null
                }
            Spot(
                z.boxes.map { Frame(it.left, it.top, it.right, it.bottom) },
                when (z.part) {
                    Zones.Part.UP -> Res.string.set_zone_up
                    Zones.Part.DOWN -> Res.string.set_zone_down
                    Zones.Part.MENU -> Res.string.set_zone_menu
                },
                Zones.act(z.part),
                p?.let { { a -> it.set(a.name) } },
            )
        }

    fun swipes(): List<Spot> {
        val side = .34f
        fun s(name: StringResource, p: Pref<String>, l: Float, t: Float, r: Float, b: Float) =
            Spot(listOf(Frame(l, t, r, b)), name, Act.of(p())) { p.set(it.name) }
        return listOf(
            s(Res.string.set_swipe_up, S.swipeUp, 0f, 0f, 1f, .26f),
            s(Res.string.set_swipe_left, S.swipeLeft, 0f, .27f, side + .15f, .73f),
            s(Res.string.set_swipe_right, S.swipeRight, side + .17f, .27f, 1f, .73f),
            s(Res.string.set_swipe_down, S.swipeDown, 0f, .74f, 1f, 1f),
        )
    }

    /**
     * Whether the reader menu can still be opened by something every phone has: a tap, swipe, shake
     * or side key. Arrow keys and headsets do not count.
     */
    fun menuReached(): Boolean {
        val grid = Zones.grid() ?: return true
        return grid[4] == Act.NONE ||
            Act.MENU in grid ||
            listOf(
                    S.longTap,
                    S.shake,
                    S.swipeLeft,
                    S.swipeRight,
                    S.swipeDown,
                    S.swipeUp,
                    S.keyVolumeUp,
                    S.keyVolumeDown,
                    S.keyBack,
                )
                .any { it() == Act.MENU.name } ||
            S.miniBar() &&
                listOf(
                        S.barLeft,
                        S.barMiddle,
                        S.barRight,
                        S.barLongLeft,
                        S.barLongMiddle,
                        S.barLongRight,
                    )
                    .any { it() == Act.MENU.name }
    }
}

/** Position and maximum width of an area's label. */
class Seat(val x: Float, val y: Float, val wide: Float)

/**
 * Finds where to put the label of spot [i] in a diagram [wide] by [high]. Later spots overlap
 * earlier ones, so the visible part may be irregular: the label must lie entirely within one
 * rectangle of its own spot, as close to that rectangle's centre and as wide as possible.
 */
internal fun seat(spots: List<Spot>, i: Int, wide: Float, high: Float): Seat {
    fun mine(f: Frame, x: Float, y: Float) =
        (x / wide to y / high).let { p ->
            p in f && spots.drop(i + 1).none { s -> s.frames.any { p in it } }
        }
    val parts = spots[i].frames.sortedByDescending { (it.right - it.left) * (it.bottom - it.top) }
    for (half in listOf(38f, 30f, 24f, 19f)) for (f in parts) {
        val cx = (f.left + f.right) / 2 * wide
        val cy = (f.top + f.bottom) / 2 * high
        fun fits(x: Float, y: Float) =
            listOf(-half, -half / 2, 0f, half / 2, half).all { dx ->
                listOf(-22f, -11f, 0f, 11f, 22f).all { dy -> mine(f, x + dx, y + dy) }
            }
        val at =
            (-24..24)
                .flatMap { a -> (-24..24).map { c -> cx + a * wide / 48 to cy + c * high / 48 } }
                .filter { fits(it.first, it.second) }
                .minByOrNull { abs(it.first - cx) + abs(it.second - cy) }
        if (at != null) return Seat(at.first / wide, at.second / high, half * 2)
    }
    val f = parts[0]
    return Seat((f.left + f.right) / 2, (f.top + f.bottom) / 2, 38f)
}

private const val WIDE = 148f
private const val HIGH = 280f

/**
 * Diagram of a screen with its areas; tapping one selects it. Areas are filled with the background
 * colour, not transparent, because they can overlap. On e-ink every line is black, so the selected
 * one is filled grey.
 */
@Composable
private fun PagePicture(spots: List<Spot>, chosen: Int, onChoose: (Int) -> Unit, marks: Boolean) {
    val c = Look.colors
    val seats =
        remember(spots.map { it.frames.map { f -> listOf(f.left, f.top, f.right, f.bottom) } }) {
            spots.indices.map { seat(spots, it, WIDE, HIGH) }
        }
    Box(
        Modifier.size(168.dp, 300.dp)
            .border(1.dp, c.outline, Shapes.card)
            .padding(10.dp)
            .selectableGroup()
    ) {
        spots.forEachIndexed { i, s ->
            val on = i == chosen
            val words =
                stringResource(
                    Res.string.set_spot_says,
                    stringResource(s.name),
                    stringResource(s.act.words.name),
                )
            for (f in s.frames) Box(
                Modifier.offset((f.left * WIDE).dp, (f.top * HIGH).dp)
                    .size(((f.right - f.left) * WIDE).dp, ((f.bottom - f.top) * HIGH).dp)
                    .padding(2.dp)
                    .clip(Shapes.chosen)
                    .background(if (on && c.paper) c.accentBg else c.bg)
                    .border(if (on) 2.dp else 1.dp, if (on) c.accent else c.frame, Shapes.chosen)
                    .selectable(on, role = Role.RadioButton) { onChoose(i) }
                    .semantics { contentDescription = words }
            )
        }
        spots.forEachIndexed { i, s ->
            val at = seats[i]
            val ink = if (i == chosen) c.accent else c.soft
            val word = stringResource(s.act.words.short)
            val long = word.split(' ').any { it.length > 7 } && at.wide < 56
            val w = if (long) 50f else maxOf(at.wide - 4, 44f)
            // Drawing only: the area underneath handles the tap and carries the semantics.
            Column(
                Modifier.offset((at.x * WIDE - w / 2).dp, (at.y * HIGH - 26).dp)
                    .size(w.dp, 52.dp)
                    .clearAndSetSemantics {},
                Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
                Alignment.CenterHorizontally,
            ) {
                Icon(s.act.words.icon, null, Modifier.size(17.dp), ink)
                // A single long word uses a smaller font instead of being broken.
                Text(
                    word,
                    color = ink,
                    style =
                        Look.type.tag.copy(
                            fontSize = if (long) 8.sp else 10.5.sp,
                            lineHeight = 12.sp,
                            fontWeight = Look.type.body.fontWeight,
                            letterSpacing = 0.sp,
                        ),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (marks) Corner()
    }
}

/** The bookmark corner is drawn on top of everything. */
@Composable
private fun Corner() {
    if (!fromSettings { S.tapBookmark() }) return
    Box(
        Modifier.offset((WIDE - 25).dp, 1.dp)
            .size(24.dp)
            .clip(Shapes.chosen)
            .background(Look.colors.bg)
            .border(1.dp, Look.colors.frame, Shapes.chosen)
            .clearAndSetSemantics {},
        Alignment.Center,
    ) {
        Icon(Icons.bookmark, null, Modifier.size(14.dp), Look.colors.accent)
    }
}

/** The selected area's action, with a button to change it. */
@Composable
private fun Chosen(s: Spot, vm: SettingsViewModel) =
    Column(Modifier.padding(top = 6.dp)) {
        val name = stringResource(s.name)
        Text(name.uppercase(), color = Look.colors.accent, style = Look.type.over)
        Text(
            stringResource(s.act.words.name),
            Modifier.padding(top = 2.dp),
            style = Look.type.strong,
        )
        Text(
            if (s.put != null) stringResource(Res.string.set_one_of, Act.entries.size)
            else stringResource(Res.string.set_always),
            Modifier.padding(top = 2.dp),
            Look.colors.soft,
            style = Look.type.tiny,
        )
        if (s.put != null)
            CradleButton(
                stringResource(Res.string.set_change),
                { vm.show(Ask.Action(name, s.act, s.put)) },
                Modifier.fillMaxWidth().padding(top = 10.dp),
                ButtonKind.OUTLINED,
                small = true,
            )
    }

@Composable
private fun Map(
    spots: List<Spot>,
    chosen: Int,
    vm: SettingsViewModel,
    field: Field,
    hint: StringResource,
    marks: Boolean,
    below: @Composable () -> Unit = {},
) =
    Row(Modifier.fillMaxWidth().padding(horizontal = EDGE), Arrangement.spacedBy(16.dp)) {
        val at = chosen.coerceIn(spots.indices)
        PagePicture(spots, at, { vm.pick(field, it) }, marks)
        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) {
            Text(stringResource(hint), color = Look.colors.soft, style = Look.type.tiny)
            Chosen(spots[at], vm)
            below()
        }
    }

@Composable
internal fun TapsMap(vm: SettingsViewModel) = Column {
    val square by vm.square.collectAsStateWithLifecycle()
    val state = fromSettings { listOf(S.grid(), S.tapZones(), S.tapTop(), S.tapBottom()) }
    val nine = remember(state) { Zones.grid() }
    val spots = remember(state) { nine?.let(Squares::nine) ?: Squares.zones(S.tapZones()) }
    val field = if (nine != null) Field.NINE else Field.ZONES
    // Above everything it changes, so that it stays where it is.
    val on = nine != null
    ListRow(
        stringResource(Res.string.set_nine),
        Modifier.padding(start = BESIDE, end = BESIDE, bottom = 8.dp)
            .toggleable(on, role = Role.Switch, onValueChange = vm::squares),
        about = stringResource(Res.string.set_nine_about),
    ) {
        Toggle(on, null)
    }
    // Initially the middle square is selected, or for zones the previous-page zone.
    Map(
        spots,
        square[field] ?: if (on) 4 else spots.indexOfFirst { it.put != null },
        vm,
        field,
        if (on) Res.string.set_tap_square else Res.string.set_tap_zone,
        true,
    )
    if (fromSettings { !Squares.menuReached() })
        Row(Modifier.padding(start = EDGE, end = EDGE, top = 10.dp), Arrangement.spacedBy(8.dp)) {
            Icon(Icons.info, null, Modifier.size(16.dp), Look.colors.red)
            Text(
                stringResource(Res.string.set_no_menu),
                color = Look.colors.red,
                style = Look.type.small,
            )
        }
    Over(stringResource(Res.string.set_layouts), Modifier.padding(horizontal = BESIDE))
    Layouts(if (on) -1 else S.tapZones(), vm::zones)
}

/** Thumbnails of the seven preset layouts. */
@Composable
private fun Layouts(chosen: Int, onChoose: (Int) -> Unit) =
    Row(
        Modifier.fillMaxWidth()
            .padding(top = 4.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = EDGE)
            .selectableGroup(),
        Arrangement.spacedBy(8.dp),
    ) {
        val c = Look.colors
        Zones.layouts.forEachIndexed { i, zones ->
            val on = i == chosen
            val name = stringResource(Res.string.set_layout_n, i + 1)
            Canvas(
                Modifier.size(46.dp, 74.dp)
                    .clip(Shapes.chosen)
                    .border(if (on) 2.dp else 1.dp, if (on) c.accent else c.line, Shapes.chosen)
                    .selectable(on, role = Role.RadioButton) { onChoose(i) }
                    .semantics { contentDescription = name }
                    .padding(4.dp)
            ) {
                for (z in zones) for (b in z.boxes) {
                    val at = Offset(b.left * size.width, b.top * size.height)
                    val s = Size(b.width * size.width, b.height * size.height)
                    val gap = 1.dp.toPx()
                    drawRect(c.bg, at, s)
                    drawRoundRect(
                        when (z.part) {
                            Zones.Part.UP -> c.card3
                            Zones.Part.DOWN -> c.faint
                            Zones.Part.MENU -> c.accent
                        },
                        at + Offset(gap / 2, gap / 2),
                        Size(s.width - gap, s.height - gap),
                        CornerRadius(2.dp.toPx()),
                    )
                }
            }
        }
    }

@Composable
internal fun SwipesMap(vm: SettingsViewModel) {
    val square by vm.square.collectAsStateWithLifecycle()
    val state = fromSettings {
        listOf(S.swipeUp(), S.swipeDown(), S.swipeLeft(), S.swipeRight(), S.readingMode())
    }
    Map(
        remember(state) { Squares.swipes() },
        square[Field.SWIPES] ?: 1,
        vm,
        Field.SWIPES,
        Res.string.set_tap_swipe,
        false,
    ) {
        Text(
            stringResource(
                if (ReadingMode.now.pages) Res.string.set_swipe_note_pages
                else Res.string.set_swipe_note
            ),
            color = Look.colors.soft,
            style = Look.type.tiny,
        )
    }
}

/** Keys added by pressing them. */
@Composable
internal fun OtherKeys(vm: SettingsViewModel) = Column {
    val keys = fromSettings { KeyMap.now() }
    for ((k, act) in keys) {
        val name = KeyMap.name(k)
        Row(verticalAlignment = Alignment.CenterVertically) {
            ListRow(
                name,
                Modifier.weight(1f),
                onClick = { vm.show(Ask.Action(name, act) { KeyMap.put(k, it) }) },
            ) {
                Value(stringResource(act.words.name))
            }
            IconTap(
                Icons.x,
                stringResource(Res.string.set_key_remove, name),
                { KeyMap.drop(k) },
                tint = Look.colors.soft,
            )
        }
        Between()
    }
    ListRow(
        stringResource(Res.string.set_add_key),
        icon = Icons.plus,
        about = stringResource(Res.string.set_add_key_about),
        onClick = { vm.show(Ask.Key) },
    )
}
