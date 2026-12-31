package io.github.wotevu.bookcradle

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import androidx.compose.ui.test.junit4.ComposeTestRule
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Contents
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.Source
import io.github.wotevu.bookcradle.page.PageState
import io.github.wotevu.bookcradle.reader.Reader
import io.github.wotevu.bookcradle.reader.ReaderActivity
import java.util.concurrent.TimeUnit
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.shadows.ShadowLooper

/** The reading screen in a test. Chapters are laid out beside the test, which waits here. */
class OpenReader(private val rule: ComposeTestRule) {
    lateinit var c: ActivityController<ReaderActivity>
    val a: ReaderActivity
        get() = c.get()

    val r: Reader
        get() = a.reader!!

    val page: PageState
        get() = r.page

    fun open(
        book: Long,
        contents: Contents = Made.contents,
        source: Source = Made.source,
    ): ReaderActivity {
        close()
        Session.open = Session(Library.find(book)!!, contents, source)
        return start(book)
    }

    /** Opens the screen for a book that is not open yet; [comes]: it can be opened. */
    fun start(book: Long, comes: Boolean = true): ReaderActivity {
        close()
        c =
            Robolectric.buildActivity(
                    ReaderActivity::class.java,
                    Intent(RuntimeEnvironment.getApplication(), ReaderActivity::class.java)
                        .putExtra("book", book),
                )
                .setup()
        if (comes) settle() else pass(600)
        return a
    }

    /** After a test, or this screen would still listen to the settings in the next one. */
    fun close() {
        if (::c.isInitialized) c.close()
    }

    fun goTo(chapter: Int) {
        r.goHref("t/c$chapter.xhtml", false)
        settle()
        check(page.index == chapter)
    }

    /** Lets time pass on both clocks: that of Android and that of the screens in Compose. */
    fun pass(ms: Long) {
        ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /** Waits until the page is there, and the chapters beside it, and nothing moves. */
    fun settle(ms: Long = 600) {
        pass(ms)
        await { !page.waiting && beside() }
        pass(20)
    }

    /** The chapters before and after this one are laid out, so that a finger can go there. */
    fun beside(): Boolean {
        val i = page.index
        return (i - 1..i + 1).all {
            it !in 0..<page.session!!.count || page.lastPageStart(it) != null
        }
    }

    fun await(what: () -> Boolean) {
        repeat(1000) {
            if (a.reader?.page?.page != null && what()) return
            Thread.sleep(5)
            pass(16)
        }
        error("The page did not come")
    }

    // ---- A finger

    fun send(act: Int, x: Float, y: Float) {
        val e = MotionEvent.obtain(1000, time, act, x, y, 0)
        a.window.decorView.dispatchTouchEvent(e)
        e.recycle()
    }

    fun tap(x: Float, y: Float) {
        send(MotionEvent.ACTION_DOWN, x, y)
        time += 20
        send(MotionEvent.ACTION_UP, x, y)
        time += 1000
    }

    fun shot(): Bitmap {
        rule.waitForIdle()
        val v = a.window.decorView
        return Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also {
            v.draw(Canvas(it))
        }
    }

    companion object {
        /** One clock for the fingers of all tests: it must not run backwards. */
        var time = 1000L
    }
}

// ---- For tests that open the reading screen in their own way

/** Waits until the page is there, if there is going to be one. */
fun ReaderActivity.settle() {
    repeat(400) { n ->
        ShadowLooper.idleMainLooper(20, TimeUnit.MILLISECONDS)
        val p = reader?.page
        if (p?.page != null && !p.waiting) {
            // In a test with a Compose rule, what belongs to it may still be running beside.
            Thread.sleep(30)
            return ShadowLooper.idleMainLooper()
        }
        if (isFinishing) return
        // What says that there is no book to show covers everything.
        if (covered && n > 100) return
        Thread.sleep(5)
    }
}

/** The page, once it is there. */
val ReaderActivity.page: PageState
    get() {
        settle()
        return reader!!.page
    }

/** Does this, and waits for what comes of it. */
fun ReaderActivity.act(a: Act) {
    settle()
    reader!!.act(a)
    settle()
}
