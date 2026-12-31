package io.github.wotevu.bookcradle.book

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.look.*
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.BackHandler
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun EditPage(vm: EditViewModel, ways: Ways) {
    val s by vm.state.collectAsStateWithLifecycle()
    val n = if (s.loaded is Part.Here) s.changes.size else 0
    var leaving by remember { mutableStateOf(false) }
    var link by remember { mutableStateOf(false) }
    val leave = { if (n > 0) leaving = true else ways.back() }
    BackHandler(n > 0) { leaving = true }
    LifecycleStartEffect(vm) {
        onStopOrDispose {
            if (S.askAtStart()) {
                leaving = false
                link = false
                vm.closeCovers()
            }
        }
    }
    PageFrame {
        Column {
            TopBar(stringResource(Res.string.edit_details), onBack = leave) {
                if (s.loaded is Part.Here && s.may)
                    Chip(
                        stringResource(
                            if (s.allLocked) Res.string.edit_unlock_all
                            else Res.string.edit_lock_all
                        ),
                        Modifier.padding(end = 10.dp),
                        if (s.allLocked) Icons.unlock else Icons.lock,
                        small = true,
                        onClick = vm::lockAll,
                    )
            }
            if (NotNow(s.loaded, s.may, vm::load, ways)) return@PageFrame
            Column(
                Modifier.weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = EDGE, end = EDGE, top = 2.dp, bottom = FOOT)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Fields(s, vm, ways) { link = true }
            }
        }
        if (s.loaded is Part.Here && s.may)
            Foot(
                stringResource(Res.string.cancel),
                leave,
                if (n == 0) stringResource(Res.string.save)
                else pluralStringResource(Res.plurals.edit_save, n, n),
                { vm.save(ways::back) },
                n > 0 && !s.saving,
            )
    }
    if (leaving)
        BottomSheet({ leaving = false }) {
            SheetTitle(pluralStringResource(Res.plurals.edit_give_up, n, n))
            Text(stringResource(Res.string.edit_give_up_text), color = Look.colors.soft)
            SheetButtons(
                stringResource(Res.string.edit_give_up_yes),
                {
                    leaving = false
                    ways.back()
                },
                { leaving = false },
            )
        }
    if (link)
        BottomSheet({ link = false }) {
            LinkSheet({ link = false }) {
                link = false
                vm.coverFrom(it)
            }
        }
    s.covers?.let { c -> BottomSheet(vm::closeCovers) { CoverSheet(c, vm) } }
}

/** Shows a message instead of the screen if details cannot be edited; returns false if they can. */
@Composable
fun NotNow(loaded: Part<Unit>, may: Boolean, onAgain: () -> Unit, ways: Ways): Boolean {
    when {
        loaded is Part.NoServer ->
            QuietPage(
                stringResource(Res.string.edit_needs_server),
                stringResource(Res.string.edit_needs_server_text),
            ) {
                CradleButton(stringResource(Res.string.sign_in), ways::signIn)
            }
        loaded is Part.Waiting ->
            QuietPage(stringResource(Res.string.book_asking), "", rocking = true)
        loaded is Part.Failed ->
            QuietPage(
                stringResource(
                    if (loaded.said == null) Res.string.away_title else Res.string.did_not_work
                ),
                loaded.said ?: stringResource(Res.string.away_text),
            ) {
                CradleButton(stringResource(Res.string.try_again), onAgain, icon = Icons.refresh)
            }
        !may ->
            QuietPage(
                stringResource(Res.string.edit_not_allowed),
                stringResource(Res.string.edit_not_allowed_text),
            )
        else -> return false
    }
    return true
}

