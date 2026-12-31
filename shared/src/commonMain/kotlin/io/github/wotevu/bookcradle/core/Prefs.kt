package io.github.wotevu.bookcradle.core

import com.russhwolf.settings.Settings
import com.russhwolf.settings.contains
import io.github.wotevu.bookcradle.json.JSONArray
import io.github.wotevu.bookcradle.json.JSONObject

/** One setting: `S.indent()` reads it, `S.indent.set(true)` stores it and notifies listeners. */
class Pref<T : Any>(val key: String, val default: T) {
    init {
        all[key] = this
    }

    companion object {
        /** All settings by key, so values read from a file are stored with the correct type. */
        val all = HashMap<String, Pref<*>>()
    }

    @Suppress("UNCHECKED_CAST")
    operator fun invoke(): T =
        when (default) {
            is Boolean -> S.store.getBoolean(key, default)
            is Int -> S.store.getInt(key, default)
            is Float -> S.store.getFloat(key, default)
            is Long -> S.store.getLong(key, default)
            else -> S.store.getString(key, default as String)
        }
            as T

    fun set(value: T) {
        if (value == invoke()) return
        put(value)
        S.listeners.toList().forEach { it(this) }
    }

    /** Stores [value] without telling anyone. */
    internal fun put(value: Any) =
        when (value) {
            is Boolean -> S.store.putBoolean(key, value)
            is Int -> S.store.putInt(key, value)
            is Float -> S.store.putFloat(key, value)
            is Long -> S.store.putLong(key, value)
            else -> S.store.putString(key, value as String)
        }

    /** Whether it was ever set. */
    val stored
        get() = key in S.store

    fun reset() = set(default)
}

/** All app settings, in the order of the options pages. */
object S {
    /** Where the settings are kept: each system has its own place for that. */
    lateinit var store: Settings
        private set

    val listeners = LinkedHashSet<(Pref<*>) -> Unit>()

    fun open(kept: Settings) {
        store = kept
        joinOld()
    }

    /** Renamed settings: old key to the current setting. */
    private val joined
        get() = mapOf("coverText" to libraryNames)

    /**
     * Copies a value from an old key to the new one, unless the new one is already set, then
     * removes the old key.
     */
    private fun joinOld() {
        for ((k, p) in joined) if (k in store) {
            store.getBooleanOrNull(k)?.takeIf { !p.stored }?.let(p::put)
            store.remove(k)
        }
    }

    // Visual options
    val fontSize = Pref("fontSize", 18f)
    val fontColor = Pref("fontColor", 0xFFCCCCCC.toInt())
    val backColor = Pref("backColor", 0xFF000000.toInt())
    val texture = Pref("texture", "night-paper")
    val textureAlpha = Pref("textureAlpha", 100)
    val textureBlur = Pref("textureBlur", 0)
    val fontName = Pref("fontName", "Lora")
    val fontWeight = Pref("fontWeight", 400)
    val italicSkew = Pref("italicSkew", -0.25f)
    val bold = Pref("bold", false)
    val italic = Pref("italic", false)
    val underline = Pref("underline", false)
    val shadow = Pref("shadow", false)
    val smooth = Pref("smooth", true)
    val justify = Pref("justify", false)
    val hyphenate = Pref("hyphenate", false)
    val paragraphSpace = Pref("paragraphSpace", 0)
    val lineSpace = Pref("lineSpace", 1)
    val fontSpace = Pref("fontSpace", 0)
    val fontScale = Pref("fontScale", 0)
    val marginLeft = Pref("marginLeft", 22)
    val marginRight = Pref("marginRight", 22)
    val marginTop = Pref("marginTop", 12)
    val marginBottom = Pref("marginBottom", 6)
    /** Page turn animation, see [ReadingMode]. */
    val flip = Pref("flip", 1)
    val visual =
        listOf(
            fontSize,
            fontColor,
            backColor,
            texture,
            textureAlpha,
            textureBlur,
            fontName,
            fontWeight,
            italicSkew,
            bold,
            italic,
            underline,
            shadow,
            smooth,
            justify,
            hyphenate,
            paragraphSpace,
            lineSpace,
            fontSpace,
            fontScale,
            marginLeft,
            marginRight,
            marginTop,
            marginBottom,
            flip,
        )

    /** User layouts, see [Layouts]. */
    val layouts = Pref("layouts", "")

