package io.github.wotevu.bookcradle.core

import okio.Buffer
import okio.Path
import okio.buffer
import okio.use

/** Small dictionaries for tests. */
object MadeDictionary {
    /** In the lines of tools/dictionaries.py. */
    private const val LINES =
        """=harbor	ˈhɑɹbɚ
n	a sheltered port	The ship is in the harbor.	haven, port
v	keep in one's mind
=café
n	a small restaurant
=go	ɡoʊ
v	move away
=berry
n	a small round fruit
v	pick berries
=stop
v	come to a halt
=dark
a	without light
=carry
v	take from one place to another
=leave
v	go away
n	permission to be away
=left
a	on the side of the heart
=give up
v	stop trying
=Turkey
n	a country
=turkey
n	a large bird
=in
e	inside
=WoW
-	weight on wheels
=wow
i	what surprise says
=be
v	exist
=wa
n	a boat
=ad
n	a poster
>was	be	v
>went	go	v
>left	leave	v"""

    fun lines(): Map<String, String> {
        val files = LinkedHashMap<String, StringBuilder>()
        for (e in Regex("(?m)^(?=[=>])").split(LINES.trim())) if (e.isNotBlank())
            files
                .getOrPut(Dictionary.file(e.drop(1).takeWhile { it != '\t' && it != '\n' })) {
                    StringBuilder()
                }
                .append(e.trimEnd())
                .append('\n')
        return files.mapValues { it.value.toString() }
    }

    fun write(to: Path, files: Map<String, String> = lines()) {
        disk.createDirectories(to.parent!!)
        disk.sink(to).buffer().use { out ->
            zip(files.mapValues { it.value.encodeToByteArray() }, out)
        }
    }

    fun bytes(files: Map<String, ByteArray>) = Buffer().also { zip(files, it) }.readByteArray()

    private fun zip(files: Map<String, ByteArray>, out: okio.BufferedSink) {
        val z = ZipOut(out)
        for ((n, t) in files) z.put(n, t)
        z.finish()
    }

    /** The three files of a dictionary in the StarDict format. */
    fun starDict(words: Map<String, String>, kinds: String? = "m"): Map<String, ByteArray> {
        val index = Buffer()
        val text = Buffer()
        for ((w, t) in words) {
            val b = t.encodeToByteArray()
            index.writeUtf8(w).writeByte(0).writeInt(text.size.toInt()).writeInt(b.size)
            text.write(b)
        }
        val said = kinds?.let { "sametypesequence=$it\n" }.orEmpty()
        return mapOf(
            "sea/sea.ifo" to
                "StarDict's dict ifo file\nversion=2.4.2\nbookname=Sea words\nwordcount=${words.size}\n$said"
                    .encodeToByteArray(),
            "sea/sea.idx" to index.readByteArray(),
            "sea/sea.dict" to text.readByteArray(),
        )
    }
}
