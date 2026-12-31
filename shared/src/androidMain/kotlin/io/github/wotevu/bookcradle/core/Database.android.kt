package io.github.wotevu.bookcradle.core

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver

/** The database in the app's own folder, with the SQLite of the device. */
fun databaseOf(context: Context) =
    Room.databaseBuilder<CradleDatabase>(
            context.applicationContext,
            context.getDatabasePath(Db.NAME).path,
        )
        .setDriver(AndroidSQLiteDriver())
