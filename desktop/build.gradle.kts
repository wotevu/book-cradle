import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

// The app for Windows, Mac and Linux: one window around the shared code.
kotlin { jvmToolchain(21) }

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
}

compose.desktop {
    application {
        mainClass = "io.github.wotevu.bookcradle.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg, TargetFormat.Deb)
            packageName = "Book Cradle"
            packageVersion = "1.0.0"
            // What the database, the network and the sign-in need of the Java runtime.
            modules("java.sql", "java.naming", "jdk.crypto.ec", "jdk.unsupported")
        }
    }
}
