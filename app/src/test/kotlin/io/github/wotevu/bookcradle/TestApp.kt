package io.github.wotevu.bookcradle

import android.app.Activity
import android.app.Instrumentation
import android.os.Bundle
import coil3.imageDecoderEnabled
import io.github.wotevu.bookcradle.core.Library
import io.github.wotevu.bookcradle.core.S
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.reader.Speaker
import java.io.File
import java.lang.reflect.Method
import org.robolectric.TestLifecycleApplication
import org.robolectric.shadows.ShadowLooper

/**
 * Robolectric starts this instead of [App], anew for every test. All tests of a process share what
 * is static, so a screen that one leaves open would hear what the next one does, and work that it
 * still has in the queue would keep the screens of the next one from being drawn. Therefore they
 * are closed here, whether the test does it or not.
 */
class TestApp : App(), TestLifecycleApplication {
    private val open = LinkedHashSet<Activity>()
    private val running = HashSet<Activity>()

    override fun onCreate() {
        S.listeners.clear()
        Library.listeners.clear()
        Speaker.listeners.clear()
        // Robolectric has Android's newer decoder of pictures on every system but Windows.
        if (File.separatorChar == '\\') Covers.tune = { imageDecoderEnabled(false) }
        super.onCreate()
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityCreated(a: Activity, state: Bundle?) {
                    open += a
                }

                override fun onActivityStarted(a: Activity) {}

                override fun onActivityResumed(a: Activity) {
                    running += a
                }

                override fun onActivityPaused(a: Activity) {
                    running -= a
                }

                override fun onActivityStopped(a: Activity) {}

                override fun onActivitySaveInstanceState(a: Activity, out: Bundle) {}

                override fun onActivityDestroyed(a: Activity) {
                    open -= a
                }
            }
        )
    }

    override fun beforeTest(method: Method) {}

    override fun prepareTest(test: Any) {}

    override fun afterTest(method: Method) {
        val system = Instrumentation()
        for (a in open.toList().asReversed()) {
            if (a in running) system.callActivityOnPause(a)
            system.callActivityOnStop(a)
            system.callActivityOnDestroy(a)
            a.window.decorView.let {
                if (it.isAttachedToWindow) a.windowManager.removeViewImmediate(it)
            }
        }
        ShadowLooper.idleMainLooper()
    }
}
