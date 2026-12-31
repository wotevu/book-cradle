package io.github.wotevu.bookcradle

import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FirstTest {
    @Test
    fun starts() {
        assertTrue(RuntimeEnvironment.getApplication() is App)
    }
}
