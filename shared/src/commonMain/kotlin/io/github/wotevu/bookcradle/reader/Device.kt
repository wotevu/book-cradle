package io.github.wotevu.bookcradle.reader

import io.github.wotevu.bookcradle.config.Page

/**
 * What the reading screen asks of the device beside [io.github.wotevu.bookcradle.stage.Stage]. What
 * a system does not have is left as it is here.
 */
interface Device {
    /** A menu or panel is open over the page. */
    val covered: Boolean

    /** In percent; null without a battery. */
    val battery: Int?
        get() = null

    /** Null: this device cannot read aloud. */
    val speech: Speech?
        get() = null

    /** Tests read without leaving a trace. */
    val trial: Boolean
        get() = false

    /** The brightness of the screen now, in percent. */
    val brightness: Int
        get() = 50

    /**
     * The system's bars follow what is open: the [menu], or a panel that leaves the page in view,
     * so that it can be [looked] at.
     */
    fun follow(menu: Boolean, looked: Boolean) {}

    /** The page was touched, so the screen stays on for a while. */
    fun touched() {}

    /** A page moves at [speed] pages per second; the sound of paper follows it. */
    fun turning(speed: Float) {}

    fun turned() {}

    /** Opens an address outside of the app. False if nothing can open it. */
    fun web(address: String): Boolean

    /** Looks words up in another app. False if there is none. */
    fun lookUp(words: String): Boolean = false

    /** The settings, over the page: Back leads here again. */
    fun settings(page: Page? = null)

    /** The page about the book, over this one. */
    fun bookPage(book: Long)

    /** Reads another book instead of this one. */
    fun read(book: Long)

    /** Closes the reading screen. */
    fun leave()
}
