package io.github.wotevu.bookcradle

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.library.Covers
import io.github.wotevu.bookcradle.library.PhoneFiles
import io.github.wotevu.bookcradle.library.SendFile
import io.github.wotevu.bookcradle.reader.Speaker
import io.github.wotevu.bookcradle.time.elapsed
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath

open class App : Application(), androidx.work.Configuration.Provider {
    /** WorkManager is initialized on first use, so app start does not wait for it. */
    override val workManagerConfiguration
        get() = androidx.work.Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        appVersion = BuildConfig.VERSION_NAME
        openFolders()
        noteCrashes("Android ${Build.VERSION.RELEASE}, ${Build.MANUFACTURER} ${Build.MODEL}")
        runBlocking { openApp(::kept, KeystoreVault) { databaseOf(this@App) } }
        elapsed = SystemClock::elapsedRealtime
        PhoneFiles.open(this)
        Covers.open(this)
        SendFile.clear(this)
        BuildConfig.DICTIONARIES.let { if (it.isNotEmpty()) Dictionaries.home = it }
        openDownloads(this)
        Speaker.app = this
        Aloud.stop = Speaker::stop
        Aloud.on = { Speaker.on }
        Aloud.rebuild = { Speaker.reciter?.rebuild() }
        Stats.aloud = { Speaker.state == Reciter.State.SPEAKING }
        // A stopping activity may be the last thing the app does, so queued database writes are
        // flushed first.
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityStopped(activity: Activity) = runBlocking { Db.flush() }

                override fun onActivityCreated(activity: Activity, state: Bundle?) {}

                override fun onActivityStarted(activity: Activity) {}

                override fun onActivityResumed(activity: Activity) {}

                override fun onActivityPaused(activity: Activity) {}

                override fun onActivitySaveInstanceState(activity: Activity, out: Bundle) {}

                override fun onActivityDestroyed(activity: Activity) {}
            }
        )
    }
}

/** Tells the shared code where the app keeps its files. */
fun Context.openFolders() {
    Folders.files = filesDir.toOkioPath()
    Folders.cache = cacheDir.toOkioPath()
}
