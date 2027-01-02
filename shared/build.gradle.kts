import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
    id("com.google.devtools.ksp")
    id("androidx.room3")
}

// Everything that does not depend on one system. `commonMain` holds the code; the other source sets
// hold only what each system does in its own way.
kotlin {
    android {
        namespace = "io.github.wotevu.bookcradle.shared"
        compileSdk { version = release(37) { minorApiLevel = 2 } }
        minSdk = 29
        androidResources { enable = true }
    }
    // Windows, Linux and Mac.
    jvm("desktop")
    iosArm64()
    iosSimulatorArm64()
    @OptIn(ExperimentalWasmDsl::class) wasmJs { browser() }

    jvmToolchain(21)

    applyDefaultHierarchyTemplate()

    sourceSets {
        // Desktop, iOS and web draw with Skia, Android does not.
        val skikoMain = create("skikoMain") { dependsOn(commonMain.get()) }
        getByName("desktopMain").dependsOn(skikoMain)
        iosMain.get().dependsOn(skikoMain)
        wasmJsMain.get().dependsOn(skikoMain)
        // Android and desktop run Java.
        val javaMain = create("javaMain") { dependsOn(commonMain.get()) }
        androidMain.get().dependsOn(javaMain)
        getByName("desktopMain").dependsOn(javaMain)

        commonMain.dependencies {
            api("org.jetbrains.compose.runtime:runtime:1.13.0")
            api("org.jetbrains.compose.foundation:foundation:1.13.0")
            api("org.jetbrains.compose.material3:material3:1.13.0")
            api("org.jetbrains.compose.ui:ui:1.13.0")
            api("org.jetbrains.compose.components:components-resources:1.13.0")
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            // Dates are part of what screens and tables hand to each other.
            api("org.jetbrains.kotlinx:kotlinx-datetime:0.9.1")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
            // Small settings, kept in the way each system does.
            api("com.russhwolf:multiplatform-settings:1.3.0")
            // The server, and files.
            api("io.ktor:ktor-client-core:3.6.3")
            api("com.squareup.okio:okio:3.19.0")
            // The screens: moving between them, and state that outlives a turn of the device.
            api("org.jetbrains.androidx.navigation:navigation-compose:2.10.0")
            api("org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
            api("org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
            // Pictures of covers.
            api("io.coil-kt.coil3:coil-compose:3.7.0")
            implementation("io.coil-kt.coil3:coil-network-ktor3:3.7.0")
            // What is kept on the device. Everything goes through one database.
            api("androidx.room3:room3-runtime:3.0.3")
            implementation("org.jetbrains.kotlinx:atomicfu:0.33.0")
            // Pages of HTML as a browser understands them, and Markdown, for books that are no EPUB.
            implementation("com.fleeksoft.ksoup:ksoup:0.2.6")
            implementation("org.jetbrains:markdown:0.7.18")
        }
        androidMain.dependencies {
            implementation("io.ktor:ktor-client-okhttp:3.6.3")
            implementation("androidx.sqlite:sqlite-framework:2.7.1")
        }
        getByName("desktopMain").dependencies {
            implementation("io.ktor:ktor-client-okhttp:3.6.3")
            implementation("androidx.sqlite:sqlite-bundled:2.7.1")
            // The screen thread of a computer.
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.11.0")
        }
        iosMain.dependencies {
            implementation("io.ktor:ktor-client-darwin:3.6.3")
            implementation("androidx.sqlite:sqlite-bundled:2.7.1")
        }
        wasmJsMain.dependencies {
            implementation("io.ktor:ktor-client-js:3.6.3")
            implementation("androidx.sqlite:sqlite-web:2.7.1")
            implementation("com.squareup.okio:okio-fakefilesystem:3.19.0")
        }
        commonTest.dependencies { implementation(kotlin("test")) }
        getByName("desktopTest").dependencies {
            // Drawing needs the part of Compose that is made for the system the tests run on.
            implementation(compose.desktop.currentOs)
            implementation("com.squareup.okio:okio-fakefilesystem:3.19.0")
            // Finds what is on the screen by its words.
            implementation("org.jetbrains.compose.ui:ui-test:1.13.0")
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "io.github.wotevu.bookcradle.res"
}

// Each version of the database is written down here, so that a later one can be checked against it.
room3 { schemaDirectory("$projectDir/schemas") }

dependencies {
    for (target in listOf("Android", "Desktop", "IosArm64", "IosSimulatorArm64", "WasmJs")) add(
        "ksp$target",
        "androidx.room3:room3-compiler:3.0.3",
    )
}

// This task of Compose only adds files: what was deleted here would stay in the app.
tasks
    .matching { it.name.startsWith("copy") && it.name.endsWith("ComposeResourcesToAndroidAssets") }
    .configureEach { doFirst { outputs.files.forEach { it.deleteRecursively() } } }
