package cc.joycreator.joybrush.androidkit.brush

import cc.joycreator.joybrush.androidkit.BrushFileImport
import cc.joycreator.joybrush.core.brush.imports.ImportNotes
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** BRA-1: whole brush sets, as someone arriving brings them, through the door the app uses, and the sentence they read. */
class ArrivingSetsTest {
    private fun file(name: String) = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "joybrush/core/src/jvmTest/resources/arrivals/$name") }.first { it.exists() }.readBytes()
    private fun bring(name: String) = BrushFileImport.run(name, file(name))

    @Test fun aSetSaysHowManyCameAndWhatStayedBehind() {
        assertEquals("Added 10 brushes from \"Photoshop set\". 2 of them will paint a little differently: no wet edges, no second tip.",
            bring("Photoshop set.abr").sentence)
        assertEquals("Added 2 brushes from \"Photoshop old\".", bring("Photoshop old.abr").sentence)
        assertTrue(bring("Procreate set.brushset").sentence.startsWith("Added 7 brushes from \"Procreate set\". 2 of them will paint a little differently: no grain."))
        assertTrue(bring("Krita set.bundle").sentence.startsWith("Added 11 brushes from \"Krita set\"."))
    }

    /** Shops send a zip of sets: it was tried as one Krita bundle and refused. */
    @Test fun aZipOfSetsBringsEveryOneUnderItsOwnName() {
        val r = bring("All sets.zip")
        assertEquals(28, r.brushes.size, r.sentence)
        assertEquals(setOf("Photoshop set", "Arrivals", "Krita set"), r.brushes.map { ImportNotes.setOf(it.preset) }.toSet())
    }

    /** A download that stopped half way says so in plain words, never a crash, and never brings in half a brush. */
    @Test fun aCutOffFileIsSaidPlainly() {
        val r = bring("Broken set.abr")
        assertEquals("None of the brushes in \"Broken set\" could come across. Nothing was added. The file may be damaged or only half downloaded.", r.sentence)
        for (name in listOf("Photoshop set.abr", "Photoshop old.abr", "Procreate set.brushset", "Krita set.bundle", "All sets.zip")) {
            val whole = file(name)
            for (part in 1..9) {
                val said = BrushFileImport.run(name, whole.copyOf(whole.size * part / 10))
                assertTrue(said.sentence.isNotBlank(), "$name at $part tenths")
            }
        }
    }

    /** The two refusals a person meets most: no name of a class or an engine, but why. */
    @Test fun whatCannotComeSaysWhy() {
        val r = BrushFileImport.describe("Set", bring("Photoshop old.abr").brushes, listOf("Fan", "Pencil"),
            listOf("Fan: a bristle tip (dBrush) is a strand simulation", "Pencil: an erodible tip (dTips) wears down"))
        assertEquals("Added 2 brushes from \"Set\". 2 could not come across: Fan, Pencil. " +
            "JoyBrush has no match for Photoshop's bristle and wearing-down tips.", r.sentence)
    }

    @Test fun theSameSetTwiceGivesTheSameBrushes() {
        val one = bring("Photoshop set.abr").brushes.map { it.preset.copy(id = "") }
        val two = bring("Photoshop set (1).abr").brushes.map { it.preset.copy(id = "") }
        assertEquals(one, two)
    }

    @Test fun aBigSetIsTakenWhereThePhoneHasTheMemory() {
        val mb = 1024L * 1024
        assertEquals(32 * mb, BrushFileImport.capFor(128 * mb))
        assertEquals(51 * mb, BrushFileImport.capFor(256 * mb) / mb * mb)
        assertEquals(64 * mb, BrushFileImport.capFor(512 * mb))
        assertEquals("That file is too big to bring in on this phone. A brush set can be up to 32 MB.", BrushFileImport.tooBig(32 * mb))
    }

    // ---- BIM-h: files with the wrong name, nothing in them, or too much ----------------------------------------------

    private fun zip(vararg inside: Pair<String, ByteArray>): ByteArray = java.io.ByteArrayOutputStream().also { o ->
        java.util.zip.ZipOutputStream(o).use { z -> for ((n, b) in inside) { z.putNextEntry(java.util.zip.ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray()

    /** Phones and shops rename files: what is inside decides when the name turns out wrong. */
    @Test fun aSetWithTheWrongEndingStillComesIn() {
        val real = mapOf("Photoshop set.abr" to 10, "Procreate set.brushset" to 7, "Krita set.bundle" to 11, "All sets.zip" to 28)
        val wrong = ArrayList<String>()
        for ((name, n) in real) for (end in listOf("abr", "brush", "brushset", "bundle", "kpp", "myb", "zip", "bin", "txt", "ABR.download")) {
            val r = BrushFileImport.run("My set.$end", file(name))
            if (r.brushes.size != n) wrong += "$name as .$end: ${r.brushes.size} of $n, ${r.sentence}"
        }
        for ((name, n) in real) BrushFileImport.run(null, file(name)).let { if (it.brushes.size != n) wrong += "$name with no name: ${it.sentence}" }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test fun anEmptyFileIsCalledEmpty() {
        for (name in listOf("Inks.abr", "Inks.brushset", "Inks.zip", "Inks", "Inks.myb")) {
            val r = BrushFileImport.run(name, ByteArray(0))
            assertEquals("\"Inks\" is an empty file, so there are no brushes in it. Download it again, then bring it in.", r.sentence, name)
        }
    }

    @Test fun aPackedFileThatCannotBeOpenedSaysToUnpackItFirst() {
        for ((end, head) in listOf("rar" to byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 7, 0), "7z" to byteArrayOf(0x37, 0x7A, 0xBC.toByte(), 0xAF.toByte(), 0x27, 0x1C)))
            assertEquals("\"Inks\" is a packed .$end file. Unpack it in a files app first, then bring in the brushes inside it.",
                BrushFileImport.run("Inks.$end", head + ByteArray(40)).sentence)
    }

    /** A folder of Krita presets or old sets is easily over a hundred files: after 64 the rest was left out without a word. */
    @Test fun aZipOfManyFilesLeavesNoneOutInSilence() {
        val old = file("Photoshop old.abr")
        val r = BrushFileImport.run("Many.zip", zip(*(1..150).map { "sets/Set $it.abr" to old }.toTypedArray()))
        assertEquals(300, r.brushes.size, r.sentence)
        assertEquals(150, r.brushes.map { ImportNotes.setOf(it.preset) }.toSet().size)
    }

    @Test fun oneBadSetInAZipDoesNotTakeTheOthersAlong() {
        val r = BrushFileImport.run("Mix.zip", zip("Good.abr" to file("Photoshop old.abr"), "Empty.abr" to ByteArray(0),
            "Junk.brushset" to ByteArray(300) { 7 }, "readme.txt" to "hello".encodeToByteArray(), "__MACOSX/._Good.abr" to ByteArray(90)))
        assertEquals("Added 2 brushes from \"Mix\". 2 could not come across: Empty.abr, Junk.brushset.", r.sentence)
    }

    /** A web page saved under the brush's name is what a shop's sign-in gives. */
    @Test fun aWebPageOrAPictureUnderABrushNameIsRefusedPlainly() {
        for (b in listOf("<!DOCTYPE html><html>".encodeToByteArray(), byteArrayOf(-1, -40, -1, -32) + ByteArray(500)))
            for (end in listOf("abr", "brushset", "brush", "bundle", "kpp", "myb")) {
                val r = BrushFileImport.run("Inks.$end", b)
                assertTrue(r.brushes.isEmpty()); assertTrue(r.sentence.startsWith("None of the brushes in \"Inks\""), r.sentence)
            }
    }
}
