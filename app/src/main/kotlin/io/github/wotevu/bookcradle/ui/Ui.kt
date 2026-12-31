package io.github.wotevu.bookcradle.ui

import android.app.Activity
import android.app.ActivityOptions
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.provider.DocumentsContract
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.ComposeView
import io.github.wotevu.bookcradle.R
import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.library.PhoneFiles
import io.github.wotevu.bookcradle.look.AppThemes
import io.github.wotevu.bookcradle.look.BookCradleTheme
import io.github.wotevu.bookcradle.look.DayNight
import io.github.wotevu.bookcradle.look.QUICK
import io.github.wotevu.bookcradle.reader.voicePanel
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.IntoBook
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.stage.Edge
import io.github.wotevu.bookcradle.stage.Handed
import io.github.wotevu.bookcradle.stage.LocalStage
import io.github.wotevu.bookcradle.stage.Picked
import io.github.wotevu.bookcradle.stage.SIDE_DIM
import io.github.wotevu.bookcradle.stage.Stage
import java.io.IOException
import okio.BufferedSink
import okio.Path
import okio.buffer
import okio.sink

fun Context.dpf(v: Int) = v * resources.displayMetrics.density

fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density + .5f).toInt()

fun View.dp(v: Number) = context.dp(v)

const val FILL = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun frame(w: Int = FILL, h: Int = FILL, gravity: Int = Gravity.NO_GRAVITY) =
    FrameLayout.LayoutParams(w, h, gravity)

fun View.keyboard(show: Boolean) {
    val m = context.getSystemService(InputMethodManager::class.java)
    if (show) {
        requestFocus()
        post { m.showSoftInput(this, 0) }
    } else m.hideSoftInputFromWindow(windowToken, 0)
}

/** Tells the app's colours whether the system is in dark mode. */
fun Context.lookAtPhone() =
    DayNight.phone(
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
    )

/** A Compose view with the app theme. */
fun Screen.look(content: @Composable () -> Unit) =
    ComposeView(this).apply {
        isClickable = true
        setContent {
            CompositionLocalProvider(LocalStage provides this@look) {
                BookCradleTheme(content = content)
            }
        }
    }

/** An activity that stacks pages as layers; Back removes the top one. */
abstract class Screen : androidx.activity.ComponentActivity(), Stage {
    lateinit var root: FrameLayout
    var insetTop = 0
    var insetBottom = 0

    private class Layer(val view: View, val shade: View?, val firm: Boolean, val closed: () -> Unit)

    private val layers = mutableStateListOf<Layer>()
    open val covered: Boolean
        get() = layers.isNotEmpty()

    /** The palette this screen and its pages were built with. */
    private var worn: io.github.wotevu.bookcradle.look.Palette? = null
    /** Set by a page that opens the colour settings: reopens that page in the new colours. */
    var comeBack: (() -> Unit)? = null

    /**
     * Applies the palette the settings and system ask for; true if it differs from the one the
     * screen was built with.
     */
    private fun dress(): Boolean {
        lookAtPhone()
        Skin.wear()
        return (worn != Skin.palette).also { worn = Skin.palette }
    }

    /**
     * Call whenever the colours may have changed. An open page may hold unsaved input, so it is
     * left until closed, unless the colour settings were reached through it.
     */
    fun recolour() {
        val back = comeBack
        if (covered && back == null) return
        comeBack = null
        if (dress()) recoloured(back)
    }

    /** Rebuild everything on this screen. [back]: see [comeBack]. */
    protected open fun recoloured(back: (() -> Unit)?) {
        popAll()
        back?.invoke()
    }

    /** The activity is about to be recreated. */
    protected var remaking = false
        private set

