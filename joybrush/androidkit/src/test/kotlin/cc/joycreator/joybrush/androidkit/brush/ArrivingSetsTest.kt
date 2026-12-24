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
}