    // Themes
    val theme = Pref("theme", "Night Theme")
    val themes = Pref("themes", "")
    val themesGone = Pref("themesGone", "")
    val period = Pref("period", "")
    val themeColorsOnly = Pref("themeColorsOnly", true)
    val amoled = Pref("amoled", false)
    val autoTheme = Pref("autoTheme", false)
    val dayTimeOn = Pref("dayTimeOn", true)
    val dayTime = Pref("dayTime", "6:00")
    val dayBrightOn = Pref("dayBrightOn", false)
    val dayBright = Pref("dayBright", 10)
    val nightTimeOn = Pref("nightTimeOn", true)
    val nightTime = Pref("nightTime", "22:00")
    val nightBrightOn = Pref("nightBrightOn", false)
    val nightBright = Pref("nightBright", 1)
    val followSystem = Pref("followSystem", false)

    // Control options: actions are stored as [Act] names
    val orientation = Pref("orientation", 2)
    val shake = Pref("shake", Act.NONE.name)
    val shakeSense = Pref("shakeSense", 65)
    val tapTop = Pref("tapTop", Act.PAGE_UP.name)
    val tapBottom = Pref("tapBottom", Act.PAGE_DOWN.name)
    val tapZones = Pref("tapZones", 1)
    val tapBookmark = Pref("tapBookmark", true)
    val grid = Pref("grid", "")
    val longTap = Pref("longTap", Act.SELECT.name)
    val longTapTime = Pref("longTapTime", 0.40f)
    val keyVolumeUp = Pref("keyVolumeUp", Act.NONE.name)
    val keyVolumeDown = Pref("keyVolumeDown", Act.NONE.name)
    val keyBack = Pref("keyBack", Act.NONE.name)
    val keyMenu = Pref("keyMenu", Act.NONE.name)
    val keySearch = Pref("keySearch", Act.SEARCH.name)
    val keyCamera = Pref("keyCamera", Act.NONE.name)
    val padUp = Pref("padUp", Act.PAGE_UP.name)
    val padDown = Pref("padDown", Act.PAGE_DOWN.name)
    val padLeft = Pref("padLeft", Act.PRIOR_CHAPTER.name)
    val padRight = Pref("padRight", Act.NEXT_CHAPTER.name)
    val padCenter = Pref("padCenter", Act.MENU.name)
    val headsetPlay = Pref("headsetPlay", Act.NONE.name)
    val mediaNext = Pref("mediaNext", Act.NONE.name)
    val mediaPrevious = Pref("mediaPrevious", Act.NONE.name)
    val mediaPause = Pref("mediaPause", Act.NONE.name)
    val swipeLeft = Pref("swipeLeft", Act.NONE.name)
    val swipeRight = Pref("swipeRight", Act.NONE.name)
    val swipeDown = Pref("swipeDown", Act.NONE.name)
    val swipeUp = Pref("swipeUp", Act.NONE.name)
    val barLeft = Pref("barLeft", Act.BOOK_INFO.name)
    val barMiddle = Pref("barMiddle", Act.NONE.name)
    val barRight = Pref("barRight", Act.BOOKMARKS.name)
    val barLongLeft = Pref("barLongLeft", Act.BRIGHTNESS.name)
    val barLongMiddle = Pref("barLongMiddle", Act.NONE.name)
    val barLongRight = Pref("barLongRight", Act.NONE.name)
    val keyMap = Pref("keyMap", "")
    val control =
        listOf(
            orientation,
            shake,
            shakeSense,
            tapTop,
            tapBottom,
            tapZones,
            tapBookmark,
            grid,
            longTap,
            longTapTime,
            keyVolumeUp,
            keyVolumeDown,
            keyBack,
            keyMenu,
            keySearch,
            keyCamera,
            padUp,
            padDown,
            padLeft,
            padRight,
            padCenter,
            headsetPlay,
            mediaNext,
            mediaPrevious,
            mediaPause,
            swipeLeft,
            swipeRight,
            swipeDown,
            swipeUp,
            barLeft,
            barMiddle,
            barRight,
            barLongLeft,
            barLongMiddle,
            barLongRight,
            keyMap,
        )