    /** Recreate only once, even if two callers ask at the same moment. */
    override fun recreate() {
        if (!remaking) {
            remaking = true
            super.recreate()
        }
    }

    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        recolour()
    }

    /** False for a screen with its own opening animation. */
    protected open val plainOpening
        get() = true

    /**
     * Activities open and close with a short fade only (none on e-paper): no sliding or scaling.
     */
    private fun plainWays() {
        val come = if (S.eink()) 0 else R.anim.come
        val go = if (S.eink()) 0 else R.anim.go
        val stay = if (S.eink()) 0 else R.anim.stay
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            if (plainOpening) overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, come, stay)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, stay, go)
        } else if (plainOpening) @Suppress("DEPRECATION") overridePendingTransition(come, stay)
    }

    override fun finish() {
        super.finish()
        if (android.os.Build.VERSION.SDK_INT < 34)
            @Suppress("DEPRECATION")
            overridePendingTransition(
                if (S.eink()) 0 else R.anim.stay,
                if (S.eink()) 0 else R.anim.go,
            )
    }

    override fun onCreate(state: android.os.Bundle?) {
        dress()
        super.onCreate(state)
        plainWays()
        root = FrameLayout(this)
        root.setBackgroundColor(Skin.page)
        window.setDecorFitsSystemWindows(this)
        root.setOnApplyWindowInsetsListener { _, i ->
            @Suppress("DEPRECATION")
            run {
                insetTop = maxOf(i.systemWindowInsetTop, i.displayCutout?.safeInsetTop ?: 0)
                insetBottom = i.systemWindowInsetBottom
            }
            insets()
            i
        }
        setContentView(root)
        onBackPressedDispatcher.addCallback(
            this,
            object : androidx.activity.OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = back()
            },
        )
    }

    @Suppress("DEPRECATION")
    private fun android.view.Window.setDecorFitsSystemWindows(a: Activity) {
        if (android.os.Build.VERSION.SDK_INT >= 30) setDecorFitsSystemWindows(false)
        else
            decorView.systemUiVisibility =
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
    }

    override fun onStart() {
        super.onStart()
        recolour()
        Gate.check(this)
    }

    override fun onStop() {
        super.onStop()
        Gate.left(this)
    }

    open fun insets() {
        layers.forEach { pad(it.view) }
    }

    private fun pad(v: View) {
        (v.tag as? String)?.let { t ->
            v.setPadding(
                v.paddingLeft,
                if ('t' in t) insetTop else v.paddingTop,
                v.paddingRight,
                if ('b' in t) insetBottom else v.paddingBottom,
            )
        }
    }

    /**
     * [pads]: "t" insets for the status bar, "b" for the navigation bar. A [firm] page closes only
     * itself.
     */
    fun push(
        view: View,
        at: FrameLayout.LayoutParams = frame(),
        pads: String = "tb",
        shade: Int = 0,
        from: Int = Gravity.NO_GRAVITY,
        firm: Boolean = false,
        closed: () -> Unit = {},
    ) {
        val s =
            if (shade == 0) null
            else
                View(this).apply {
                    setBackgroundColor(shade)
                    setOnClickListener { dismiss() }
                }
        s?.let { root.addView(it, frame()) }
        view.tag = pads
        view.isClickable = true
        root.addView(view, at)
        layers += Layer(view, s, firm, closed)
        pad(view)
        layered()
        if (from != Gravity.NO_GRAVITY)
            view.post {
                when (from) {
                    Gravity.START -> view.translationX = -view.width.toFloat()
                    Gravity.TOP -> view.translationY = -view.height.toFloat()
                    Gravity.BOTTOM -> view.translationY = view.height.toFloat()
                }
                view
                    .animate()
                    .translationX(0f)
                    .translationY(0f)
                    .setInterpolator(android.view.animation.DecelerateInterpolator())
                    .setDuration(QUICK.toLong())
                    .start()
            }
    }

    override fun pop(): Boolean {
        val l = layers.removeLastOrNull() ?: return false
        l.view.keyboard(false)
        root.removeView(l.view)
        l.shade?.let { root.removeView(it) }
        l.closed()
        layered()
        if (!covered) recolour()
        return true
    }

    /** Back or a tap outside the top page. A firm page stays. */
    fun dismiss() {
        if (layers.lastOrNull()?.firm == false) pop()
    }

    /** Called whenever a page is added or removed. */
    open fun layered() {}

    fun popAll() {
        while (pop()) Unit
    }

    // Files: the system picker grants access to the chosen file only.
    private val answers = HashMap<Int, (android.net.Uri) -> Unit>()
    private var question = 100

    @Suppress("DEPRECATION")
    private fun ask(i: android.content.Intent, done: (android.net.Uri) -> Unit) {
        answers[++question] = done
        try {
            startActivityForResult(i, question)
        } catch (_: android.content.ActivityNotFoundException) {
            toast("This phone has no file picker")
        }
    }

    override fun pick(type: String, done: (Picked) -> Unit) =
        ask(
            Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type)
        ) { u ->
            Work.run(
                {
                    val data = contentResolver.openInputStream(u) ?: throw IOException()
                    Picked(
                        named(u),
                        contentResolver.getType(u) ?: "application/octet-stream",
                        data.use { it.readBytes() },
                    )
                },
                { toast("This file could not be read") },
            ) {
                if (!isDestroyed) done(it)
            }
        }

    private fun named(u: android.net.Uri): String =
        contentResolver
            .query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "file"

    /** Asks where to create a file; the caller writes it. */
    private fun newFile(name: String, type: String, done: (android.net.Uri) -> Unit) =
        ask(
            Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType(type)
                .putExtra(Intent.EXTRA_TITLE, name),
            done,
        )

    override fun save(name: String, type: String, data: () -> ByteArray) =
        newFile(name, type) { u ->
            try {
                contentResolver.openOutputStream(u, "wt")!!.use { it.write(data()) }
                toast("Saved")
            } catch (e: Exception) {
                toast("Not saved: ${e.message}")
            }
        }

    override fun saveLarge(
        name: String,
        begun: () -> Unit,
        write: suspend (BufferedSink) -> Unit,
        fail: (Exception) -> Unit,
        done: () -> Unit,
    ) =
        newFile(name, PhoneFiles.type(name)) { u ->
            begun()
            Work.run(
                {
                    try {
                        (contentResolver.openOutputStream(u, "wt") ?: throw IOException())
                            .sink()
                            .buffer()
                            .use { write(it) }
                    } catch (e: Exception) {
                        // A partial file with the right name is worse than none.
                        try {
                            DocumentsContract.deleteDocument(contentResolver, u)
                        } catch (_: Exception) {}
                        throw e
                    }
                },
                fail,
            ) {
                done()
            }
        }

    // What else a screen may ask of Android.

    private val other by lazy { Outside(this) }

    override val gone
        get() = isDestroyed

    override fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    override fun copy(text: String) =
        getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("", text))

    override fun share(text: String) = other.share(text)

    override fun share(files: List<Handed>, title: String?, fail: (Exception) -> Unit) =
        other.share(files, title, fail)

    override fun outside(file: Path, share: Boolean) = other.file(file.toFile(), share)

    override fun shortcut(book: Book) = other.shortcut(book)

    override fun allowFiles() = other.allowFiles()

    override fun systemPage() {
        if (!other.page(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, own = true))
            toast(say(Res.string.did_not_work))
    }

    override fun mayTell() = other.mayTell()

    override val mayBeStopped
        get() = other.mayBeStopped

    override fun runOn(done: () -> Unit) = other.runOn(done)

    override fun onRequestPermissionsResult(code: Int, asked: Array<String>, given: IntArray) {
        super.onRequestPermissionsResult(code, asked, given)
        other.answered(code)
    }

    override fun voices() = voicePanel()

    override fun read(book: Long, aloud: Boolean, cfi: String) {
        val grow =
            if (cfi.isEmpty() && S.openAnimation() && !S.eink())
                ActivityOptions.makeScaleUpAnimation(
                        root,
                        root.width / 4,
                        root.height / 4,
                        root.width / 2,
                        root.height / 2,
                    )
                    .toBundle()
            else null
        val i = IntoBook.reader(this, book, aloud)
        startActivity(if (cfi.isEmpty()) i else i.putExtra("cfi", cfi), grow)
    }

    override fun signIn(): Boolean {
        startActivity(ShellActivity.signIn(this))
        return true
    }

    override fun exit() = finishAffinity()

    override fun push(
        edge: Edge,
        clear: Boolean,
        firm: Boolean,
        closed: () -> Unit,
        content: @Composable () -> Unit,
    ) {
        val at = if (edge == Edge.TOP) Gravity.TOP else Gravity.BOTTOM
        push(
            look(content),
            when (edge) {
                Edge.ALL -> frame()
                Edge.START -> frame(WRAP, FILL, Gravity.START)
                else -> frame(FILL, WRAP, at)
            },
            if (edge == Edge.START) "tb" else "",
            when {
                edge == Edge.ALL -> 0
                clear -> 1
                edge == Edge.START -> SIDE_DIM.toInt()
                else -> AppThemes.palette().scrim.toArgb()
            },
            when {
                Skin.paper -> Gravity.NO_GRAVITY
                edge == Edge.BOTTOM -> Gravity.BOTTOM
                edge == Edge.START -> Gravity.START
                else -> Gravity.NO_GRAVITY
            },
            firm,
            closed,
        )
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, result: Int, data: android.content.Intent?) {
        other.answered(code)
        val f = answers.remove(code)
        val u = data?.data
        if (result != RESULT_OK || u == null) return
        // The chosen file may be gone or unreadable by now; do not crash.
        try {
            f?.invoke(u)
        } catch (_: java.io.IOException) {
            toast("This file could not be read")
        } catch (_: SecurityException) {
            toast("This file could not be read")
        }
    }

    /** The Back key or gesture. */
    open fun back() {
        if (covered) dismiss() else leave()
    }

    open fun leave() {
        if (isTaskRoot) moveTaskToBack(false) else finish()
    }
}

fun <T> MutableList<T>.removeLastOrNull(): T? = if (isEmpty()) null else removeAt(size - 1)
