package cc.joycreator.joybrush.core.text

import cc.joycreator.joybrush.core.doc.DocJson
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.TEXT_LAYER_DOC_VERSION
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

    @Test fun newWordsShowAsBigAsTheOldOnesAreShown() {
        assertEquals(64.0, plain.letterPxShown(90), 1e-9)
        assertEquals(128.0, plain.letterPxShown(180), 1e-9, "the box was scaled to twice the size")
        assertEquals(TextRecipe.MIN_PX, plain.letterPxShown(1), 1e-9, "never below the smallest letters")
        assertEquals(64.0, plain.letterPxShown(0), 1e-9, "no paint shown: the size it was")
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
