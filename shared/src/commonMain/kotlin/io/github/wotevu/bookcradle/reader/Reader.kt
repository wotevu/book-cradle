package io.github.wotevu.bookcradle.reader

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.intl.Locale
import androidx.lifecycle.ViewModel
import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.page.PageState
import io.github.wotevu.bookcradle.page.PageState.Gesture
import io.github.wotevu.bookcradle.reader.menu.*
import io.github.wotevu.bookcradle.reader.menu.switches
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.BackHandler
import io.github.wotevu.bookcradle.stage.Stage
import io.github.wotevu.bookcradle.stage.number
import io.github.wotevu.bookcradle.time.clock
import io.github.wotevu.bookcradle.time.millis
import io.github.wotevu.bookcradle.time.now
import io.github.wotevu.bookcradle.time.today
import io.github.wotevu.bookcradle.time.two
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

/** What stays of the reading screen when it is left for the settings and entered again. */
class Trail : ViewModel() {
    /** The book was opened, so a place given for that is not used again. */
    internal var begun = false

    /** Places that were jumped away from, newest first; "Back" offers them. */
    internal class Was(
        val time: String,
        val label: String,
        val spine: Int,
        val letter: Int,
        val words: String,
    )

    internal var places by mutableStateOf(emptyList<Was>())
    /** The last search in this book. */
    internal var results: Finder? = null

    /** See [Reader.locked]. */
    internal var locked by mutableStateOf(false)

    /** Another book is read instead. */
    fun fresh() {
        begun = false
        places = emptyList()
        results = null
        locked = false
    }

    /** The book was left for good. */
    override fun onCleared() {
        Preview.on = false
        if (!Aloud.on()) Session.open = null
    }
}

/**
 * The reading screen of one [book]: what taps, keys, the menu and the panels do to the [page].
 * [ReaderScreen] draws it.
 */
