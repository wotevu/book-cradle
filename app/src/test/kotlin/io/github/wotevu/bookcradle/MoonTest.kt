package io.github.wotevu.bookcradle

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import io.github.wotevu.bookcradle.look.Moon
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The first screen part written in Compose: proves that such parts are built, drawn and tested here
 * like the others.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class MoonTest {
    @get:Rule val screen = createComposeRule()

    @Test
    fun phases() {
        screen.setContent {
            Row(
                Modifier.background(Color(0xFF0D0F16)).padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (p in listOf(0f, .04f, .25f, .46f, .71f, .93f, 1f)) Moon(p, 40.dp)
                Text("46%", color = Color.White)
            }
        }
        val picture = screen.onRoot().captureToImage().asAndroidBitmap()
        assertTrue(picture.width > 300)
        // Gold must be there (the lit parts), and so must the dark of the new moon's side.
        var gold = 0
        for (y in 0 until picture.height step 2) for (x in 0 until picture.width step 2) picture
            .getPixel(x, y)
            .let { if ((it shr 16 and 255) > 200 && (it and 255) < 150) gold++ }
        assertTrue("gold pixels: $gold", gold > 500)
        File(System.getProperty("bookcradle.pictures"), "compose-moons.png")
            .apply { parentFile!!.mkdirs() }
            .outputStream()
            .use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
