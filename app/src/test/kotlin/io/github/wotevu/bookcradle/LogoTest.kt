package io.github.wotevu.bookcradle

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Draws the launcher icon to build/pictures, for the README (docs/logo.png). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LogoTest {
    @Test
    fun logo() {
        val app = RuntimeEnvironment.getApplication()
        val b = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawRoundRect(
            0f,
            0f,
            512f,
            512f,
            112f,
            112f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = app.getColor(R.color.night) },
        )
        // A launcher shows the middle 72 of the icon's 108 units.
        app.getDrawable(R.drawable.launcher_front)!!.apply {
            setBounds(-128, -128, 640, 640)
            draw(c)
        }
        Made.save(b, "logo")
    }
}
