package cc.joycreator.joybrush.core.render

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DOC_VERSION
import cc.joycreator.joybrush.core.doc.DocJson
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerContentClone
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.MASK_HIDES_DOC_VERSION
import cc.joycreator.joybrush.core.doc.NEWEST_DOC_VERSION
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.layers.LayerStack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** JB-maskselect: a mask made from a selection hides wherever it has no tile, and only a drawing with one is a version 19 file. */
class MaskHidesTest {
    private fun tile(r: Int, g: Int, b: Int, a: Int) = ByteArray(RegionRenderer.TILE_BYTES) { i ->
        when (i % 4) { 0 -> r; 1 -> g; 2 -> b; else -> a }.toByte()
    }

    private fun layer(id: String, mask: Boolean = false, hides: Boolean = false, clip: Boolean = false) = Layer(
        id = id, name = id, kind = LayerKind.PAINT, cels = listOf(Cel("c", listOf("0_0", "1_0"))),
        mask = if (mask) Cel(LayerMask.MASK_CEL, listOf("0_0")) else null, clip = clip, maskHides = hides)

    private fun doc(version: Int, vararg layers: Layer) = JbDocument(id = "d", name = "d", version = version,
        boards = listOf(Board("b", "B", BoardKind.CANVAS, RectPx(0, 0, 512, 256))), layers = layers.toList(), activeLayerId = layers[0].id)

    /** How much shows of a page of blue on layer [of]: inside the one tile the mask has (all white), and beside it. */
    private fun shows(d: JbDocument, of: String): Pair<Float, Float> {
        fun at(x: Int) = RegionRenderer.renderPremultiplied(d, TileSource { l, c, tx, _ ->
            if (c == LayerMask.MASK_CEL) (if (tx == 0) tile(255, 255, 255, 255) else null)
            else if (l == of) tile(0, 0, 255, 255) else tile(255, 0, 0, 255)
        }, RectPx(x, 10, 1, 1), null, null)[2]
        return at(10) to at(300)
    }

    @Test
    fun whereItHasNoTileItHidesTheLayer() {
        assertEquals(1f to 1f, shows(doc(18, layer("a", mask = true)), "a"), "a mask as it always was")
        assertEquals(1f to 0f, shows(doc(19, layer("a", mask = true, hides = true)), "a"))
    }

    @Test
    fun andWhatIsClippedToTheLayer() {
        assertEquals(1f to 1f, shows(doc(18, layer("base", mask = true), layer("top", clip = true)), "top"))
        assertEquals(1f to 0f, shows(doc(19, layer("base", mask = true, hides = true), layer("top", clip = true)), "top"))
    }

    @Test
    fun onlyADrawingWithOneIsAVersion19File() {
        val marked = listOf(layer("a", mask = true, hides = true)); val plain = listOf(layer("a", mask = true))
        assertEquals(19, DocOps.versionForWords(DOC_VERSION, marked))
        assertEquals(DOC_VERSION, DocOps.versionForWords(DOC_VERSION, plain))
        assertEquals(DOC_VERSION, DocOps.versionForWords(19, plain), "the mask deleted: an older app opens it again")
        assertEquals(12, DocOps.versionForWords(12, plain), "an old file stays as old as it is")
        var n = 0
        assertEquals(18, DocOps.newDocument("d", "d", 10, 10) { "${n++}" }.version, "a new drawing")
    }

    @Test
    fun theMarkIsWrittenOnlyWhenItIsOnAndReadBack() {
        assertFalse(DocJson.encode(doc(18, layer("a", mask = true))).contains("maskHides"))
        val d = doc(19, layer("a", mask = true, hides = true))
        assertTrue(DocOps.validate(d).isEmpty(), DocOps.validate(d).toString())
        assertEquals(d, DocJson.decode(DocJson.encode(d)))
    }