@Composable
private fun Fields(s: EditState, vm: EditViewModel, ways: Ways, onLink: () -> Unit) {
    val b = s.book ?: return
    Column(Modifier.padding(top = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Cover(b, 84.dp)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
                val name = stringResource(Res.string.edit_cover)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(name, Modifier.weight(1f), style = Look.type.strong)
                    Lock(name, EditViewModel.COVER in s.locks, { vm.lock(EditViewModel.COVER) })
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Chip(
                        stringResource(Res.string.edit_cover_search),
                        icon = Icons.search,
                        small = true,
                        onClick = vm::searchCovers,
                    )
                    Chip(
                        stringResource(Res.string.edit_cover_file),
                        icon = Icons.image,
                        small = true,
                    ) {
                        ways.pickPicture(vm::coverFrom)
                    }
                    Chip(
                        stringResource(Res.string.edit_cover_link),
                        icon = Icons.globe,
                        small = true,
                        onClick = onLink,
                    )
                    Chip(
                        stringResource(Res.string.edit_cover_book),
                        icon = Icons.file,
                        small = true,
                        onClick = vm::coverFromBook,
                    )
                    Chip(
                        stringResource(Res.string.edit_cover_made),
                        icon = Icons.text,
                        small = true,
                        onClick = vm::coverMade,
                    )
                }
            }
        }
    }
    @Composable fun one(d: Detail, m: Modifier = Modifier) = DetailField(d, s, vm, m)
    @Composable
    fun line(vararg l: Pair<Detail, Dp?>) =
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            for ((d, w) in l) one(d, if (w == null) Modifier.weight(1f) else Modifier.width(w))
        }
    Group(Res.string.edit_head_book) {
        one(Detail.TITLE)
        one(Detail.SUBTITLE)
        one(Detail.AUTHORS)
        one(Detail.SERIES)
        line(Detail.NUMBER to null, Detail.TOTAL to null)
    }
    Group(Res.string.book_about) {
        one(Detail.DESCRIPTION)
        one(Detail.GENRES)
        one(Detail.MOODS)
        one(Detail.TAGS)
    }
    Group(Res.string.edit_head_edition) {
        line(Detail.PUBLISHER to null, Detail.PUBLISHED to 124.dp)
        line(Detail.LANGUAGE to null, Detail.PAGES to 80.dp, Detail.AGE to 70.dp)
        line(Detail.ISBN13 to null, Detail.ISBN10 to 124.dp)
        one(Detail.CONTENT)
        one(Detail.WEB)
    }
    Column(Modifier.padding(top = 26.dp)) {
        Folded(Res.string.edit_sites, Detail.sites, s, vm)
        Folded(Res.string.edit_scores, Detail.scores, s, vm)
        Rule(inset = 0.dp)
    }
}

/** A named group of related fields. */
@Composable
private fun Group(name: StringResource, content: @Composable ColumnScope.() -> Unit) = Column {
    Text(
        stringResource(name),
        Modifier.padding(top = 28.dp, bottom = 4.dp).semantics { heading() },
        style = Look.type.section,
    )
    content()
}

/**
 * A collapsed section for rarely used fields. It shows how many it holds and opens by itself if one
 * of its values is invalid.
 */
@Composable
private fun Folded(name: StringResource, l: List<Detail>, s: EditState, vm: EditViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    val on = open || s.wrong in l
    Column {
        Rule(inset = 0.dp)
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button) { open = !on }
                .heightIn(min = 52.dp),
            Arrangement.spacedBy(8.dp),
            Alignment.CenterVertically,
        ) {
            Text(stringResource(name), Modifier.weight(1f), style = Look.type.strong)
            Text(
                "${l.count { s.now[it]?.empty == false }}",
                color = Look.colors.soft,
                style = Look.type.small,
            )
            Icon(if (on) Icons.up else Icons.down, null, Modifier.size(16.dp), Look.colors.soft)
        }
        if (on)
            for (two in l.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in two) DetailField(d, s, vm, Modifier.weight(1f))
                if (two.size == 1) Spacer(Modifier.weight(1f))
            }
        if (on) Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun DetailField(d: Detail, s: EditState, vm: EditViewModel, modifier: Modifier) {
    val name = stringResource(d.label)
    val h = s.now[d] ?: return
    Labelled(name, modifier, d.key in s.locks, { vm.lock(d.key) }) {
        if (d.kind == Detail.Kind.LIST) Pills(name, h.all) { vm.type(d, Held(it)) }
        else
            Field(
                h.text,
                { vm.type(d, Held(it)) },
                if (d == Detail.PUBLISHED) stringResource(Res.string.edit_date_hint)
                else stringResource(Res.string.edit_none),
                name = name,
                lines = if (d.kind == Detail.Kind.LONG) 4 else 1,
                keyboard =
                    if (d.kind == Detail.Kind.NUMBER) KeyboardType.Decimal else KeyboardType.Text,
                wrong = s.wrong == d,
            )
    }
}