    // Miscellaneous
    val systemBar = Pref("systemBar", true)
    val fullScreen = Pref("fullScreen", true)
    val fitNotch = Pref("fitNotch", true)
    val keepAwake = Pref("keepAwake", true)
    val awakeMinutes = Pref("awakeMinutes", 5)
    val edgeBright = Pref("edgeBright", false)
    val edgeBrightRight = Pref("edgeBrightRight", false)
    val brightness = Pref("brightness", -1)
    val autoBrightResume = Pref("autoBrightResume", true)
    val autoBrightMinutes = Pref("autoBrightMinutes", 60)
    val edgeFont = Pref("edgeFont", false)
    val edgeFontLeft = Pref("edgeFontLeft", false)
    val keepLine = Pref("keepLine", false)
    /** An index of [Start]. */
    val startWith = Pref("startWith", Start.WHERE_LEFT.ordinal)
    val timeLeft = Pref("timeLeft", true)
    val timeLeftBarOnly = Pref("timeLeftBarOnly", false)
    val miniBar = Pref("miniBar", true)
    val barOnTop = Pref("barOnTop", false)
    val barBattery = Pref("barBattery", true)
    val barProgress = Pref("barProgress", true)
    val barChapterPages = Pref("barChapterPages", true)
    val barTotalPages = Pref("barTotalPages", false)
    val barChapter = Pref("barChapter", true)
    val barChapterTop = Pref("barChapterTop", false)
    val barChapterMargin = Pref("barChapterMargin", 0)
    val barChapterAlign = Pref("barChapterAlign", 1)
    val barBack = Pref("barBack", 0)
    val clock12 = Pref("clock12", false)
    val barMargin = Pref("barMargin", 0)
    val indent = Pref("indent", true)
    val indentSize = Pref("indentSize", 1.5f)
    val trimBlank = Pref("trimBlank", false)
    val trimTop = Pref("trimTop", false)
    val printPages = Pref("printPages", true)
    val bookFonts = Pref("bookFonts", false)
    // What is kept of the book's own formatting. Everything else follows the settings above.
    val keepStyles = Pref("keepStyles", true)
    val keepAlign = Pref("keepAlign", true)
    val keepSizes = Pref("keepSizes", false)
    val keepColours = Pref("keepColours", false)
    val keepIndents = Pref("keepIndents", false)
    val keepSpacing = Pref("keepSpacing", false)
    val publisherButton = Pref("publisherButton", true)
    val footnotes = Pref("footnotes", true)
    val remindLong = Pref("remindLong", false)
    val remindLongMinutes = Pref("remindLongMinutes", 60)
    val remindLongText =
        Pref("remindLongText", "You have been reading for a while. Rest your eyes a little.")
    val remindAt = Pref("remindAt", false)
    val remindAtTime = Pref("remindAtTime", "23:30")
    val remindAtText = Pref("remindAtText", "It is getting late.")
    val blueFilter = Pref("blueFilter", false)
    val blueFilterStrength = Pref("blueFilterStrength", 30)
    val tilt = Pref("tilt", false)
    val tiltSense = Pref("tiltSense", 80)
    val tiltDown = Pref("tiltDown", Act.PAGE_DOWN.name)
    val tiltUp = Pref("tiltUp", Act.PAGE_UP.name)
    val tiltUpSense = Pref("tiltUpSense", 75)
    val tiltAsk = Pref("tiltAsk", true)
    val pinchFont = Pref("pinchFont", false)
    val readingMode = Pref("readingMode", "SCROLL")
    /** While scrolling: continue into the next chapter automatically. */
    val endless = Pref("endless", true)
    val dualPage = Pref("dualPage", false)
    val dualLandscapeOnly = Pref("dualLandscapeOnly", false)
    val turnSound = Pref("turnSound", false)
    val turnSoundLevel = Pref("turnSoundLevel", 35)
    val ruler = Pref("ruler", false)
    val rulerSize = Pref("rulerSize", 2)
    val rulerStyle = Pref("rulerStyle", 0)
    val rulerAlpha = Pref("rulerAlpha", 95)
    val rulerColor = Pref("rulerColor", 0xFF2196F3.toInt())
    val firstWord = Pref("firstWord", false)
    val firstChars = Pref("firstChars", false)
    val showRecent = Pref("showRecent", false)
    val deadEdge = Pref("deadEdge", false)
    val deadLeft = Pref("deadLeft", 10)
    val deadRight = Pref("deadRight", 10)
    val deadTop = Pref("deadTop", 10)
    val deadBottom = Pref("deadBottom", 10)
    val linkDay = Pref("linkDay", 0xFF6060E5.toInt())
    val linkNight = Pref("linkNight", 0xFF6060E5.toInt())
    val nightImages = Pref("nightImages", false)
    val nightImagesDim = Pref("nightImagesDim", 30)
    val imageFull = Pref("imageFull", true)
    val imageWhite = Pref("imageWhite", false)
    val imageClear = Pref("imageClear", false)
    val imageFit = Pref("imageFit", false)
    /** 0: the built-in one, 1: another app, 2: a web page. */
    val dictionary = Pref("dictionary", 0)
    val meaning = Pref("meaning", true)
    val dictionaryUrl = Pref("dictionaryUrl", "https://en.wiktionary.org/wiki/%s")
    val dictionaryAtOnce = Pref("dictionaryAtOnce", false)
    val dictionaryGoogle = Pref("dictionaryGoogle", true)
    /** The dictionary chosen last where several know a word. */
    val dictionaryFirst = Pref("dictionaryFirst", "")
    val selectionButtons = Pref("selectionButtons", "Copy,Highlight,Note,Dict.,Speak,Share,Search")
    val barButtons = Pref("barButtons", "CHAPTERS,SPEAK,AUTO_SCROLL,SEARCH")

