package cc.joycreator.joybrush.androidkit.gl

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** JB-maskaids: when a mask is helped along, and which layer. What it looks like is the emulator's (JoyBrushWalkMaskAidsTest). */
class MaskAidTest {
    @Test
    fun onlyWhileTheBrushIsOnTheMaskAndOnlyWhatIsTicked() {
        assertNull(MaskAid.of(onMask = false, layerId = "a", outline = true, faint = true, linePx = 2f))
        assertNull(MaskAid.of(onMask = true, layerId = "a", outline = false, faint = false, linePx = 2f))
        val line = assertNotNull(MaskAid.of(onMask = true, layerId = "a", outline = true, faint = false, linePx = 2f))
        assertTrue(line.outline)
        assertEquals(0f, line.least("a"), "the hidden part is not asked for")
    }

    @Test
    fun theHiddenPartOfThatLayerAloneShowsAThird() {
        val aid = assertNotNull(MaskAid.of(onMask = true, layerId = "a", outline = false, faint = true, linePx = 2f))
        assertEquals(1f / 3f, aid.least("a"))
        assertEquals(0f, aid.least("b"), "another layer's mask hides as it does")
    }

    @Test
    fun theSharedShaderHidesAllItCanUnlessItIsTold() {
        val shaders = ShaderLibrary()
        assertTrue(shaders.source("jb_composite.frag").contains("max(texture(u_mask, v_uv).r, u_maskFaint)"))
        assertTrue(shaders.source("jb_mask_outline.frag").startsWith("#version 300 es"))
    }
}