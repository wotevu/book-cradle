package io.github.wotevu.bookcradle.core

import androidx.room3.Room
import androidx.sqlite.driver.web.WebWorkerSQLiteDriver
import org.w3c.dom.Worker

/** The database in the browser's own storage; [worker] runs SQLite beside the page. */
fun databaseIn(worker: Worker) =
    Room.databaseBuilder<CradleDatabase>(Db.NAME).setDriver(WebWorkerSQLiteDriver(worker))
