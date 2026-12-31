pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "book-cradle"

// The code every version of the app shares, the app for Android, and the one for computers.
include(":shared", ":app", ":desktop")
