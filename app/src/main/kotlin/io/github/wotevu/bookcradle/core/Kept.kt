package io.github.wotevu.bookcradle.core

import android.content.Context
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings
import java.io.File
import okio.Path.Companion.toOkioPath

/** The app's own small files of settings, by [name]. */
fun Context.kept(name: String): Settings =
    SharedPreferencesSettings(getSharedPreferences(name, Context.MODE_PRIVATE))

fun Epub(file: File) = Epub(file.toOkioPath())

fun Files.book(file: File): Book = book(file.toOkioPath())

fun Files.row(file: File): FileRow? = row(file.toOkioPath())
