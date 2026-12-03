package cc.joycreator.joybrush.core.brush

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JBX-31: pencil, watercolour and oil with a mask selected paint the layer itself (one stroke), never a refusal. */
class MaskRedirectTest {
    @Test fun aMediaBrushOnASelectedMaskPaintsTheLayerAndSaysSo() {
        val note = assertNotNull(BrushRules.maskRedirectNote(ENGINE_MEDIA, editingMask = true, layerHasMask = true))
        assertTrue("mask stays selected" in note, note)
        assertTrue("refus" !in note.lowercase() && "is painted with paint brushes" !in note, note)
    }

    @Test fun nothingToSayWhenNoMaskIsSelectedOrTheBrushIsNotMedia() {
        assertNull(BrushRules.maskRedirectNote(ENGINE_MEDIA, editingMask = false, layerHasMask = true))
        assertNull(BrushRules.maskRedirectNote(ENGINE_MEDIA, editingMask = true, layerHasMask = false))
        assertNull(BrushRules.maskRedirectNote("stamp", editingMask = true, layerHasMask = true))
    }

    @Test fun theSentenceIsTheSameEveryTime() {
        assertEquals(
            BrushRules.maskRedirectNote(ENGINE_MEDIA, true, true),
            BrushRules.maskRedirectNote(ENGINE_MEDIA, true, true))
    }
}