@Stable
class Reader(
    val stage: Stage,
    val device: Device,
    private val scope: CoroutineScope,
    val page: PageState,
    private val book: Long,
    private val trail: Trail,
) : PageState.Host {
    private val speech = device.speech
    private val auto = AutoScroll(page, scope) { stage.toast(say(Res.string.autoscroll_ended)) }
    /** Null for a book that is only on this device, or when signed out. */
    private val api = if (Keep.signedIn && book > 0) Api(Keep.server) else null

    private val session
        get() = page.session

    private val dark
        get() = Themes.dark(S.fontColor())

    // ---- What the screen shows over the page

    var busy by mutableStateOf(false)
        private set

    /** The state of the open menu; null while it is closed. */
    var menu by mutableStateOf<MutableStateFlow<MenuState>?>(null)
        private set

    /** The text and place the box with the actions is for. */
    var chosen by mutableStateOf<Chosen?>(null)
        private set

    val hint = MutableStateFlow("")
    var sizing by mutableStateOf(false)
    /** The panel for the look of the page is open, and the page is seen above it. */
    var looking by mutableStateOf(false)
        private set

    /** A search result is shown, with a way back to the list. */
    var fromResults by mutableStateOf(false)
        private set

    val voice = MutableStateFlow(Reciter.State.LOADING)

    /** The panel of read aloud: open, or tucked away behind its button. */
    enum class VoicePanel {
        NONE,
        BUTTON,
        OPEN,
    }

    var voicePanel by mutableStateOf(VoicePanel.NONE)
        private set

    /**
     * Touches on the page do nothing while it is read aloud; only the lock itself still answers.
     * Ends with read aloud.
     */
    val locked
        get() = trail.locked && voicePanel != VoicePanel.NONE

    fun lock(on: Boolean) {
        trail.locked = on
        hint.value = say(if (on) Res.string.touch_is_locked else Res.string.touch_is_unlocked)
    }

    /** Somebody touched the locked page. */
    fun refuse() {
        hint.value = say(Res.string.touch_is_locked)
    }

    init {
        page.host = this
    }

    // ---- Opening

    private var opened = 0L
    private var openedAt = 0f
    private var gone = false

    /** [cfi]: the place to open the book at. */
    fun open(cfi: String = "", aloud: Boolean = false) {
        if (trail.begun && (cfi.isNotEmpty() || aloud)) return open()
        val now = Session.open
        if (now != null && now.book.id == book) {
            ready(now, now.place?.let { p -> p.spine to { p.letter } }, cfi, aloud)
            return
        }
        if (api == null && !Opening.here(book)) {
            if (book > 0) stage.toast(say(Res.string.needs_sign_in))
            leave()
            return
        }
        busy = true
        Work.run({ Opening.open(book, api, device.trial) }, { cannotOpen(it, cfi, aloud) }) { s ->
            busy = false
            if (gone) return@run
            speech?.stop()
            Session.open = s
            s.marks.load {}
            ready(s, null, cfi, aloud)
            if (!device.trial) Fetcher.opened(s.book)
        }
    }

    private fun ready(
        s: Session,
        at: Pair<Int, (Chapter) -> Int>?,
        cfi: String,
        aloud: Boolean,
    ) {
        if (!device.trial) {
            S.lastBook.set(s.book.id)
            S.readerOpen.set(true)
        }
        opened = Session.clock()
        openedAt = s.book.percent
        trail.begun = true
        val fresh = at == null && s.book.percent == 0f && Places.of(s.book.id) == null
        page.open(s)
        val (i, f) = at ?: s.start()
        // The voice starts at the first letter of the page, so the page has to be there.
        val there = { if (aloud && speech?.on != true) speak() }
        val further = s.contents.chapter(cfi) != null
        page.show(i, there = if (further) ({}) else there) { l -> l.top(f(l.chapter)) }
        // The tip comes alone: the list of chapters would lie over the menu that it opens.
        if (tips && S.tipReader() && !aloud) stage.readerTip(::showMenu)
        else if (fresh && S.chaptersAtNew() && s.contents.toc.size > 1) contents(0)
        if (speech?.on == true) listen()
        if (further) goCfi(cfi, false, there)
    }

    private var closed: Over? = null

    private fun cannotOpen(e: Exception, cfi: String = "", aloud: Boolean = false) {
        busy = false
        if (gone || closed != null) return
        if (e is SignedOut) {
            stage.toast(e.message!!)
            leave()
            return
        }
        closed =
            stage.whole({ closed = null }) { o ->
                // Without a page there is nothing to go back to.
                BackHandler { o.then(::leave) }
                NotOpened(said(e), { o.then(::leave) }) { o.then { open(cfi, aloud) } }
            }
    }

    private fun said(e: Exception) =
        when (e) {
            is ServerError -> e.message ?: ""
            is Unreached -> say(Res.string.server_away_home)
            else -> e.message ?: e::class.simpleName ?: ""
        }

    private fun problem(e: Exception) = stage.toast(said(e))

    override fun failed(e: Exception) {
        if (page.page == null) cannotOpen(e) else problem(e)
    }

    /** The screen can be seen again. */
    fun shown() {
        shownSince = millis()
        if (speech?.on == true) listen()
        else {
            // Read aloud ended while nobody listened to it here.
            if (voicePanel != VoicePanel.NONE) silent()
            // Time away is not reading time: the next report starts now.
            opened = Session.clock()
            session?.book?.let { openedAt = it.percent }
            // Another screen closed this book meanwhile, so its file is not open any more.
            if (page.page != null && Session.open !== session) return open()
        }
        // Read aloud may have gone on while the page was not seen.
        val p = session?.place
        if (p != null && page.page != null && (p.spine != page.index || speech?.on == true))
            page.goLetter(p.spine, p.letter)
    }

    /** The screen is covered by another app or another screen. */
    fun hidden() {
        auto.stop()
        session?.let {
            it.send()
            it.reported(opened, openedAt)
            opened = Session.clock()
            openedAt = it.book.percent
            Library.find(it.book.id)?.let { b ->
                b.percent = it.book.percent
                b.lastRead = it.book.lastRead
                Library.tell()
            }
        }
        speech?.let { it.listeners -= listener }
    }

    /** The screen is not there any more. */
    fun over() {
        gone = true
    }

    fun leave() {
        S.readerOpen.set(false)
        device.leave()
    }

    // ---- The clock

    private var shownSince = millis()
    private var lastTouch = millis()
    private var reminded = ""

    /** Called every minute while the page is seen. [night]: whether the system is dark now. */
    fun tick(night: Boolean) {
        Themes.tick(system = night)?.let { S.brightness.set(it) }
        val quiet = millis() - lastTouch
        if (S.brightness() >= 0 && S.autoBrightResume() && quiet > S.autoBrightMinutes() * 60_000L)
            S.brightness.set(-1)
        if (S.remindLong() && millis() - shownSince > S.remindLongMinutes() * 60_000L) {
            shownSince = millis()
            stage.tell(null, S.remindLongText())
        }
        val now = now().time
        val day = "${today()}"
        if (
            S.remindAt() && "${now.hour}:${two(now.minute)}" == S.remindAtTime() && reminded != day
        ) {
            reminded = day
            stage.tell(null, S.remindAtText())
        }
        page.minute()
    }

    /** Settings changed that change the text itself. */
    fun rebuild() {
        Rules.forget()
        page.rebuild()
        speech?.reciter?.rebuild()
    }

    override fun touched() {
        lastTouch = millis()
        device.touched()
        if (chosen != null && page.selection == null) chosen = null
    }

    override fun battery() = device.battery

    // ---- Actions

    override fun act(a: Act) {
        when (a) {
            Act.PAGE_UP -> page.up()
            Act.PAGE_DOWN -> page.down()
            Act.LINE_UP -> page.line(-1)
            Act.LINE_DOWN -> page.line(1)
            Act.PRIOR_CHAPTER -> page.chapterBy(-1)
            Act.NEXT_CHAPTER -> page.chapterBy(1)
            Act.PRIOR_FILE -> neighbor(-1)
            Act.NEXT_FILE -> neighbor(1)
            Act.SEARCH -> search(null)
            Act.BOOKMARKS -> contents(1)
            Act.CHAPTERS,
            Act.SHOW_CHAPTERS -> contents(0)
            Act.BOOK_INFO -> away { device.bookPage(book) }
            Act.THEME -> look(LookPart.THEMES)
            Act.MENU -> if (menu == null) showMenu() else menu = null
            Act.FONT_SIZE ->
                away {
                    fromResults = false
                    sizing = true
                }
            Act.BRIGHTNESS -> away { stage.brightnessPanel() }
            Act.SHELF -> leave()
            Act.CLOSE -> {
                S.readerOpen.set(false)
                speech?.stop()
                stage.exit()
            }
            Act.AUTO_SCROLL -> scroll()
            Act.SPEAK -> speak()
            Act.VISUAL -> look(LookPart.TEXT)
            Act.CONTROL -> away { device.settings(Page.TAPS) }
            Act.MISC -> away { device.settings() }
            Act.ORIENTATION -> away { stage.askRotation() }
            Act.DAY_NIGHT -> Themes.swap()
            Act.TILT -> {
                S.tilt.set(!S.tilt())
                // In the menu its switch says it.
                if (menu == null)
                    stage.toast(say(if (S.tilt()) Res.string.tilt_on else Res.string.tilt_off))
            }
            Act.DUAL -> S.dualPage.set(!S.dualPage())
            Act.RULER -> S.ruler.set(!S.ruler())
            Act.SYNC_TO -> {
                session?.send()
                stage.toast(
                    say(
                        if (book < 0) Res.string.only_here
                        else if (api == null) Res.string.needs_server else Res.string.place_sent
                    )
                )
            }
            Act.SYNC_FROM -> pull()
            Act.SELECT -> stage.toast(say(Res.string.hold_a_word))
            Act.NONE -> {}
        }
    }

    private fun away(what: () -> Unit) {
        menu = null
        what()
    }

    private fun look(part: LookPart) = away {
        looking = true
        stage.lookPanel(part) { looking = false }
    }

    override fun turning(speed: Float) {
        if (speech?.on != true) device.turning(speed)
    }

    override fun turned() {
        if (speech?.on != true) device.turned()
    }

    override fun paged() {
        session?.turn()
    }

    override fun corner() = addBookmark()

    /** The place that another device left on the server. */
    private fun pull() {
        val a =
            api
                ?: return stage.toast(
                    say(if (book < 0) Res.string.only_here else Res.string.needs_server)
                )
        val s = session ?: return
        Work.run({ a.book(s.book.id) }, ::problem) { b ->
            if (s.contents.chapter(b.cfi) == null) stage.toast(say(Res.string.no_place_yet))
            else goCfi(b.cfi, false)
        }
    }

    /** The next or previous book of the series, otherwise of those read last. */
    private fun neighbor(n: Int) {
        val b = session?.book ?: return
        val list =
            if (b.id > 0 && b.series.isNotEmpty())
                Library.books.filter { it.series == b.series }.sortedBy { it.seriesNumber ?: 0.0 }
            else Books.recent()
        val i = list.indexOfFirst { it.id == b.id }
        val to = list.getOrNull(i + n)
        if (i < 0 || to == null)
            stage.toast(say(if (n > 0) Res.string.no_book_after else Res.string.no_book_before))
        else
            stage.ask(
                say(if (n > 0) Res.string.book_after else Res.string.book_before),
                say(Res.string.open_other, to.title),
                say(Res.string.reader_open),
            ) {
                device.read(to.id)
            }
    }

    /**
     * Back: the list of earlier places if there are any, otherwise it leaves the book. An open menu
     * makes no difference to that: Back never only closes it.
     */
    fun back() {
        val key = Act.of(S.keyBack())
        when {
            locked -> refuse()
            chosen != null || page.selection != null -> endSelection()
            auto.on -> auto.stop()
            key != Act.NONE -> act(key)
            trail.places.isNotEmpty() -> places(::leave)
            else -> leave()
        }
    }

    /** What a key does, by the settings. True if it did something. */
    fun key(e: KeyEvent): Boolean {
        if (device.covered || menu != null) return false
        if (speech?.on == true && (e.key == Key.VolumeUp || e.key == Key.VolumeDown)) return false
        val a = actOf(e)
        if (a == Act.NONE) return false
        if (e.type == KeyEventType.KeyDown) {
            touched()
            act(a)
        }
        return true
    }

    private fun actOf(e: KeyEvent): Act {
        val n = number(e)
        S.strings(S.keyMap)
            .map { it.split('=') }
            .firstOrNull { it[0].toInt() == n }
            ?.let {
                return Act.of(it[1])
            }
        val set =
            when (e.key) {
                Key.VolumeUp -> S.keyVolumeUp
                Key.VolumeDown -> S.keyVolumeDown
                Key.Menu -> S.keyMenu
                Key.Search -> S.keySearch
                Key.Camera -> S.keyCamera
                Key.DirectionUp -> S.padUp
                Key.DirectionDown -> S.padDown
                Key.DirectionLeft -> S.padLeft
                Key.DirectionRight -> S.padRight
                Key.DirectionCenter,
                Key.Enter -> S.padCenter
                Key.HeadsetHook,
                Key.MediaPlayPause,
                Key.MediaPlay -> S.headsetPlay
                Key.MediaNext -> S.mediaNext
                Key.MediaPrevious -> S.mediaPrevious
                Key.MediaPause -> S.mediaPause
                Key.PageUp -> return Act.PAGE_UP
                Key.PageDown,
                Key.Spacebar -> return Act.PAGE_DOWN
                else -> return Act.NONE
            }
        return Act.of(set())
    }

    /** The finger is far enough to the side to end read aloud or scrolling when it lifts. */
    var leaving by mutableStateOf(false)
        private set

    override fun leaving(on: Boolean) {
        leaving = on
    }

    /** Read aloud goes on or is paused. */
    val aloudOn
        get() = speech?.on == true

    override fun special(gesture: Gesture): Boolean {
        if (menu != null && gesture == Gesture.TAP) {
            menu = null
            return true
        }
        if (speech?.on == true) {
            val r = speech.reciter ?: return true
            when (gesture) {
                Gesture.TAP -> {
                    r.toggle()
                    if (r.state == Reciter.State.PAUSED) {
                        stage.toast(say(Res.string.aloud_paused))
                        showVoice()
                    } else hideVoice()
                }
                Gesture.UP,
                Gesture.DOWN -> {}
                Gesture.LEFT,
                Gesture.RIGHT -> {
                    pointing = false
                    speech.stop()
                }
            }
            return true
        }
        if (!auto.on) return false
        when (gesture) {
            Gesture.TAP ->
                stage.toast(
                    say(if (auto.toggle()) Res.string.aloud_paused else Res.string.aloud_goes_on)
                )
            Gesture.UP -> scrollFaster(5)
            Gesture.DOWN -> scrollFaster(-5)
            else -> auto.stop()
        }
        return true
    }

    private fun scrollFaster(by: Int) {
        S.scrollSpeed.set((S.scrollSpeed() + by).coerceIn(1..100))
        hint.value = say(Res.string.speed_now, S.scrollSpeed())
    }

    /**
     * The speed of the voice while two fingers are choosing it. It is set when they lift: every
     * change begins the sentence again.
     */
    private var voiceSpeed: Int? = null

    override fun faster(steps: Int) {
        if (speech?.on == true) {
            val n = ((voiceSpeed ?: S.speed()) + steps).coerceIn(1..60)
            voiceSpeed = n
            hint.value = say(Res.string.speed_now, n)
        } else if (auto.on) scrollFaster(steps * 2)
    }

    override fun fasterDone() {
        voiceSpeed?.let { S.speed.set(it) }
        voiceSpeed = null
    }

    private fun scroll() = away {
        if (auto.on) auto.stop()
        else if (S.scrollAsk()) stage.scrollPanel(true) { auto.start() } else auto.start()
    }

    // ---- The menu

    private fun menuState(s: Session): MenuState {
        val b = s.book
        val p = page.page
        val c = page.chapter
        val left =
            s.lettersAfter(page.index) +
                (if (c == null) 0 else (c.text.length - page.first).coerceAtLeast(0))
        return MenuState(
            b.title,
            b.authors.joinToString(),
            (p?.pageAt(page.y) ?: 0) + 1,
            p?.pages?.size ?: 1,
            page.percent(),
            (left / Stats.perMinute()).toInt(),
            dark,
            trail.places.isNotEmpty(),
            S.nameMenu(),
            S.publisherButton(),
            Preview.on,
            if (S.showRecent()) Books.recent().filter { it.id != b.id }.take(12) else emptyList(),
            barActs(),
        )
    }

    private fun showMenu() {
        val s = session ?: return
        endSelection()
        sizing = false
        fromResults = false
        menu = MutableStateFlow(menuState(s))
    }

    val actions =
        object : MenuActions {
            override fun close() = away {}

            override fun leave() = this@Reader.leave()

            override fun bookPage() = act(Act.BOOK_INFO)

            override fun bookmark() = away { addBookmark() }

            override fun names() = away { stage.namesPanel(false, Rules.Kind.PAGE, null) }

            override fun settings() = act(Act.MISC)

            override fun readingMode() = away { stage.readingModeSettings() }

            override fun share() = away {
                session?.book?.let { b ->
                    stage.share(
                        if (b.authors.isEmpty()) b.title
                        else say(Res.string.share_book, b.title, b.authors.joinToString())
                    )
                }
            }

            override fun publisher() = away {
                Preview.on = !Preview.on
                rebuild()
            }

            override fun buttons() {
                stage.menuButtons()
            }

            override fun act(a: Act) {
                if (a in switches) this@Reader.act(a) else away { this@Reader.act(a) }
            }

            override fun ruler() = away { stage.rulerSettings() }

            override fun chapter(by: Int) {
                val s = session ?: return
                if (page.index + by in 0 until s.count) {
                    keepPlace()
                    page.chapterBy(by, 0)
                }
            }

            override fun places() = this@Reader.places()

            override fun go(percent: Float) {
                val (i, part) = session?.at(percent) ?: return
                keepPlace()
                page.show(i) { l -> l.pages[l.pageAt((l.height * part).toInt())] }
            }

            override fun chapterAt(percent: Float) =
                session?.let { it.chapterName(it.at(percent).first) } ?: ""

            override fun open(b: Book) = away { device.read(b.id) }
        }

    override fun moved() = refreshMenu()

    /** The place in the book or a setting changed. */
    fun refreshMenu() {
        val s = session ?: return
        menu?.let { it.value = menuState(s) }
    }

    override fun chapterShown() {
        chosen = null
    }

    private var rest = 0f

    override fun brightness(change: Float) {
        val now = if (S.brightness() < 0) device.brightness else S.brightness()
        rest += change * 130
        val n = rest.toInt()
        if (n == 0) return
        rest -= n
        S.brightness.set((now + n).coerceIn(1, 100))
        hint.value = say(Res.string.brightness_now, S.brightness())
    }

    override fun fontSize(change: Float) {
        S.fontSize.set((S.fontSize() + change).coerceIn(6f, 60f))
        hint.value = say(Res.string.size_now, S.fontSize())
    }

    // ---- Going to other places

    /** Remembers this place before it is left. Without a [label] the percent is used. */
    private fun keepPlace(label: String? = null) {
        val c = page.chapter ?: return
        val at = page.first.coerceIn(0, c.text.length)
        val was =
            Trail.Was(
                now().clock(),
                label ?: (page.percent().fixed(1) + "%"),
                c.index,
                at,
                words(c, at, 140),
            )
        val others = trail.places.filter { it.spine != c.index || it.letter != at }
        trail.places = (listOf(was) + others).take(8)
        menu?.let { it.value = it.value.copy(places = true) }
    }

    private fun words(c: Chapter, at: Int, most: Int) =
        c.text
            .substring(at, minOf(c.text.length, at + most))
            .replace('\n', ' ')
            .replace("\uFFFC", "")
            .trim()

    /** The places from before. The Back button offers a way out of the book as well: [leave]. */
    private fun places(leave: (() -> Unit)? = null) {
        stage.placesPanel(
            trail.places.map { w ->
                Before(w.time, w.label, w.words) {
                    menu = null
                    keepPlace()
                    page.goLetter(w.spine, w.letter)
                }
            },
            leave,
        )
    }

    /** The entry of the table of contents this page belongs to. */
    private fun tocNow(): Int {
        val s = session ?: return 0
        val i = page.index
        val c = page.chapter ?: return s.tocAt(i).coerceAtLeast(0)
        // Several entries can lead into one file: the last one that begins above.
        return s.contents.toc
            .withIndex()
            .lastOrNull { (_, t) ->
                t.spine == i && (c.shownIds[t.href.substringAfter('#', "")] ?: 0) <= page.first + 1
            }
            ?.index ?: s.tocAt(i).coerceAtLeast(0)
    }

    fun goHref(href: String, keep: Boolean = true) {
        val s = session ?: return
        val i = s.spineOf(href)
        if (i < 0) {
            stage.toast(say(Res.string.not_in_book))
            return
        }
        val id = href.substringAfter('#', "")
        if (keep) keepPlace()
        page.show(i) { l -> l.chapter.shownIds[id]?.let { l.top(it) } ?: 0 }
    }

    fun goCfi(cfi: String, keep: Boolean = true, there: () -> Unit = {}) {
        val i = session?.contents?.chapter(cfi) ?: return
        if (keep && page.page != null) keepPlace()
        page.show(i, there = there) { l ->
            Cfi.find(cfi, l.chapter.paragraphs)?.let {
                l.top(l.chapter.toPage(it.first, it.second))
            } ?: 0
        }
    }

    override fun link(href: String) {
        if (href.contains("://") || href.startsWith("mailto:")) {
            stage.ask(say(Res.string.open_link), href, say(Res.string.reader_open)) { web(href) }
            return
        }
        val s = session ?: return
        val i = s.spineOf(href)
        if (i < 0) return
        val id = href.substringAfter('#', "")
        // A link to something short is a footnote: it is shown here.
        Work.run({ s.load(i) }, ::problem) { c ->
            val at = c.shownIds[id]
            val p = at?.let { c.paragraphs[c.paragraphAt(it)] }
            val note = p?.text?.toString()?.trim().orEmpty()
            val far = at != null && (i != page.index || at > c.text.length / 2)
            if (far && note.length in 2..1200 && p!!.heading == 0)
                stage.ask(
                    say(Res.string.footnote),
                    note,
                    say(Res.string.go_there),
                    say(Res.string.reader_close),
                ) {
                    goHref(href)
                }
            else goHref(href)
        }
    }

    private fun web(address: String) {
        if (!device.web(address)) stage.toast(say(Res.string.no_app))
    }

    override fun picture(href: String) {
        session?.let { stage.pictureView(it, href) }
    }

    /** Chapters (0), bookmarks and notes (1), pictures (2). */
    private fun contents(tab: Int) {
        val s = session ?: return
        menu = null
        stage.sidePanel(s, side, tab)
    }

    private val side =
        object : SidePage {
            override fun tocNow() = this@Reader.tocNow()

            override fun goHref(href: String) = this@Reader.goHref(href)

            override fun goCfi(cfi: String) = this@Reader.goCfi(cfi)

            override fun addBookmark() = this@Reader.addBookmark()

            override fun note(mark: Mark, done: () -> Unit) = this@Reader.note(mark, done)

            override fun picture(href: String) = this@Reader.picture(href)

            override fun problem(e: Exception) = this@Reader.problem(e)
        }

    // ---- Search

    /** The last search in this book. */
    val results
        get() = trail.results

    private var again = false

    /** Without a [word]: an empty field, or the results from before. */
    fun search(word: String?) {
        val s = session ?: return
        menu = null
        val old = trail.results?.takeIf { word == null && again && it.s === s }
        again = false
        val f = old ?: Finder(reading, s).also { trail.results = it }
        stage.searchPanel(f, typing = word == null && old == null) {}
        if (word != null) f.search(word)
    }

    private val reading =
        object : Finder.Reading {
            override val index
                get() = page.index

            override val first
                get() = page.first

            override fun found(f: Finder, h: Finder.Hit) {
                while (device.covered && stage.pop()) {}
                keepPlace()
                page.show(h.chapter, there = { page.found = h.range }) { l ->
                    l.pages[l.pageAt(l.top(h.range.first))]
                }
                sizing = false
                fromResults = true
            }
        }

    /** Closes the bar that leads back to the results; with [list] they are shown again. */
    fun leaveResults(list: Boolean) {
        fromResults = false
        page.found = null
        if (list) {
            again = true
            search(null)
        }
    }

    // ---- Selected text, highlights and notes

    override fun selected(box: Rect?) {
        when {
            box == null -> {
                chosen = null
                asked++
            }
            S.dictionary() != 0 && S.dictionaryAtOnce() -> {
                lookUp(selectedText())
                endSelection()
            }
            else -> explain(selectedText().trim(), box, null)
        }
    }

    /** Counts what was selected, so that a meaning that comes too late is not shown. */
    private var asked = 0

    /** The box over selected text; with the meanings of [text] if it is a word that is known. */
    private fun explain(text: String, box: Rect, mark: Mark?) {
        val mine = ++asked
        val word = text.isNotEmpty() && text.none { it.isWhitespace() }
        if (!word || S.dictionary() != 0 || !S.meaning() || Dictionaries.state.value.kept.isEmpty())
            return choose(box, mark)
        // That takes a moment only; the box would jump if the meanings came after it.
        Work.run({ Dictionaries.find(text) }, ::problem) {
            if (mine == asked) choose(box, mark, it)
        }
    }

    override fun mark(m: Mark, box: Rect) = explain(m.text.trim(), box, m)

    private fun choose(
        box: Rect,
        mark: Mark?,
        meaning: List<Dictionaries.Found> = emptyList(),
    ) {
        chosen =
            Chosen(
                box,
                mark?.color ?: Mark.colors[S.markColor()],
                mark?.style ?: Mark.styles[S.markStyle()],
                if (mark != null) listOf("Copy", "Note", "Dict.", "Delete")
                else S.selectionButtons().split(',').filter { it in Panels.selectionNames },
                mark,
                mark == null &&
                    S.dictionary() == 0 &&
                    Dictionaries.state.value.kept.isEmpty() &&
                    selectedText().trim().let { t ->
                        t.isNotEmpty() && t.none { it.isWhitespace() }
                    },
                meaning,
            )
    }

    private fun endSelection() {
        asked++
        chosen = null
        if (page.selection != null) page.select(null)
    }

    private fun selectedText(): String {
        val r = page.selection ?: return ""
        return page.chapter!!.text.substring(r.first, r.last + 1).replace("\uFFFC", "")
    }

    fun style(style: String) {
        val n = chosen ?: return
        if (n.mark != null) {
            n.mark.style = style
            session!!.marks.change(n.mark, ::problem)
        } else S.markStyle.set(Mark.styles.indexOf(style))
        choose(n.box, n.mark, n.meaning)
    }

    fun color(color: Int) {
        val n = chosen ?: return
        S.markColor.set(Mark.colors.indexOf(color))
        if (n.mark != null) {
            n.mark.color = color
            session!!.marks.change(n.mark, ::problem)
            chosen = null
        } else highlight()
    }

    /** All that can be done with the selected words, in a list. */
    fun more() {
        val t = selectedText()
        stage.moreForWords(t) { words(it, null) }
    }

    /** One of the buttons for selected text or for a highlight. */
    fun words(name: String, mark: Mark? = chosen?.mark) {
        val t = mark?.text ?: selectedText()
        when (name) {
            "Copy" -> {
                stage.copy(t)
                endSelection()
            }
            "Highlight" -> highlight()
            "Note" -> {
                chosen = null
                note(mark)
            }
            "Dict." -> {
                lookUp(t)
                endSelection()
            }
            "Speak" -> speakFromSelection()
            "Share" -> {
                stage.share(t)
                endSelection()
            }
            "Search" -> {
                endSelection()
                search(t.trim())
            }
            "Translate" -> {
                val to = Locale.current.language
                web(
                    "https://translate.google.com/?sl=auto&tl=$to&op=translate&text=${Api.encode(t)}"
                )
                endSelection()
            }
            "Delete" -> {
                mark?.let(::deleteMark)
                chosen = null
            }
            PARAGRAPH -> selectParagraph()
            REPLACE -> {
                endSelection()
                stage.namesPanel(false, Rules.Kind.PAGE, Rule(t.trim(), ""))
            }
        }
    }

    private fun selectParagraph() {
        val r = page.selection ?: return
        val c = page.chapter!!
        val p = c.paragraphAt(r.first)
        val from = c.starts[p]
        val to = if (p + 1 < c.starts.size) c.starts[p + 1] - 2 else c.text.length - 1
        page.select(from..maxOf(from, to))
    }

    private fun lookUp(t: String) {
        val word = t.trim()
        fun online() {
            web(S.dictionaryUrl().replace("%s", Api.encode(word)))
        }
        when (S.dictionary()) {
            // The list to choose from.
            0 if Dictionaries.state.value.kept.isEmpty() -> device.settings(Page.WORDS)
            0 ->
                Work.run({ Dictionaries.find(word) }, ::problem) {
                    stage.meaningPanel(
                        word,
                        it,
                        WordWays(
                            { stage.copy(word) },
                            device.speech?.let { v -> { v.say(Dictionary.tidy(word)) } },
                            {
                                val what = Api.encode("define $word")
                                web("https://www.google.com/search?q=$what")
                            }
                                .takeIf { S.dictionaryGoogle() },
                        ),
                    )
                }
            1 -> if (!device.lookUp(word)) online()
            else -> online()
        }
    }

    private fun highlight(note: String = "", range: IntRange? = null) {
        val r = range ?: page.selection ?: return
        val c = page.chapter!!
        val s = session!!
        val a = c.toBook(r.first)
        val b = c.toBook(r.last + 1)
        s.marks.add(
            Cfi.range(
                s.contents.spine[c.index].number,
                c.paragraphs,
                a.first,
                a.second,
                b.first,
                b.second,
            ),
            c.text.substring(r.first, r.last + 1),
            Mark.colors[S.markColor()],
            Mark.styles[S.markStyle()],
            note,
            s.chapterName(c.index),
            ::problem,
        )
        endSelection()
    }

    private fun deleteMark(m: Mark) {
        val s = session!!
        if (m.note.isEmpty()) s.marks.drop(m, ::problem)
        else
            stage.ask(null, say(Res.string.mark_delete), say(Res.string.delete)) {
                s.marks.drop(m, ::problem)
            }
    }

    /** Edits the note of a highlight, or writes one for the selected text. */
    private fun note(m: Mark?, done: () -> Unit = {}) {
        val r = page.selection
        if (m == null && r == null) return
        val word = m?.text ?: selectedText()
        stage.notePanel(word, m?.note ?: "", m == null && word.length < 60, ::endSelection) { t, all
            ->
            if (m != null) {
                m.note = t
                session!!.marks.change(m, ::problem)
            } else {
                if (all) {
                    val text = page.chapter!!.text.toString()
                    var at = text.indexOf(word)
                    while (at >= 0) {
                        if (at != r!!.first) highlight("", at until at + word.length)
                        at = text.indexOf(word, at + word.length)
                    }
                }
                highlight(t, r)
            }
            done()
        }
    }

    fun addBookmark() {
        val s = session ?: return
        val c = page.chapter ?: return
        val at = page.first
        val name = "(${page.percent().fixed(1)}%) ${words(c, at, 90)}"
        val (p, l) = c.toBook(at)
        val cfi = s.cfi(c, p, l)
        fun add(n: String) {
            s.marks.addBookmark(cfi, n, ::problem)
            if (!s.marks.away) stage.toast(say(Res.string.bookmark_added))
        }
        if (S.bookmarkAsk()) stage.bookmarkPanel(name, ::add) else add(name)
    }

    // ---- Read aloud

    private fun listen() {
        val v = speech ?: return
        v.listeners += listener
        v.pages = { i -> if (page.index == i && page.page != null) page.pageLetters() else null }
        page.autoRunning = true
        if (voicePanel == VoicePanel.NONE) voicePanel = VoicePanel.BUTTON
    }

    private fun speak() = away {
        if (speech == null) {
            stage.toast(say(Res.string.no_app))
            return@away
        }
        when {
            speech.on -> showVoice()
            S.askBeforeSpeak() ->
                stage.ask(null, say(Res.string.aloud_from_here), say(Res.string.read_aloud)) {
                    startVoice(page.first)
                }
            else -> startVoice(page.first)
        }
    }

    /** Tips are for those who came through the introduction. */
    private val tips
        get() = S.welcomed() && !device.trial

    /** What has to be said and asked before comes first. */
    private fun startVoice(letter: Int) {
        val go: () -> Unit = {
            if (stage.mayBeStopped && !S.askedToRunOn()) {
                S.askedToRunOn.set(true)
                stage.askToRunOn { voiceFrom(letter) }
            } else voiceFrom(letter)
        }
        if (tips && S.tipAloud()) stage.aloudTip(go) else go()
    }

    private fun voiceFrom(letter: Int) {
        val s = session ?: return
        val v = speech ?: return
        auto.stop()
        keepPlace(say(Res.string.read_aloud))
        listen()
        showVoice(true)
        v.start(s, page.index, letter)
    }

    private fun speakFromSelection() {
        val r = page.selection ?: return
        endSelection()
        if (speech?.on == true) speech.stop()
        startVoice(r.first)
    }

    /** A finger is choosing the sentence to go on from. */
    private var pointing = false

    override fun pointed(letter: Int, done: Boolean): Boolean {
        val r = speech?.reciter ?: return false
        if (!speech.on || r.chapter?.index != page.index) return false
        pointing = !done
        r.pieceAt(letter)?.let {
            page.spoken = it
            if (done) r.speakFrom(letter)
        }
        return true
    }

    private val listener =
        object : Speech.Listener {
            override fun piece(c: Chapter, range: IntRange) {
                if (pointing) return
                if (page.chapter === c) {
                    page.spoken = range
                    page.reveal(range)
                } else
                    page.show(
                        c.index,
                        if (c.index > page.index) 1 else -1,
                        there = { if (page.chapter === c) page.spoken = range },
                    ) { l ->
                        val t = l.top(range.first)
                        if (t < l.pages.getOrElse(1) { Int.MAX_VALUE }) 0 else t
                    }
                val s = session ?: return
                val part = range.first / c.text.length.coerceAtLeast(1).toFloat()
                s.moved(c, range.first, s.percent(c.index, part))
            }

            override fun state() {
                val v = speech!!
                voice.value = v.state
                if (v.on) return
                v.listeners -= this
                if (voicePanel != VoicePanel.NONE) stage.toast(say(Res.string.aloud_ended))
                silent()
            }

            override fun problem(text: String) = stage.toast(text)
        }

    /** The page is for reading and turning again. */
    private fun silent() {
        page.autoRunning = false
        page.spoken = null
        voicePanel = VoicePanel.NONE
        trail.locked = false
    }

    private var tuck: Work.Later? = null

    /** Opens the panel; [short]: only for a moment, unless it is touched. */
    fun showVoice(short: Boolean = false) {
        tuck?.cancel()
        voice.value = speech?.state ?: return
        voicePanel = VoicePanel.OPEN
        if (short)
            tuck =
                Work.later(4000) {
                    val s = speech.state
                    if (s == Reciter.State.SPEAKING || s == Reciter.State.LOADING) hideVoice()
                }
    }

    private fun hideVoice() {
        tuck?.cancel()
        if (speech?.on == true) voicePanel = VoicePanel.BUTTON
    }

    val aloud =
        object : AloudActions {
            override fun stay() {
                tuck?.cancel()
            }

            override fun stop() {
                speech?.stop()
            }

            override fun page(by: Int) = speakPage(by)

            override fun sentence(by: Int) {
                speech?.reciter?.step(by)
            }

            override fun toggle() {
                speech?.reciter?.toggle()
            }

            override fun options() = stage.aloudOptions()

            override val loudest
                get() = speech?.loudest ?: 0

            override var volume: Int
                get() = speech?.volume ?: 0
                set(v) {
                    speech?.volume = v
                }
        }

    /**
     * Turns one page and reads from its top, also when paused. Past the last page of a chapter that
     * is the start of the next one; before the first it is the last page of the one before.
     */
    private fun speakPage(n: Int) {
        val r = speech?.reciter ?: return
        pointing = false
        val to = if (r.chapter?.index == page.index) page.pageStart(n) else null
        when {
            to != null -> r.speakAt(to)
            n > 0 -> r.speakBeside(1)
            else -> r.speakBeside(-1) { c -> page.lastPageStart(c.index) ?: -1 }
        }
    }
}
