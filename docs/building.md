# Building

You need JDK 21 and the Android SDK with platform 37.2. Android Studio brings both.

## Android

```sh
./gradlew assembleDebug
```

The app is then in `app/build/outputs/apk/debug`.

## Windows, macOS and Linux

```sh
./gradlew :desktop:run
```

## Tests

```sh
./gradlew testDebugUnitTest        # Android
./gradlew :shared:desktopTest      # Windows, macOS and Linux
```

No phone and no server is needed. One test process runs at a time, because each takes up to 2 GB of memory; `forks=6` in your own `gradle.properties` makes it faster. `-Ppictures=no` leaves out the tests that only draw every screen.

## How the code is organized

| Folder | What is in it |
|---|---|
| `shared` | Everything that is the same on every system: books, server, database and all screens |
| `app` | The Android app around it: windows, notifications, read aloud |
| `desktop` | The window for Windows, macOS and Linux |
| `tools` | Makes the dictionaries and the app icon |

It is written in Kotlin with Compose Multiplatform.

## Style

The code is formatted with [ktfmt](https://github.com/facebook/ktfmt), `--kotlinlang-style`.
