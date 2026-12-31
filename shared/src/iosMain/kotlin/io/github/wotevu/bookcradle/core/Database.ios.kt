package io.github.wotevu.bookcradle.core

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver

/** The database in [folder], with an SQLite of the app's own. */
fun databaseIn(folder: String) =
    Room.databaseBuilder<CradleDatabase>("$folder/${Db.NAME}").setDriver(BundledSQLiteDriver())
