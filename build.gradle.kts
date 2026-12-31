plugins {
    id("com.android.application") version "9.5.0" apply false
    // The Android plugin brings its own Kotlin; this line only says which version of it, so that it
    // can read today's libraries.
    id("org.jetbrains.kotlin.android") version "2.5.0" apply false
    // Writes the database code at build time.
    // Screens written in Compose, Google's present way to build them; the same code can later run
    // on other devices.
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
    id("com.google.devtools.ksp") version "2.3.16" apply false
    id("androidx.room3") version "3.0.3" apply false
    // The shared code: one module for all systems.
    id("org.jetbrains.kotlin.multiplatform") version "2.5.0" apply false
    id("org.jetbrains.kotlin.jvm") version "2.5.0" apply false
    id("com.android.kotlin.multiplatform.library") version "9.5.0" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
}