    @Test
    fun aMarkWithoutAMaskOrInAnOlderFileIsRefused() {
        assertEquals(listOf("layer \"a\" has a mask that hides, which needs document version $MASK_HIDES_DOC_VERSION"),
            DocOps.validate(doc(18, layer("a", mask = true, hides = true))))
        assertEquals(listOf("layer \"a\" says its mask hides, and it has no mask"), DocOps.validate(doc(19, layer("a", hides = true))))
        assertTrue(DocOps.validate(doc(19, layer("a", mask = true))).isEmpty(), "a 19 without the mark still opens")
        assertEquals(1, DocOps.validate(doc(NEWEST_DOC_VERSION + 1, layer("a"))).size, "the next one is from a newer app")
    }

    @Test
    fun aCopyOfTheLayerHidesToo() {
        var n = 0
        assertTrue(LayerContentClone.plan(layer("a", mask = true, hides = true), "b", "b") { "new${n++}" }.layer.maskHides)
    }

    @Test
    fun theStackCarriesItAndForgetsItWithTheMask() {
        val s = LayerStack.single("a", "a")
        val made = s.withMask("a", true, hides = true)
        assertTrue(made["a"]!!.maskHides)
        assertFalse(made.withMask("a", false)["a"]!!.maskHides)
        assertFalse(s.withMask("a", true)["a"]!!.maskHides)
        // The same step made on a stack that was renamed meanwhile, as a slow phone does it.
        val (from, to) = s.rename("a", "Hair").replay(s, made)!!
        assertEquals(false to true, from["a"]!!.maskHides to to["a"]!!.maskHides)
        assertEquals("Hair", to["a"]!!.name)
    }

    /** A drawing without such a mask, as the app before this change wrote it (joy-creator of 23 December): byte for byte the same. */
    @Test
    fun aDrawingWithoutOneIsWrittenAsBefore() {
        assertEquals(BEFORE, DocJson.encode(DocJson.decode(BEFORE)))
        assertEquals(18, DocOps.versionForWords(18, DocJson.decode(BEFORE).layers))
    }

    private companion object {
        val BEFORE = """{
  "format": "joybrush.document",
  "version": 18,
  "id": "d",
  "name": "Hen",
  "paper": {
    "color": "#FFFFFF",
    "textureId": null,
    "textureScale": 1.0,
    "includeInExport": false,
    "lookId": null,
    "tint": null,
    "show": 1.0,
    "bite": 1.0,
    "light": null,
    "screenTransparent": false
  },
  "boards": [
    {
      "id": "b",
      "name": "B",
      "kind": "CANVAS",
      "rect": {
        "x": 0,
        "y": 0,
        "w": 512,
        "h": 256
      },
      "clipToBoard": false,
      "fps": 12.0,
      "frames": [],
      "grid": null,
      "tiled": false,
      "currentFrameId": null,
      "locked": false
    }
  ],
  "layers": [
    {
      "id": "a",
      "name": "Ink",
      "kind": "PAINT",
      "visible": true,
      "locked": false,
      "opacity": 0.5,
      "blend": "NORMAL",
      "animatedIn": null,
      "cels": [
        {
          "id": "c",
          "tiles": [
            "0_0",
            "1_0"
          ],
          "strokesFile": null,
          "floatTiles": []
        }
      ],
      "frameCel": {},
      "mask": {
        "id": "mask",
        "tiles": [
          "0_0"
        ],
        "strokesFile": null,
        "floatTiles": []
      },
      "clip": false,
      "sharedCelId": null,
      "regions": []
    },
    {
      "id": "t",
      "name": "Shade",
      "kind": "PAINT",
      "visible": true,
      "locked": true,
      "opacity": 1.0,
      "blend": "NORMAL",
      "animatedIn": null,
      "cels": [
        {
          "id": "c2",
          "tiles": [
            "0_0"
          ],
          "strokesFile": null,
          "floatTiles": []
        }
      ],
      "frameCel": {},
      "mask": null,
      "clip": true,
      "sharedCelId": null,
      "regions": []
    }
  ],
  "activeLayerId": "a",
  "activeBoardId": null
}"""
    }
}