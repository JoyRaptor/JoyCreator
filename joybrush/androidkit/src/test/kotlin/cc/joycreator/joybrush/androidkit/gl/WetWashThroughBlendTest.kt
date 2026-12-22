package cc.joycreator.joybrush.androidkit.gl

import java.io.File
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * ATL-g C4 (ledger section C): a wet watercolour wash on a layer with a blend mode, a mask or a clip was drawn plain
 * source-over on top of the stack until it dried, then jumped to the blended look when printed. The composited path now
 * stamps the wash into stand-in copies of the layer's tiles (the same drawOverlay a print uses, at opacity 1) and those go
 * through jb_composite.frag like the layer's own tiles: blend mode, mask, clip base and layer opacity, as the print will.
 * The device proof is a Note 9 picture (a Multiply layer under a wet wash); these are the GL-free parts.
 */
class WetWashThroughBlendTest {
    private fun src(rel: String): String {
        var d: File? = File(".").absoluteFile
        while (d != null && !File(d, "joybrush").isDirectory) d = d.parentFile
        return File(d ?: error("no joybrush folder above ${File(".").absolutePath}"), rel).readText().replace("\r\n", "\n")   // a Windows checkout
    }
    private val engine get() = src("joybrush/androidkit/src/main/kotlin/cc/joycreator/joybrush/androidkit/gl/GlPaintEngine.kt")

    @Test fun theCompositedPathStampsTheWashIntoTheLayersTiles() {
        val body = engine.substringAfter("private fun drawComposited(").substringBefore("\n    private fun renderStrokePreviews(")
        assertTrue("val stamps = stampOverlays(list, previews, docToClip)" in body, "the wash is stamped after the stroke preview, over it")
        assertTrue("stamps[store]?.get(key)" in body, "the stamped tiles stand in for the layer's own, also as a clip base")
        assertTrue("stamps[layer]?.keys" in body, "tiles the wash covers but the layer has none of are drawn too")
        assertFalse("drawLayerOverlays(layer, docToClip)" in body, "no plain source-over wash on top of the stack")
        assertTrue("stamps.values.forEach { it.values.forEach(::recycleLayerTex) }" in body, "the stand-ins are let go each frame")
    }

    @Test fun aStampIsDrawnAsThePrintDrawsIt() {
        val fn = engine.substringAfter("private fun stampOverlays(").substringBefore("\n    }\n")
        assertTrue("initializeTile(after, base, false)" in fn, "the layer's tile (or its preview) under the wash")
        assertTrue("drawOverlay(o, tileToClip(ox, oy), 1f)" in fn, "the print's draw at opacity 1: the composite applies the layer's")
        assertTrue("planeShown(layer, o.plane)" in fn && "|| layer.isMask) continue" in fn, "shown planes only, never a mask")
        assertTrue("tileOnScreen(key, docToClip)" in fn, "only tiles that can show")
    }
}
