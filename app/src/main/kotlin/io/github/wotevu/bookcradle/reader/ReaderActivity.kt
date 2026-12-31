package io.github.wotevu.bookcradle.reader

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.wotevu.bookcradle.BuildConfig
import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.core.Act
import io.github.wotevu.bookcradle.core.Pref
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.core.Session
import io.github.wotevu.bookcradle.core.Themes
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.shell.IntoBook
import io.github.wotevu.bookcradle.shell.ShellActivity
import io.github.wotevu.bookcradle.ui.Screen
import io.github.wotevu.bookcradle.ui.Skin
import io.github.wotevu.bookcradle.ui.frame
import io.github.wotevu.bookcradle.ui.look
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/** The window of the reading screen, with what only phones have. */
class ReaderActivity : Screen(), Device, SensorEventListener {
    private val trail: Trail by viewModels()

    /** The book to read; a new object starts the screen afresh. */
    private class Wish(val book: Long, val cfi: String, val aloud: Boolean)

    private var wish by mutableStateOf<Wish?>(null)
    private var menuOpen = false
    private var pageLookedAt = false
    private var top by mutableIntStateOf(0)
    private var bottom by mutableIntStateOf(0)

    /** Set by the screen as long as it is there. */
    var reader: Reader? = null
        private set

    override val covered
        get() = super.covered

    override val speech
        get() = Speaker

    override val plainOpening
        get() = !S.openAnimation()

