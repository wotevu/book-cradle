package io.github.wotevu.bookcradle.core

import io.github.wotevu.bookcradle.json.JSONObject

/**
 * Every book this app can open, from the server ([Library]) or a local file ([Files]). When signed
 * out there is no server book list; downloaded and cached books ([Copies]) are still readable and
 * are used instead.
 */
object Books {
    fun find(id: Long): Book? =
        if (id < 0) Files.row(id)?.toBook()
        else Library.find(id) ?: if (Keep.known) null else Copies.row(id)?.let(::read)

    /** Most recently read first. */
    fun recent(): List<Book> =
        (Library.recent() + Files.flow.value.map { it.toBook() } + stored())
            .filter { it.lastRead > 0 }
            .sortedByDescending { it.lastRead }

    /** The book to continue reading. */
    fun last(): Book? = find(S.lastBook()) ?: recent().firstOrNull()

    /** Server books stored on the device, only while signed out. */
    fun stored(): List<Book> = if (Keep.known) emptyList() else Copies.list().map(::read)

    /**
     * The stored metadata is from the last server contact; the local reading position may be newer.
     */
    private fun read(r: CopyRow) =
        Book(JSONObject(r.json)).also { b ->
            Places.of(b.id)?.let { p ->
                if (p.time >= b.lastRead) {
                    b.percent = p.percent
                    b.lastRead = p.time
                }
            }
        }
}
