package cc.joycreator.joybrush.android.library

import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** CLR-a: a colour set made, changed, renamed and deleted in the app, each with one way back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PaletteEditsTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var jf: JoyFolder

    private val red = 0xFFAA0000.toInt()
    private val blue = 0xFF0000BB.toInt()
    private val green = 0xFF00CC00.toInt()

    @Before fun open() { jf = JoyFolder.open(FileJoyFs(tmp.root)) }

    private fun sets() = SuppliesPalettes.load(jf).map { it.name to it.colours }

    @Test fun aNewSetIsReadBackAndUndoTakesItAway() {
        val made = PaletteEdits.create(jf, "Autumn", listOf(red))
        assertEquals(listOf("Autumn" to listOf(red)), sets())
        made.undo()
        assertEquals(emptyList<Any>(), sets())
    }

    @Test fun aSecondSetNeverWritesOverTheFirst() {
        PaletteEdits.create(jf, "Autumn", listOf(red))
        PaletteEdits.create(jf, "Autumn", listOf(blue))
        assertEquals(listOf("Autumn" to listOf(red), "Autumn (2)" to listOf(blue)), sets().sortedBy { it.first })
    }

    @Test fun addingAndRemovingAColourEachUndo() {
        val rel = PaletteEdits.create(jf, "A", listOf(red)).rel!!
        val added = PaletteEdits.add(jf, rel, blue)!!
        assertEquals(listOf(red, blue), sets().single().second)
        assertNull("already there", PaletteEdits.add(jf, rel, blue))
        val removed = PaletteEdits.remove(jf, rel, 0)!!
        assertEquals(listOf(blue), sets().single().second)
        removed.undo()
        assertEquals(listOf(red, blue), sets().single().second)
        added.undo()
        assertEquals(listOf(red), sets().single().second)
    }

    @Test fun aHandTypedEntryNobodyCanReadIsLeftAloneAndCountsAsNoColour() {
        java.io.File(tmp.root, "Supplies/Palettes").mkdirs()
        val file = java.io.File(tmp.root, "Supplies/Palettes/Hand.palette.json")
        file.writeText("""{"name":"Hand","note":"mine","colors":["oops","#AA0000","#0000BB"]}""")
        PaletteEdits.remove(jf, "Supplies/Palettes/Hand.palette.json", 1)!!
        assertEquals(listOf(red), sets().single().second)
        assertEquals(true, file.readText().contains("oops") && file.readText().contains("mine"))
    }

    @Test fun theLastColourTakesTheSetAndUndoBringsBothBack() {
        val rel = PaletteEdits.create(jf, "One", listOf(red)).rel!!
        val gone = PaletteEdits.remove(jf, rel, 0)!!
        assertNull(gone.rel)
        assertEquals(emptyList<Any>(), sets())
        gone.undo()
        assertEquals(listOf("One" to listOf(red)), sets())
    }

    @Test fun renamingKeepsTheColoursAndUndoes() {
        val rel = PaletteEdits.create(jf, "Old", listOf(red, green)).rel!!
        val renamed = PaletteEdits.rename(jf, rel, "New: name")!!
        assertEquals(listOf("New  name" to listOf(red, green)), sets())
        renamed.undo()
        assertEquals(listOf("Old" to listOf(red, green)), sets())
        assertNull(PaletteEdits.rename(jf, rel, "  "))
    }

    /** A set someone sends is brought in by Share: it lands where the colour wheel reads. */
    @Test fun aSharedSetIsFiledWithTheColourSets() {
        for (type in listOf("application/json", "application/octet-stream", null)) {
            val home = com.fadcam.joyfolder.ShareInRoute.of("Autumn.palette.json", type)
            assertEquals("PALETTE", home.name)
            val dir = jf.prepareDir(com.fadcam.joyfolder.ShareInRoute.placementOf(home), null, null,
                com.fadcam.joyfolder.ShareInRoute.kindOf(home))
            assertEquals("Supplies/Palettes", dir)
        }
    }

    @Test fun deletingGoesToTrashAndUndoes() {
        val rel = PaletteEdits.create(jf, "Gone", listOf(red)).rel!!
        val deleted = PaletteEdits.delete(jf, rel)
        assertEquals(emptyList<Any>(), sets())
        assertEquals(1, jf.trashItems().size)
        deleted.undo()
        assertEquals(listOf("Gone" to listOf(red)), sets())
    }
}
