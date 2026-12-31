package io.github.wotevu.bookcradle

import io.github.wotevu.bookcradle.core.Dictionaries
import io.github.wotevu.bookcradle.core.Folders
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Dictionaries with the few words the made-up books are asked for. */
object MadeWords {
    private val folder
        get() = File(Folders.files.toString(), "dictionaries").apply { mkdirs() }

    private val wiktionary =
        listOf(
            """=stair	stɛɚ
n	A single step in a staircase.
n	A series of steps; a staircase.	They met on the stair.""",
            """=lantern	ˈlæn.tɚn
n	A case of translucent or transparent material made to protect a flame, or light, used to illuminate its surroundings.	The sailor hung the lantern in the rigging.	lamp, light
n	(architecture) An open structure of light material set upon a roof, to give light and air to the interior.
n	(engineering) A kind of cage inserted in a stuffing box and surrounding a piston rod.
v	To furnish with a lantern.	to lantern a lighthouse""",
            """=climb	klaɪm
v	To ascend; to rise; to go up.	Prices climbed steeply.
v	To mount; to move upwards on.	They climbed the mountain.	ascend, mount, scale
v	To practise the sport of climbing.
n	An act of climbing.	The climb up the hill took an hour.	ascent
n	The act of getting to somewhere more elevated.""",
        )
    private val wordnet =
        listOf(
            """=stairs
n	a flight of steps
n	a way of access up and down	he waited on the stairs	steps""",
            """=lantern
n	light in a transparent protective case""",
            """=climb
v	go upward with gradual or continuous progress	Did you ever climb up the hill behind your house?	climb up, mount, go up
n	an upward slope or grade	the car couldn't make it up the rise	ascent, acclivity, rise""",
        )

    private fun write(id: String, entries: List<String>) =
        ZipOutputStream(File(folder, "$id.zip").outputStream()).use { z ->
            for (e in entries) {
                z.putNextEntry(ZipEntry(e.substring(1, 4) + ".txt"))
                z.write((e + "\n").toByteArray())
            }
        }

    fun put() {
        write("wiktionary", wiktionary)
        write("wordnet", wordnet)
        Dictionaries.open()
    }

    /** One is here, one is coming, one is only offered. */
    fun coming() {
        write("wordnet", wordnet)
        RandomAccessFile(File(folder, "wiktionary.part"), "rw").use {
            it.setLength(Dictionaries.offers[0].bytes * 62 / 100)
        }
        Dictionaries.open()
    }
}
