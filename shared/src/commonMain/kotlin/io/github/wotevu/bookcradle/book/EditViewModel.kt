package io.github.wotevu.bookcradle.book

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.json.JSONObject
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.Message
import io.github.wotevu.bookcradle.shell.ShellViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jetbrains.compose.resources.StringResource

/**
 * [Here][Part.Here] once the server has returned the details; [may] is false if the user may not
 * edit them.
 */
@Immutable
data class EditState(
    val book: Book?,
    val loaded: Part<Unit>,
    val may: Boolean,
    val saving: Boolean,
    val was: Map<Detail, Held>,
    val now: Map<Detail, Held>,
    val locks: Set<String>,
    val wrong: Detail? = null,
    val covers: Finding<CoverImage>? = null,
) {
    val changes
        get() = Detail.entries.filter { was[it] != now[it] }

    val allLocked
        get() =
            Detail.entries
                .filter { it !in Detail.scores && it !in Detail.sites }
                .all { it.key in locks }
}

/** Results that arrive one at a time. */
@Immutable
data class Finding<T>(
    val found: List<T> = emptyList(),
    val running: Boolean = true,
    val failed: Part.Failed? = null,
)

/**
 * Editing a book's metadata. Typed changes stay local until saved; a new cover and field locks are
 * applied on the server at once.
 */
class EditViewModel(val id: Long, private val shell: ShellViewModel) : ViewModel() {
    private val api: Api?
        get() = if (id > 0) shell.api else null

    private val page =
        MutableStateFlow(
            EditState(
                Books.find(id),
                if (api == null) Part.NoServer else Part.Waiting,
                true,
                false,
                emptyMap(),
                emptyMap(),
                emptySet(),
            )
        )
    val state: StateFlow<EditState> = page.asStateFlow()
    private var run = 0

    init {
        load()
    }

    override fun onCleared() {
        run++
    }

    fun load() {
        val a = api ?: return
        page.value = page.value.copy(loaded = Part.Waiting)
        Work.run(
            { a.permissions().mayEditDetails to a.book(id) },
            { e ->
                page.value = page.value.copy(loaded = Part.Failed(said(e)))
                if (e is SignedOut) out(e)
            },
        ) { (may, b) ->
            page.value = page.value.copy(may = may, loaded = Part.Here(Unit))
            take(b)
        }
    }

    private fun out(e: SignedOut) {
        shell.problem(e)
        page.value = page.value.copy(loaded = Part.NoServer, saving = false)
    }

    private fun problem(e: Exception) {
        page.value = page.value.copy(saving = false)
        if (e is SignedOut) out(e) else shell.problem(e)
    }

    /** Applies the server's current data. Unsaved input is kept. */
    private fun take(b: Book) {
        val s = page.value
        val m = b.details
        val new = Detail.entries.associateWith { held(m, it) }
        page.value =
            s.copy(
                book = b,
                was = new,
                now =
                    new.mapValues { (d, h) ->
                        if (d in s.now && s.now[d] != s.was[d]) s.now.getValue(d) else h
                    },
                locks = (Detail.entries.map { it.key } + COVER).filter { locked(m, it) }.toSet(),
            )
    }

    fun type(d: Detail, h: Held) {
        val s = page.value
        page.value = s.copy(now = s.now + (d to h), wrong = if (s.wrong == d) null else s.wrong)
    }

    /** [done] is called once everything has been saved on the server. */
    fun save(done: () -> Unit) {
        val a = api ?: return
        val s = page.value
        if (s.saving) return
        val change = LinkedHashMap<Detail, Any>()
        for (d in s.changes) change[d] =
            asSent(d, s.now.getValue(d))
                ?: run {
                    page.value = s.copy(wrong = d)
                    shell.tell(Message(Res.string.edit_wrong))
                    return
                }
        if (change[Detail.TITLE] == JSONObject.NULL) {
            page.value = s.copy(wrong = Detail.TITLE)
            shell.tell(Message(Res.string.edit_needs_title))
            return
        }
        if (change.isEmpty()) return done()
        page.value = s.copy(saving = true)
        Work.run({ a.saveDetails(id, change.mapKeys { it.key.key }) }, ::problem) { b ->
            Library.replace(b.withOwnPlace())
            val left = refused(change, b)
            page.value = page.value.copy(saving = false, now = page.value.was)
            take(b)
            if (left.isEmpty()) {
                shell.tell(Message(Res.string.edit_saved))
                done()
            } else shell.tell(Message(Res.string.edit_not_taken, with = arrayOf(left.size)))
        }
    }

    /**
     * A change the server applies immediately. Afterwards the screen shows the server's data and
     * keeps unsaved input.
     */
    private fun atOnce(said: StringResource, work: suspend (Api) -> Unit) {
        val a = api ?: return
        if (page.value.saving) return
        page.value = page.value.copy(saving = true)
        val old = page.value.book
        Work.run(
            {
                work(a)
                a.book(id)
            },
            ::problem,
        ) { b ->
            old?.let(Covers::forget)
            Covers.forget(b)
            Library.replace(b.withOwnPlace())
            page.value = page.value.copy(saving = false)
            take(b)
            shell.tell(Message(said))
        }
    }

    fun lock(key: String) {
        val on = key !in page.value.locks
        atOnce(if (on) Res.string.edit_locked else Res.string.edit_unlocked) {
            it.lockField(id, key, on)
        }
    }

    fun lockAll() {
        val on = !page.value.allLocked
        atOnce(if (on) Res.string.edit_all_locked else Res.string.edit_all_unlocked) {
            it.lockAll(listOf(id), on)
        }
    }

    fun coverFromBook() = atOnce(Res.string.edit_new_cover) { it.coverAgain(id) }

    fun coverMade() = atOnce(Res.string.edit_new_cover) { it.coverFromText(id) }

    fun coverFrom(data: ByteArray, type: String) =
        atOnce(Res.string.edit_new_cover) { it.coverFromFile(id, data, type) }

    fun coverFrom(url: String) {
        closeCovers()
        atOnce(Res.string.edit_new_cover) { it.coverFromUrl(id, url) }
    }

    // ---- Cover search

    fun searchCovers() {
        val a = api ?: return
        val mine = ++run
        val s = page.value
        fun of(d: Detail) = s.now[d]?.all?.firstOrNull() ?: ""
        page.value = s.copy(covers = Finding())
        fun told(f: (Finding<CoverImage>) -> Finding<CoverImage>) {
            if (mine == run) page.value = page.value.copy(covers = page.value.covers?.let(f))
        }
        Work.run(
            {
                a.searchCovers(id, of(Detail.TITLE), of(Detail.AUTHORS), of(Detail.ISBN13)) { c ->
                    Work.toScreen {
                        told { it.copy(found = (it.found + c).distinctBy { x -> x.url }) }
                    }
                    mine == run
                }
            },
            { e -> told { it.copy(running = false, failed = Part.Failed(said(e))) } },
        ) {
            told { it.copy(running = false) }
        }
    }

    fun closeCovers() {
        run++
        page.value = page.value.copy(covers = null)
    }

    companion object {
        const val COVER = "cover"
    }
}
