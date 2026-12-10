package cc.joycreator.joybrush.android.library

import com.fadcam.joyfolder.FileJoyFs
import com.fadcam.joyfolder.JoyFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** W1-P036: colour sets from Supplies/Palettes and from installed Joy packs, for JoyBrush's colour wheel. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SuppliesPalettesTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun own(file: String, text: String) {
        val d = java.io.File(tmp.root, "Supplies/Palettes"); d.mkdirs()
        java.io.File(d, file).writeText(text)
    }

    private fun pack(pack: String, file: String, text: String, socket: String = "palette") {
        val d = java.io.File(tmp.root, "Supplies/Packs/$pack"); d.mkdirs()
        java.io.File(d, "joypack.json").writeText(
            "{\"id\":\"${pack.lowercase().replace(' ', '-')}\",\"name\":\"$pack\",\"contents\":[{\"socket\":\"$socket\",\"file\":\"palettes/$file\"}]}")
        java.io.File(d, "palettes").mkdirs()
        java.io.File(d, "palettes/$file").writeText(text)
    }

    @Test fun ownPalettesComeFirstInNameOrderThenPacksUnderTheirPacksName() {
        own("Zebra.palette.json", "{\"colours\":[\"#000\",\"#fff\"]}")
        own("Autumn.palette.json", "{\"name\":\"Autumn leaves\",\"colours\":[\"#B5442A\",{\"hex\":\"E0A040\"}]}")
        pack("Sea pack", "Shallows.palette.json", "{\"colors\":[\"#2080A0\"]}")
        val got = SuppliesPalettes.load(JoyFolder.open(FileJoyFs(tmp.root)))
        assertEquals(listOf("Autumn leaves", "Zebra", "Shallows"), got.map { it.name })
        assertEquals(listOf(null, null, "Sea pack"), got.map { it.from })
        assertEquals(listOf(0xFFB5442A.toInt(), 0xFFE0A040.toInt()), got[0].colours)
        assertEquals(listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), got[1].colours)
    }

    @Test fun brokenEmptyAndForeignFilesAreSkippedNotFatal() {
        own("Good.palette.json", "{\"colours\":[\"#123456\"]}")
        own("Broken.palette.json", "{ not json")
        own("Empty.palette.json", "{\"colours\":[\"nonsense\", 5]}")
        own("notes.txt", "hello")
        pack("Fonts only", "Tube.palette.json", "{\"colours\":[\"#111\"]}", socket = "font")
        val got = SuppliesPalettes.load(JoyFolder.open(FileJoyFs(tmp.root)))
        assertEquals(listOf("Good"), got.map { it.name })
    }

    @Test fun readingAFolderWithNoPalettesCreatesNothing() {
        assertTrue(SuppliesPalettes.load(JoyFolder.open(FileJoyFs(tmp.root))).isEmpty())
        assertTrue(!java.io.File(tmp.root, "Supplies").exists())
    }

    @Test fun coloursAreOpaqueAndAHugeFileIsCut() {
        assertEquals(0xFF112233.toInt(), SuppliesPalettes.colour("#80112233"))
        assertEquals(0xFFAABBCC.toInt(), SuppliesPalettes.colour("abc"))
        assertNull(SuppliesPalettes.colour("#12345"))
        assertNull(SuppliesPalettes.colour("#GGGGGG"))
        val many = (0 until 100).joinToString(",") { "\"#%06x\"".format(it) }
        val (_, colours) = SuppliesPalettes.parse("{\"colours\":[$many]}", "Big")!!
        assertEquals(SuppliesPalettes.MAX_COLOURS, colours.size)
    }
}
