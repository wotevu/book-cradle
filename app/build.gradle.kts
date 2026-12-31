plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.wotevu.bookcradle"
    // The newest Android kit to build against; which Android versions the app runs on is minSdk and
    // targetSdk below.
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "io.github.wotevu.cradle"
        minSdk = 29
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        // Where to download dictionaries from, for trying out new ones: "dictionaries=https://.../"
        // in your own gradle.properties. Empty: the address in Dictionaries.kt.
        val from = providers.gradleProperty("dictionaries").getOrElse("")
        buildConfigField("String", "DICTIONARIES", "\"$from\"")
    }
    buildTypes {
        release {
            // Leaves out what the app never calls of its libraries: 7 MB instead of 53.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "release.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        buildConfig = true
        compose = true
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "2g"
                // One test worker at a time, because each needs up to 2 GB. A larger computer can take
                // more: put "forks=6" into its own gradle.properties.
                it.maxParallelForks =
                    providers.gradleProperty("forks").map(String::toInt).getOrElse(1)
                // These draw every screen to be looked at, which takes most of the time. They are
                // only needed when something is meant to look different.
                if (providers.gradleProperty("pictures").orNull == "no")
                    it.filter.excludeTestsMatching("*PicturesTest")
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("bookcradle.pictures", rootProject.file("build/pictures").path)
            }
        }
    }
    lint { abortOnError = false }
}

dependencies {
    implementation(project(":shared"))
    // The frame of the app is built from Google's own parts, the same ones most Android apps use.
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-ktx:1.13.1")
    // The screens. One list of versions (the "BOM") keeps these parts fitting each other.
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("io.coil-kt.coil3:coil-compose:3.7.0")
    // Moving between those screens, and state that outlives a turn of the phone.
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    testImplementation(platform("androidx.compose:compose-bom:2026.12.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // Talking to the server, and pictures of covers.
    implementation("io.coil-kt.coil3:coil:3.7.0")
    implementation("io.coil-kt.coil3:coil-network-ktor3:3.7.0")
    // Downloads go on when the app is closed.
    implementation("androidx.work:work-runtime:2.12.0")
    testImplementation("androidx.work:work-testing:2.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.11.0")
    testImplementation("com.squareup.okhttp3:mockwebserver3:5.5.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16")
}