    /** In a debug build a file of this name lets tests read without moving the reading position. */
    override val trial
        get() = BuildConfig.DEBUG && File(filesDir, "trial").exists()

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        root.addView(
            look {
                wish?.let { w ->
                    key(w) {
                        ReaderScreen(this, this, w.book, trail, w.cfi, w.aloud, top, bottom) {
                            reader = it
                        }
                    }
                }
            },
            frame(),
        )
        S.listeners += settings
        orientation()
        bars()
        light()
        touched()
        load(intent, false)
    }

    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        intent = i
        if (i.hasExtra("book") && i.getLongExtra("book", 0) != wish?.book) load(i, true)
    }

    private fun load(i: Intent, other: Boolean) {
        val id =
            i.getLongExtra("book", 0L).takeIf { it != 0L } ?: Session.open?.book?.id ?: S.lastBook()
        if (other) {
            popAll()
            trail.fresh()
        }
        wish = Wish(id, i.getStringExtra("cfi") ?: "", i.getBooleanExtra(IntoBook.SPEAK, false))
        // Only once: the system may open the screen with the same wish again much later.
        i.removeExtra("cfi")
        i.removeExtra(IntoBook.SPEAK)
    }

    override fun onStart() {
        super.onStart()
        sensors()
    }

    override fun onStop() {
        super.onStop()
        getSystemService(SensorManager::class.java).unregisterListener(this)
    }

    override fun onDestroy() {
        S.listeners -= settings
        super.onDestroy()
    }

    override fun leave() {
        if (isTaskRoot) startActivity(Intent(this, ShellActivity::class.java))
        finish()
    }

    override fun back() {
        if (covered) dismiss() else reader?.back() ?: leave()
    }

    override fun layered() {
        root.post { if (!isDestroyed) bars() }
    }

    override fun read(book: Long) =
        startActivity(Intent(this, ReaderActivity::class.java).putExtra("book", book))

    override fun settings(page: Page?) =
        startActivity(
            if (page == null) ShellActivity.settings(this) else ShellActivity.settings(this, page)
        )

    override fun bookPage(book: Long) = startActivity(ShellActivity.bookPage(this, book))

    // ---- The window

    private val settings: (Pref<*>) -> Unit = { p ->
        when (p) {
            S.systemBar,
            S.fullScreen,
            S.fitNotch -> {
                bars()
                insets()
            }
            S.theme,
            S.fontColor -> bars()
            S.orientation -> orientation()
            S.brightness -> light()
            S.keepAwake,
            S.awakeMinutes -> touched()
            S.tilt,
            S.shake -> sensors()
        }
    }

    override fun follow(menu: Boolean, looked: Boolean) {
        if (menu == menuOpen && looked == pageLookedAt) return
        menuOpen = menu
        pageLookedAt = looked
        bars()
    }

    private fun orientation() {
        requestedOrientation =
            listOf(
                ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR,
                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT,
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            )[S.orientation().coerceIn(0, 6)]
    }

    @Suppress("DEPRECATION")
    private fun bars() {
        val all = menuOpen || covered
        // The icons of the status bar are read against what is on top: a screen of the app, or the
        // page with colours of its own.
        val dark = if (all && !pageLookedAt) Skin.night else Themes.dark(S.fontColor())
        if (Build.VERSION.SDK_INT >= 30)
            window.insetsController?.let { c ->
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                val status = WindowInsets.Type.statusBars()
                val keys = WindowInsets.Type.navigationBars()
                if (S.systemBar() || all) c.show(status) else c.hide(status)
                if (!S.fullScreen() || all) c.show(keys) else c.hide(keys)
                val both =
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                        WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                c.setSystemBarsAppearance(if (dark) 0 else both, both)
            }
        else
            window.decorView.systemUiVisibility =
                android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                    android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    (if (S.systemBar() || all) 0
                    else android.view.View.SYSTEM_UI_FLAG_FULLSCREEN) or
                    (if (!S.fullScreen() || all) 0
                    else android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION) or
                    (if (dark) 0 else android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
    }

    private var clockHeight = 0

    override fun insets() {
        super.insets()
        if (insetTop > 0) clockHeight = insetTop
        val now = root.rootWindowInsets
        // The page keeps its size when the menu shows the bars or the keyboard opens.
        val typing = Build.VERSION.SDK_INT >= 30 && now?.isVisible(WindowInsets.Type.ime()) == true
        if (typing && !S.fullScreen()) return
        val notch = now?.displayCutout?.safeInsetTop ?: 0
        top = if (S.systemBar()) clockHeight else if (S.fitNotch()) notch else 0
        bottom = if (S.fullScreen()) 0 else insetBottom
    }

    private fun light() {
        val v = S.brightness()
        window.attributes =
            window.attributes.apply {
                screenBrightness =
                    if (v < 0) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    else (v / 100f).coerceIn(.01f, 1f)
            }
    }

    override val brightness: Int
        get() =
            try {
                Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) * 100 /
                    255
            } catch (_: Settings.SettingNotFoundException) {
                50
            }

    private val sleep = Runnable {
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun touched() {
        root.removeCallbacks(sleep)
        if (S.keepAwake()) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (S.awakeMinutes() > 0) root.postDelayed(sleep, S.awakeMinutes() * 60_000L)
        } else sleep.run()
    }

    override val battery: Int?
        get() =
            registerReceiver(
                    null as BroadcastReceiver?,
                    IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                )
                ?.let {
                    it.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 /
                        it.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                }

    override fun turning(speed: Float) {
        if (S.turnSound()) Sounds.move(speed)
    }

    override fun turned() {
        if (S.turnSound()) Sounds.land()
    }

    // ---- Other apps

    private fun start(i: Intent) =
        try {
            startActivity(i)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }

    override fun web(address: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse(address)))

    private fun words(t: String) =
        Intent(Intent.ACTION_PROCESS_TEXT)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, t)
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)

    override fun lookUp(words: String) = start(Intent.createChooser(words(words), null))

    override fun copy(text: String) {
        super.copy(text)
        // Newer phones say so themselves.
        if (Build.VERSION.SDK_INT < 33) toast(say(Res.string.copied))
    }

    // ---- Tilting and shaking

    private var level = Float.NaN
    private var tiltedAt = 0L
    private var shakes = 0
    private var shookAt = 0L

    private fun sensors() {
        val m = getSystemService(SensorManager::class.java)
        m.unregisterListener(this)
        if (S.tilt() || Act.of(S.shake()) != Act.NONE)
            m.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)?.let {
                m.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
            }
    }

    override fun onAccuracyChanged(s: Sensor?, a: Int) {}

    override fun onSensorChanged(e: SensorEvent) {
        val r = reader ?: return
        val now = System.currentTimeMillis()
        val (x, y, z) = e.values
        val shake = Act.of(S.shake())
        val push = abs(sqrt(x * x + y * y + z * z) - SensorManager.GRAVITY_EARTH)
        if (shake != Act.NONE && push > 22 - S.shakeSense() * .17f) {
            if (now - shookAt > 1500) shakes = 0
            if (now - shookAt > 120) {
                shookAt = now
                if (++shakes >= 3) {
                    shakes = 0
                    shookAt = now + 1000
                    r.act(shake)
                }
            }
        }
        if (!S.tilt() || covered || menuOpen) return
        if (level.isNaN()) level = x
        level += (x - level) * .01f
        // Above 0 it leans to the right.
        val lean = level - x
        if (now - tiltedAt < 700) return
        if (lean > 7.5f - S.tiltSense() * .055f) {
            tiltedAt = now
            r.act(Act.of(S.tiltDown()))
        } else if (-lean > 7.5f - S.tiltUpSense() * .055f) {
            tiltedAt = now
            r.act(Act.of(S.tiltUp()))
        }
    }
}
