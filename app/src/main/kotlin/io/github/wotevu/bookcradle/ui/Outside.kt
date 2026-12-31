package io.github.wotevu.bookcradle.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import io.github.wotevu.bookcradle.core.Book
import io.github.wotevu.bookcradle.core.Work
import io.github.wotevu.bookcradle.core.say
import io.github.wotevu.bookcradle.library.PhoneFiles
import io.github.wotevu.bookcradle.library.SendFile
import io.github.wotevu.bookcradle.look.coverPicture
import io.github.wotevu.bookcradle.reader.ReaderActivity
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Handed
import java.io.File

/** What a [Screen] does with other apps and with the pages of Android's settings. */
internal class Outside(private val a: Screen) {
    fun share(text: String) =
        a.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                null,
            )
        )

    /**
     * The files are copied to a cache folder for the other app; the folder is emptied at the next
     * start.
     */
    fun share(files: List<Handed>, title: String?, fail: (Exception) -> Unit) =
        Work.run(
            {
                SendFile.clear(a)
                files.map { SendFile.add(a, it.name, it.read()) }
            },
            fail,
        ) { l ->
            if (a.isDestroyed || l.isEmpty()) return@run
            val i =
                if (l.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, l[0])
                else
                    Intent(Intent.ACTION_SEND_MULTIPLE)
                        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(l))
            i.setType(files[0].type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            i.clipData =
                ClipData.newRawUri("", l[0]).apply {
                    l.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
            a.startActivity(Intent.createChooser(i, title))
        }

    /** Opens or shares a local file with another app. */
    fun file(f: File, share: Boolean) {
        val u = PhoneFiles.uri(a, f)
        val type = PhoneFiles.type(f)
        val i =
            if (share) Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u)
            else Intent(Intent.ACTION_VIEW).setDataAndType(u, type)
        i.clipData = ClipData.newRawUri("", u)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            a.startActivity(Intent.createChooser(i, f.name))
        } catch (_: ActivityNotFoundException) {
            a.toast(say(Res.string.lib_no_app))
        }
    }

    fun shortcut(b: Book) {
        val m = a.getSystemService(ShortcutManager::class.java)
        if (!m.isRequestPinShortcutSupported) return a.toast(say(Res.string.no_shortcuts))
        val i =
            Intent(a, ReaderActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .putExtra("book", b.id)
        val words = TextMeasurer(createFontFamilyResolver(a), Density(1f), LayoutDirection.Ltr)
        Work.run({ coverPicture(a, b, words).asAndroidBitmap() }) { pic ->
            val s = minOf(pic.width, pic.height)
            val square = Bitmap.createBitmap(pic, (pic.width - s) / 2, 0, s, s)
            m.requestPinShortcut(
                ShortcutInfo.Builder(a, "book-${b.id}")
                    .setShortLabel(b.title.take(40))
                    .setLongLabel(b.title.take(80))
                    .setIcon(Icon.createWithBitmap(square))
                    .setIntent(i)
                    .build(),
                null,
            )
        }
    }

    fun allowFiles() {
        // No result callback needed: the screen checks again when resumed.
        if (Build.VERSION.SDK_INT < 30) {
            a.requestPermissions(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ),
                2,
            )
            return
        }
        // This app's settings page; some devices only have the list of all apps.
        if (
            !page(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, own = true) &&
                !page(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
        )
            a.toast(say(Res.string.lib_no_allow_page))
    }

    /** Opens a page of Android's settings, about this app if [own]. False if there is none. */
    fun page(action: String, own: Boolean = false): Boolean =
        try {
            a.startActivity(
                Intent(action).apply { if (own) data = Uri.parse("package:${a.packageName}") }
            )
            true
        } catch (_: ActivityNotFoundException) {
            false
        }

    private val silent
        get() =
            Build.VERSION.SDK_INT >= 33 &&
                a.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED

    private val limited
        get() =
            !a.getSystemService(PowerManager::class.java)
                .isIgnoringBatteryOptimizations(a.packageName)

    val mayBeStopped
        get() = silent || limited

    /** Without this permission a download still runs, but unseen. Android asks at most twice. */
    fun mayTell() {
        if (silent) a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
    }

    private var after: (() -> Unit)? = null

    /** Two questions of Android, one after the other. */
    fun runOn(done: () -> Unit) {
        after = done
        if (silent) a.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), RUN_ON)
        else answered(RUN_ON)
    }

    /** Android's question [code] was answered, in either way. */
    @SuppressLint("BatteryLife")
    fun answered(code: Int) {
        if (code == RUN_ON && limited)
            try {
                @Suppress("DEPRECATION")
                a.startActivityForResult(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:${a.packageName}"),
                    ),
                    RUN_ON_BATTERY,
                )
                return
            } catch (_: ActivityNotFoundException) {}
        if (code == RUN_ON || code == RUN_ON_BATTERY) {
            after?.invoke()
            after = null
        }
    }

    private companion object {
        const val RUN_ON = 11
        const val RUN_ON_BATTERY = 12
    }
}