    // Read aloud
    val pitch = Pref("pitch", 10)
    val speed = Pref("speed", 26)
    val engine = Pref("engine", "")
    val voice = Pref("voice", "")
    val divide = Pref("divide", 1)
    val stopAfter = Pref("stopAfter", false)
    val stopMinutes = Pref("stopMinutes", 10)
    val stopPauses = Pref("stopPauses", false)
    val askBeforeSpeak = Pref("askBeforeSpeak", false)
    /** Milliseconds added to the voice's own pause after each piece. */
    val intervalMs = Pref("intervalMs", 0)
    val noFocus = Pref("noFocus", false)

    // Replacement
    val nameRegex = Pref("nameRegex", true)
    val nameMenu = Pref("nameMenu", true)
    val speechRegex = Pref("speechRegex", false)

    // Search, autoscroll, contents, bookmarks
    val lastSearch = Pref("lastSearch", "")
    val searches = Pref("searches", "")
    val searchBack = Pref("searchBack", false)
    val searchForward = Pref("searchForward", false)
    val searchCase = Pref("searchCase", true)
    val searchWord = Pref("searchWord", false)
    val scrollMode = Pref("scrollMode", 2)
    val scrollSpeed = Pref("scrollSpeed", 50)
    val scrollAsk = Pref("scrollAsk", true)
    val chaptersAtNew = Pref("chaptersAtNew", true)
    val chaptersReversed = Pref("chaptersReversed", false)
    val bookmarkAsk = Pref("bookmarkAsk", true)
    val bookmarkChapter = Pref("bookmarkChapter", true)
    val bookmarkByTime = Pref("bookmarkByTime", false)
    val markColor = Pref("markColor", 0)
    val markStyle = Pref("markStyle", 0)

    // Library
    val page = Pref("page", "recent")
    val shelfSort = Pref("shelfSort", 4)
    val shelfReverse = Pref("shelfReverse", false)
    val shelfUnread = Pref("shelfUnread", true)
    val shelfReading = Pref("shelfReading", true)
    val shelfFinished = Pref("shelfFinished", true)
    /** Only books stored on the device, downloaded or cached. */
    val shelfHere = Pref("shelfHere", false)
    val shelfLayout = Pref("shelfLayout", 1)
    /**
     * "all", or kind and name: "shelf:Reading", "series:…", "author:…", "tag:…", "folder:…",
     * "rating:4".
     */
    val shelfGroup = Pref("shelfGroup", "all")
    val favorite = Pref("favorite", "Favorites")
    val pinned = Pref("pinned", "")
    /** My Files: last folder, and sort order (see LocalFiles.sorted; 5 is newest first). */
    val filesFolder = Pref("filesFolder", "")
    val filesSort = Pref("filesSort", 5)
    val menuShelves = Pref("menuShelves", true)
    /**
     * Library tab: last selected side and group kind (by name) and layout. Sort and filters are
     * shared with the older shelf.
     */
    val librarySide = Pref("librarySide", "server")
    val libraryKind = Pref("libraryKind", "all")
    /** The library of the server whose books are shown; empty for all. */
    val library = Pref("library", "")
    val libraryPiles = Pref("libraryPiles", true)
    /** Title and author below a cover. */
    val libraryNames = Pref("libraryNames", true)
    val libraryCopies = Pref("libraryCopies", 0)
    /** How the files of the device are shown, like the books of the server. */
    val filesLayout = Pref("filesLayout", 0)
    val filesPerRow = Pref("filesPerRow", 3)
    val filesNames = Pref("filesNames", true)
    val filesDetails = Pref("filesDetails", true)
    val filesProgress = Pref("filesProgress", true)
    val filesFoldersFirst = Pref("filesFoldersFirst", true)
    val coverProgress = Pref("coverProgress", true)
    val coverRating = Pref("coverRating", false)
    /** Offset by 2: 1 means three books per row. */
    val coversPerRow2 = Pref("coversPerRow2", 1)
    val askAtStart = Pref("askAtStart", false)
    val openAnimation = Pref("openAnimation", false)
    val eink = Pref("eink", false)
    /** Accent colour; 0: the theme's own. */
    val accent = Pref("accent", 0)
    /**
     * Current app theme id: see AppThemes in the look package. The book page has its own colours
     * ([theme]).
     */
    val appTheme = Pref("appTheme", "night")
    /**
     * Day and night themes, which of the two is on, and whether the system dark mode decides it:
     * see DayNight in the look package.
     */
    val dayTheme = Pref("dayTheme", "paper")
    val nightTheme = Pref("nightTheme", "night")
    val appNight = Pref("appNight", true)
    val followPhone = Pref("followPhone", false)
    /** Last system value, "day" or "night"; empty if not checked. */
    val phonePeriod = Pref("phonePeriod", "")
    val floatButton = Pref("floatButton", true)
    /** Offline use: do not show the sign-in page automatically. */
    val noServer = Pref("noServer", false)
    /** The introduction was finished or skipped. */
    val welcomed = Pref("welcomed", false)
    /**
     * Show on Home that the Library is a swipe away; set by the introduction, ends with a swipe.
     */
    val swipeHint = Pref("swipeHint", false)
    /** The tips for the first book and for read aloud are still to be shown. */
    val tipReader = Pref("tipReader", true)
    val tipAloud = Pref("tipAloud", true)
    /** The question about going on in the background was answered. */
    val askedToRunOn = Pref("askedToRunOn", false)
    val lastBook = Pref("lastBook", 0L)
    val readerOpen = Pref("readerOpen", false)

