package cc.joycreator.joybrush.core.text

import cc.joycreator.joybrush.core.doc.DocJson
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.TEXT_LAYER_DOC_VERSION
import cc.joycreator.joybrush.core.select.ColourAdjust
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.layers.LayerStack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * GOTO-d: a text layer keeps the words its paint was drawn from (Layer.text), saved from document version 17, never
 * written on a layer without words (an older drawing is the same file), and carried by the layer stack so undo, duplicate
 * and Flatten text speak about the same thing.
 */
class TextLayerTest {
    private var serial = 0
    private fun ids() = "text-${serial++}"
    private val plain = TextRecipe("Hello there", font = "serif", argb = 0xFFCC2200.toInt(), letterPx = 64.0, w = 300, h = 90)
    private val look = TextRecipe("Big Title", look = "neon", letterPx = 120.0, w = 640, h = 180)

    @Test fun aLayerWithoutWordsWritesNoTextKey() {
        val doc = DocOps.newDocument("drawing", "Test", 2, 1, ::ids)
        assertFalse(Regex("\"text\"\\s*:").containsMatchIn(DocJson.encode(doc)))
    }

    @Test fun wordsRoundTripOnALayer() {
        val doc = DocOps.newDocument("drawing", "Test", 2, 1, ::ids)
        val withWords = doc.copy(version = TEXT_LAYER_DOC_VERSION, layers = doc.layers.mapIndexed { i, l -> if (i == 0) l.copy(text = plain) else l })
        assertEquals(emptyList(), DocOps.validate(withWords))
        val back = DocJson.decode(DocJson.encode(withWords))
        assertEquals(withWords, back)
        assertEquals(plain, back.layers.first().text)
        val lookDoc = withWords.copy(layers = withWords.layers.map { it.copy(text = look) })
        assertEquals(lookDoc, DocJson.decode(DocJson.encode(lookDoc)), "a TextLab look round-trips too")
    }

    @Test fun anOlderVersionWithWordsIsRefusedInWords() {
        val doc = DocOps.newDocument("drawing", "Test", 2, 1, ::ids)
        val old = doc.copy(version = 16, layers = doc.layers.map { it.copy(text = plain) })
        assertTrue(DocOps.validate(old).any { "version $TEXT_LAYER_DOC_VERSION" in it }, DocOps.validate(old).toString())
    }

    @Test fun aBrokenRecipeIsRefused() {
        assertTrue(plain.problems().isEmpty())
        assertTrue(plain.copy(words = " ").problems().isNotEmpty())
        assertTrue(plain.copy(look = "neon").problems().isNotEmpty(), "both a font and a look")
        assertTrue(TextRecipe("x", letterPx = 10.0, w = 1, h = 1).problems().isNotEmpty(), "neither")
        assertTrue(plain.copy(w = 0).problems().isNotEmpty())
        assertTrue(plain.copy(letterPx = Double.NaN).problems().isNotEmpty())
    }

    /** Edge hunt 12-23: letters shrank at each change of words; now their size, turn and place are the old words'. */
    @Test fun newWordsStandAsTheOldOnesStand() {
        val at = plain.at(Homography.translate(1000.0, 500.0))
        assertEquals(64.0, at.letterPxOn(at.map()!!), 1e-9)
        // twice as wide a picture of the same letters: same middle, same size, on whole pixels
        val same = at.placeFor(at.map()!!, 601, 90, 64.0, 64.0)
        assertEquals(listOf(1.0, 0.0, 0.0, 0.0, 1.0, 500.0, 0.0, 0.0, 1.0), same.m.toList().mapIndexed { i, v -> if (i == 2) 0.0 else v })
        assertTrue(same.m[2] == 849.0 || same.m[2] == 850.0, "on whole pixels: ${same.m[2]}")
        // sized to 2.5 times, turned a quarter and flipped: the new words, drawn at their real size, are turned and flipped too
        val turned = at.moved(Homography.scale(-2.5, 2.5, Pt(1150.0, 545.0))).moved(Homography.rotate(kotlin.math.PI / 2, Pt(1150.0, 545.0)))
        assertEquals(160.0, turned.letterPxOn(turned.map()!!), 1e-6)
        val m = turned.placeFor(turned.map()!!, 1200, 220, 160.0, 160.0)
        val mid = m.apply(Pt(600.0, 110.0)); assertEquals(1150.0, mid.x, 1e-6); assertEquals(545.0, mid.y, 1e-6)
        val right = m.apply(Pt(601.0, 110.0)); assertEquals(1150.0, right.x, 1e-6); assertEquals(544.0, right.y, 1e-6)
        // letters drawn smaller than asked (a picture has a limit) are shown as big as asked
        val m2 = at.placeFor(at.map()!!, 100, 30, 32.0, 128.0)
        assertEquals(4.0, m2.m[0], 1e-9)
    }

    @Test fun wordsFromBeforeTheirPlaceWasKeptStandWhereTheirPaintIs() {
        assertEquals(Homography.translate(90.0, 185.0).m.toList(), plain.placeFrom(RectPx(100, 200, 280, 60), RectPx(10, 15, 280, 60)).m.toList())
        assertEquals(128.0, plain.letterPxOn(plain.placeFrom(RectPx(0, 0, 560, 120), RectPx(10, 15, 280, 60))), 1e-9)
    }

    @Test fun whereWordsStandIsAVersion18File() {
        val doc = DocOps.newDocument("drawing", "Test", 2, 1, ::ids)
        val placed = plain.at(Homography.translate(3.0, 4.0)).copy(wrapEm = 12.0)
        val with = doc.copy(version = 18, layers = doc.layers.map { it.copy(text = placed) })
        assertEquals(emptyList(), DocOps.validate(with))
        assertEquals(with, DocJson.decode(DocJson.encode(with)))
        assertTrue(DocOps.validate(with.copy(version = 17)).any { "version 18" in it })
        assertTrue(placed.copy(place = listOf(1.0)).problems().isNotEmpty())
    }

    @Test fun recolouredWordsKeepTheirColour() {
        val adj = ColourAdjust(120f, 1f, 1f)
        assertEquals(adj.argb(plain.argb), plain.recoloured(adj).argb)
        assertEquals(look, look.recoloured(adj), "a look has its own colours")
    }

    @Test fun theStackCarriesWordsAndForgetsThemOnFlattenText() {
        val stack = LayerStack.single()
        val with = stack.withText("layer-1", plain)
        assertEquals(plain, with["layer-1"]?.text)
        val copy = with.duplicate("layer-1", "layer-2")!!
        assertEquals(plain, copy["layer-2"]?.text, "a duplicate of a text layer is a text layer")
        assertNull(copy.withText("layer-2", null)["layer-2"]?.text)
        assertEquals(plain, copy.withText("layer-2", null)["layer-1"]?.text, "only that layer forgets")
    }
}
