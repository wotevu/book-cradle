package io.github.wotevu.bookcradle

import androidx.room3.RoomDatabase
import com.russhwolf.settings.Settings
import io.github.wotevu.bookcradle.book.ManyUndo
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.notes.Notebook
import io.github.wotevu.bookcradle.res.*
import org.jetbrains.compose.resources.getString

/**
 * Opens everything the app keeps on the device, before the first screen is drawn: the lists are in
 * memory from then on. [Folders] must be set. [kept] gives a small store of settings by its name.
 */
suspend fun openApp(
    kept: (String) -> Settings,
    vault: Vault,
    database: () -> RoomDatabase.Builder<CradleDatabase>,
) {
    Crashes.open()
    S.open(kept("settings"))
    Layouts.welcome(getString(Res.string.layout_mine))
    Keep.open(kept("sign-in"), vault)
    openStores(kept, database)
    Notebook.open()
    Stops.open(kept("stops"))
}

/** The part of [openApp] that is in the database and in files. */
suspend fun openStores(
    kept: (String) -> Settings,
    database: () -> RoomDatabase.Builder<CradleDatabase>,
) {
    Db.close()
    Db.open(database)
    Rules.open()
    Places.open()
    Stats.open()
    Library.open()
    LocalMarks.open()
    Copies.open()
    Files.open()
    Dictionaries.open()
    ManyUndo.open()
}
