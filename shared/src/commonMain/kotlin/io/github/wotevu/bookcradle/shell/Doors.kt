package io.github.wotevu.bookcradle.shell

import io.github.wotevu.bookcradle.config.Page
import io.github.wotevu.bookcradle.core.*
import io.github.wotevu.bookcradle.core.downloadFile
import io.github.wotevu.bookcradle.formats.Kind
import io.github.wotevu.bookcradle.library.Downloads
import io.github.wotevu.bookcradle.library.LocalFiles
import io.github.wotevu.bookcradle.library.Sending
import io.github.wotevu.bookcradle.res.*
import io.github.wotevu.bookcradle.stage.Handed
import io.github.wotevu.bookcradle.stage.Stage
import okio.Buffer
import okio.Path
import okio.Path.Companion.toPath

/**
 * Navigation that leaves a screen: to a book, another shell screen or another app. Tests substitute
 * an implementation that only records the calls.
 */
interface Doors {
    fun read(book: Long, aloud: Boolean = false)

    /**
     * Book screens: overview, edit details, online search and cover choice. They are shell
     * destinations, so [io.github.wotevu.bookcradle.book.Ways] handles them.
     */
    fun findOnline(b: BookItem) {}

    fun covers(b: BookItem) {}

    fun page(book: Long) {}

    fun edit(book: Long) {}

    /** All highlights and notes of one book. */
    fun notebook(book: Long) {}

    fun sendFile(b: BookItem)

    fun shortcut(b: BookItem)

    // Only for local files.
    fun showInFiles(b: BookItem)

    fun sendToServer(b: BookItem)

    fun share(b: BookItem)

    fun deleteFile(b: BookItem)

    /** Downloads these server books. */
    fun download(books: List<Book>) {}

    /** Shares several books or local files with another app. */
    fun sendBooks(books: List<BookItem>) {}

    fun outside(file: Path, share: Boolean) {}

    fun sendFiles(files: List<Path>) {}

    /** Picks a local EPUB and uploads it to the server's inbox. */
    fun importBook() {}

    /** Opens the page of the system that grants folder access. */
    fun allowFiles() {}

    fun signIn()

    /** Main settings screen. */
    fun options()

    /** One settings page, with the row of this key scrolled into view. */
    fun settings(page: Page, line: String? = null) {}

    fun about()

    /**
     * Library destinations: search, a group of books ([io.github.wotevu.bookcradle.library.Shelf],
     * such as "series:Tales of the Harbor") and local folders.
     * [io.github.wotevu.bookcradle.shelves.ShelfDoors] handles them.
     */
    fun search() {}

    fun shelf(group: String = "all", sort: Int? = null, library: String = "") {}

    fun files() {}

    fun exit()
}

/** Indices into the shelf's sort orders. */
object Sort {
    const val ADDED = 2
    const val RECENT = 4
}

/** The doors that lead out of the shell, through the [Stage] of the system. */
class StageDoors(private val a: Stage, private val vm: ShellViewModel) : Doors {
    override fun read(book: Long, aloud: Boolean) {
        if (vm.api == null && !Opening.here(book)) vm.tell(Message(Res.string.needs_sign_in))
        else a.read(book, aloud)
    }

    /** The file of a book of the server, from this device or else from the server. */
    private fun file(b: BookItem, name: String) =
        Handed(name, (Kind.of(name) ?: Kind.EPUB).type) {
            val own = Files.row(b.id)?.path?.toPath() ?: Copies.original(b.id)
            own?.let { f -> disk.read(f) { readByteArray() } }
                ?: Buffer()
                    .also {
                        (vm.api ?: throw SignedOut()).downloadFile(b.book, b.book.fileId, it)
                    }
                    .readByteArray()
        }

    override fun sendFile(b: BookItem) {
        val here = Opening.here(b.id)
        if (vm.api == null && !here) return
        if (!here) vm.tell(Message(Res.string.fetching_file))
        a.share(listOf(file(b, b.book.fileName.ifEmpty { "book.epub" })), b.title, vm::problem)
    }

    override fun sendBooks(books: List<BookItem>) {
        if (vm.api == null) return
        vm.tell(Message(Res.string.fetching_file))
        val names = HashSet<String>()
        a.share(
            books.map { b ->
                file(
                    b,
                    b.book.fileName
                        .ifEmpty { "book.epub" }
                        .let { if (names.add(it)) it else "${b.id} $it" },
                )
            },
            fail = vm::problem,
        )
    }

    private fun path(b: BookItem) = Files.row(b.id)?.path?.toPath()

    override fun showInFiles(b: BookItem) {
        path(b)?.parent?.let { S.filesFolder.set(it.toString()) }
        files()
    }

    override fun sendToServer(b: BookItem) {
        path(b)?.let { sendFiles(listOf(it)) }
    }

    override fun share(b: BookItem) {
        path(b)?.let { a.outside(it, share = true) }
    }

    override fun deleteFile(b: BookItem) {
        val f = path(b) ?: return
        vm.closed(b)
        Work.run(
            { LocalFiles.delete(f).also { if (it) LocalFiles.discard(f) } },
            vm::problem,
        ) { gone ->
            vm.tell(Message(if (gone) Res.string.file_deleted else Res.string.file_not_deleted))
        }
    }

    override fun shortcut(b: BookItem) = a.shortcut(b.book)

    override fun download(books: List<Book>) = Downloads.start(a, books)

    override fun outside(file: Path, share: Boolean) = a.outside(file, share)

    override fun sendFiles(files: List<Path>) = Sending(a, vm.api, files, vm::problem).start()

    override fun importBook() =
        a.pick(EPUB) { f ->
            vm.tell(Message(Res.string.lib_sending, null, f.name))
            Work.run({ (vm.api ?: throw SignedOut()).addBook(f.name, f.bytes) }, vm::problem) {
                vm.tell(Message(Res.string.lib_in_inbox, null, f.name))
            }
        }

    override fun allowFiles() = a.allowFiles()

    override fun signIn() {
        a.signIn()
    }

    override fun options() {}

    override fun about() = settings(Page.ABOUT)

    override fun exit() {
        S.readerOpen.set(false)
        a.exit()
    }

    private companion object {
        const val EPUB = "application/epub+zip"
    }
}