    // Books on this phone
    val cacheBooks = Pref("cacheBooks", true)
    val cacheCount = Pref("cacheCount", 5)
    /** In MB. */
    val cacheSize = Pref("cacheSize", 500)
    val cacheWifi = Pref("cacheWifi", false)

    fun strings(p: Pref<String>): MutableList<String> =
        if (p().isEmpty()) mutableListOf()
        else JSONArray(p()).let { a -> MutableList(a.length()) { a.getString(it) } }

    fun save(p: Pref<String>, list: List<String>) = p.set(JSONArray(list).toString())

    /** All settings as text, for a backup. Sign-in data is stored elsewhere and never included. */
    fun export(): String =
        JSONObject().apply { for (p in Pref.all.values) if (p.stored) put(p.key, p()) }.toString(1)

    /** Applies the settings in [text] and keeps the others. For themes. */
    fun import(text: String) = take(JSONObject(text), clear = false)

    /** Restores a backup: settings it does not contain are reset to their defaults. */
    fun restore(text: String) = take(JSONObject(text), clear = true)

    private fun take(o: JSONObject, clear: Boolean) {
        if (clear) store.clear()
        for (k in o.keys()) {
            // Settings from before they were renamed are joined below.
            val p = Pref.all[k]
            if (p == null) {
                (o.get(k) as? Boolean)?.takeIf { k in joined }?.let { store.putBoolean(k, it) }
                continue
            }
            // Skip values of the wrong type: stored, they would crash the app on the next read.
            val v = o.get(k)
            when (p.default) {
                is Boolean -> if (v is Boolean) p.put(v)
                is String -> if (v is String) p.put(v)
                is Float -> if (v is Number) p.put(v.toFloat())
                is Long -> if (v is Number) p.put(v.toLong())
                is Int -> if (v is Number) p.put(v.toInt())
            }
        }
        joinOld()
        listeners.toList().forEach { it(theme) }
    }
}

/** Actions for taps, keys and gestures. */
enum class Act {
    PAGE_UP,
    PAGE_DOWN,
    PRIOR_FILE,
    NEXT_FILE,
    SEARCH,
    BOOKMARKS,
    BOOK_INFO,
    THEME,
    MENU,
    CHAPTERS,
    FONT_SIZE,
    SHOW_CHAPTERS,
    PRIOR_CHAPTER,
    NEXT_CHAPTER,
    SHELF,
    NONE,
    CLOSE,
    SELECT,
    AUTO_SCROLL,
    SPEAK,
    BRIGHTNESS,
    VISUAL,
    CONTROL,
    MISC,
    LINE_UP,
    LINE_DOWN,
    ORIENTATION,
    DAY_NIGHT,
    TILT,
    DUAL,
    RULER,
    SYNC_TO,
    SYNC_FROM;

    companion object {
        fun of(name: String) = entries.firstOrNull { it.name == name } ?: NONE
    }
}