/** A list field: entries with remove buttons, and a button that adds a line. */
@Composable
internal fun Pills(name: String, all: List<String>, onChange: (List<String>) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    val add = {
        text.trim().let { if (it.isNotEmpty() && it !in all) onChange(all + it) }
        text = ""
        adding = false
    }
    FlowRow(
        Modifier.fillMaxWidth().border(1.dp, Look.colors.outline, Shapes.tile).padding(8.dp),
        Arrangement.spacedBy(6.dp),
        Arrangement.spacedBy(6.dp),
    ) {
        for (x in all) Row(
            Modifier.clip(Shapes.chosen)
                .border(1.dp, Look.colors.frame, Shapes.chosen)
                .heightIn(min = 28.dp)
                .padding(start = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                x,
                Modifier.weight(1f, fill = false),
                style = Look.type.chipSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier.size(28.dp).clip(Shapes.pill).clickable(role = Role.Button) {
                    onChange(all - x)
                },
                Alignment.Center,
            ) {
                Icon(
                    Icons.x,
                    stringResource(Res.string.edit_take_out, x),
                    Modifier.size(11.dp),
                    Look.colors.faint,
                )
            }
        }
        if (!adding) {
            val says = stringResource(Res.string.edit_add_to, name)
            Box(
                Modifier.clip(Shapes.chosen)
                    .clickable(role = Role.Button) { adding = true }
                    .size(38.dp, 28.dp)
                    .semantics { contentDescription = says },
                Alignment.Center,
            ) {
                Icon(Icons.plus, null, Modifier.size(15.dp), Look.colors.accent)
            }
        }
    }
    if (adding)
        Field(
            text,
            { text = it },
            stringResource(Res.string.edit_add_hint),
            Modifier.padding(top = 6.dp),
            name = stringResource(Res.string.edit_add_to, name),
            onAction = add,
        ) {
            IconTap(
                Icons.check,
                stringResource(Res.string.edit_add),
                add,
                Modifier.size(34.dp),
                Look.colors.accent,
            )
        }
}

@Composable
private fun LinkSheet(onClose: () -> Unit, onTake: (String) -> Unit) {
    var url by rememberSaveable { mutableStateOf("") }
    val fits = Regex("https?://\\S+\\.\\S+").matches(url.trim())
    val take = { if (fits) onTake(url.trim()) }
    SheetTitle(stringResource(Res.string.edit_cover_link))
    Text(
        stringResource(Res.string.edit_link_text),
        Modifier.padding(bottom = 8.dp),
        Look.colors.soft,
        style = Look.type.small,
    )
    Field(
        url,
        { url = it },
        "https://",
        keyboard = KeyboardType.Uri,
        name = stringResource(Res.string.edit_cover_link),
        onAction = take,
    )
    SheetButtons(stringResource(Res.string.save), take, onClose, fits)
}

@Composable
private fun ColumnScope.CoverSheet(
    c: Finding<io.github.wotevu.bookcradle.core.CoverImage>,
    vm: EditViewModel,
) {
    SheetTitle(stringResource(Res.string.edit_covers))
    Text(
        stringResource(Res.string.edit_covers_text),
        Modifier.padding(bottom = 10.dp),
        Look.colors.soft,
        style = Look.type.small,
    )
    for (three in c.found.chunked(3)) Row(
        Modifier.padding(bottom = 10.dp),
        Arrangement.spacedBy(10.dp),
    ) {
        for (x in three) Column(
            Modifier.weight(1f).clip(Shapes.tag).clickable(
                onClickLabel = stringResource(Res.string.edit_take_cover),
                role = Role.Button,
            ) {
                vm.coverFrom(x.url)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Outside(x.url, Modifier.fillMaxWidth().aspectRatio(2f / 3))
            val wide = x.width
            val high = x.height
            if (wide != null && high != null)
                Text(
                    stringResource(Res.string.book_width_height, wide, high),
                    color = Look.colors.soft,
                    style = Look.type.tiny,
                )
        }
        repeat(3 - three.size) { Spacer(Modifier.weight(1f)) }
    }
    if (c.running)
        AppMark(
            64.dp,
            Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp),
            rocking = true,
        )
    else if (c.failed != null)
        Text(c.failed.said ?: stringResource(Res.string.away_title), color = Look.colors.soft)
    else if (c.found.isEmpty())
        Text(stringResource(Res.string.edit_no_covers), color = Look.colors.soft)
}

/** An image from another site, shown but not stored; [onSize] receives its real size. */
@Composable
fun Outside(url: String?, modifier: Modifier, onSize: (Int, Int) -> Unit = { _, _ -> }) {
    val context = LocalPlatformContext.current
    val ask =
        remember(url) {
            url?.let {
                ImageRequest.Builder(context)
                    .data(it)
                    .size(Size.ORIGINAL)
                    .diskCachePolicy(CachePolicy.DISABLED)
                    .crossfade(!S.eink())
                    .build()
            }
        }
    Box(modifier.clip(Shapes.tag).border(1.dp, Look.colors.frame, Shapes.tag)) {
        if (ask != null)
            AsyncImage(
                ask,
                null,
                Covers.loader,
                Modifier.matchParentSize(),
                onSuccess = { onSize(it.result.image.width, it.result.image.height) },
                contentScale = ContentScale.Crop,
            )
    }
}
