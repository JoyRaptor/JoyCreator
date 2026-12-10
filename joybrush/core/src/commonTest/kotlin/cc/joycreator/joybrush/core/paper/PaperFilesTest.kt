package cc.joycreator.joybrush.core.paper

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** P036 / PACK-b: papers from the person's folder and Joy packs, added after the shipped ones. */
class PaperFilesTest {
    private val shippedSurface = SurfaceEntry(id = "cold_press", name = "Cold press", file = "cold_press.png", size = 512,
        texelPx = 2f, slopeRange = 1f, hexTexels = 180f, rotatable = true)
    private val shipped = PaperCatalogue(surfaces = listOf(shippedSurface),
        looks = listOf(LookEntry(id = "white", name = "White", base = "#FFFFFF")))

    private val kraft = """{"format": "joy-paper", "version": 1, "later": "a key a newer app adds",
        "look": {"id": "kraft", "name": "Kraft", "base": "#B08A5E", "file": "kraft.jpg", "mean": "#A9845A",
                 "defaultSurface": "kraft"},
        "surface": {"id": "kraft", "name": "Kraft", "file": "kraft_height.jpg", "size": 512, "texelPx": 2,
                    "slopeRange": 1, "hexTexels": 180, "rotatable": true, "packed": false, "fluid": "kraft_fluid.png"}}"""

    @Test fun aPackPaperIsAddedWithItsOwnIdsAndPictureNames() {
        val a = assertNotNull(PaperFiles.adopt(PaperFiles.parse(kraft), "Supplies/Packs/Warm/Kraft.paper.json", shipped))
        val look = assertNotNull(a.look)
        val surface = assertNotNull(a.surface)
        assertTrue(look.id.startsWith("x") && look.id.endsWith("_kraft"), look.id)
        assertTrue(PaperFiles.isAdded(look.id) && PaperFiles.isAdded(surface.id))
        assertEquals(surface.id, look.defaultSurface)              // its own surface, renamed with it
        assertEquals("Kraft", look.name)
        assertEquals(mapOf(look.file!! to "kraft.jpg", surface.file to "kraft_height.jpg", surface.fluid!! to "kraft_fluid.png"),
            a.pictures)
        assertTrue(PaperFiles.isAdded(surface.file) && !surface.file.contains('/'))
    }

    @Test fun twoPacksWithTheSamePaperNeverMeet() {
        val one = PaperFiles.adopt(PaperFiles.parse(kraft), "Supplies/Packs/A/Kraft.paper.json", shipped)!!
        val two = PaperFiles.adopt(PaperFiles.parse(kraft), "Supplies/Packs/B/Kraft.paper.json", shipped)!!
        assertNotEquals(one.look!!.id, two.look!!.id)
        assertNotEquals(one.surface!!.file, two.surface!!.file)
        val merged = PaperFiles.merged(shipped, listOf(one, two))
        assertEquals(listOf("white", one.look!!.id, two.look!!.id), merged.looks.map { it.id })   // shipped first
        assertEquals(emptyList(), PaperCatalogues.problems(merged))
        // The same file always gets the same id, so a drawing that used it finds it next time.
        assertEquals(one.look!!.id, PaperFiles.adopt(PaperFiles.parse(kraft), "Supplies/Packs/A/Kraft.paper.json", shipped)!!.look!!.id)
    }

    @Test fun aLookMayComeWithAShippedSurface() {
        val a = PaperFiles.adopt(PaperFiles.parse("""{"look": {"id": "sand", "name": "Sand", "base": "#D9C9A3",
            "defaultSurface": "cold_press"}}"""), "Supplies/Papers/Sand.paper.json", shipped)
        assertEquals("cold_press", assertNotNull(a).look!!.defaultSurface)
        assertNull(a.surface)
        assertTrue(a.pictures.isEmpty())
    }

    @Test fun aPaperThatBreaksTheShippedRulesIsLeftOutWithTheReason() {
        val why = ArrayList<String>()
        assertNull(PaperFiles.adopt(PaperFiles.parse("""{"look": {"id": "bad", "name": "Bad", "base": "pink"}}"""),
            "Supplies/Papers/Bad.paper.json", shipped, why))
        assertEquals(1, why.size, why.toString())
        assertTrue(why[0].contains("base"), why[0])
        val path = ArrayList<String>()
        assertNull(PaperFiles.adopt(PaperFiles.parse("""{"look": {"id": "p", "name": "P", "base": "#FFFFFF",
            "file": "../secret.png", "mean": "#FFFFFF"}}"""), "Supplies/Papers/P.paper.json", shipped, path))
        assertTrue(path.single().contains("beside"), path.toString())   // pictures sit beside the file, never a path out
        val none = ArrayList<String>()
        assertNull(PaperFiles.adopt(PaperFiles.parse("{}"), "x.paper.json", shipped, none))
        assertEquals(listOf("holds neither a look nor a surface"), none)
        val later = ArrayList<String>()
        assertNull(PaperFiles.adopt(PaperFiles.parse("""{"version": 2, "look": {"id": "w", "name": "W", "base": "#FFFFFF"}}"""),
            "x.paper.json", shipped, later))
        assertEquals(listOf("not a paper this Joy Brush reads"), later)
    }

    @Test fun brokenTextIsNotAPaper() {
        assertFailsWith<Exception> { PaperFiles.parse("not json") }
    }

    @Test fun nothingAddedLeavesTheShippedCatalogueAlone() {
        assertSame(shipped, PaperFiles.merged(shipped, emptyList()))
        assertTrue(!PaperFiles.isAdded("cold_press") && !PaperFiles.isAdded("cold_press.png"))
    }

    @Test fun theStampIsTheSameEverywhere() {
        assertEquals("811c9dc5", PaperFiles.stamp(""))                  // FNV-1a's offset basis
        assertEquals(8, PaperFiles.stamp("Supplies/Packs/Warm/Kraft.paper.json").length)
    }
}
