package cc.joycreator.joybrush.core.anim

import cc.joycreator.joybrush.core.brush.BLEND_MULTIPLY
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.ENGINE_WATERCOLOUR
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.brush.WatercolourSpec
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocException
import cc.joycreator.joybrush.core.doc.Frame
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionFrames
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.LineTransform
import cc.joycreator.joybrush.core.shape.Pt
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

/**
 * TWEEN-LIVE piece 1: the live player reads the engine's own lines (a drawing that has not been saved yet declares no
 * line files) and replays watercolour through the frozen-brush rules, never the plain maths alone.
 */
class TweenSceneLiveTest {
    private val ink = BrushPreset(id = "ink", name = "Ink", size = Param(8f))
    private val wash = BrushPreset(id = "wash", name = "Wash", size = Param(32f), engine = ENGINE_WATERCOLOUR,
        watercolour = WatercolourSpec(), blend = BLEND_MULTIPLY)

    private fun line(id: String, brush: String, x: Float, seq: Long = 1L) = StrokeRecord(
        id = id, brushId = brush, seed = 5L, smoothing = 0f, screenPerDoc = 1f,
        samples = listOf(PenSample(x, 0f, 0.0), PenSample(x + 10f, 0f, 8.0)), seq = seq,
    )

    /** Cels carry no strokesFile: the live engine has the lines, the saved file does not exist yet. */
    private fun document() = JbDocument(
        id = "doc", name = "Doc",
        boards = listOf(Board(id = "anim", name = "Anim", kind = BoardKind.ANIMATION, rect = RectPx(0, 0, 64, 64),
            frames = listOf(Frame("a", holdFrames = 2, tween = true), Frame("b")), currentFrameId = "a")),
        layers = listOf(Layer(id = "L", name = "L", kind = LayerKind.PAINT, sharedCelId = "shared",
            cels = listOf(Cel("shared"), Cel("La"), Cel("Lb")),
            regions = listOf(RegionFrames("anim", mapOf("a" to "La", "b" to "Lb"))))),
    )

    private val half = TweenFrameSample.atTick(listOf(Frame("a", 2, true), Frame("b")), 1L)

    @Test
    fun liveLinesNeedNoSavedLineFile() {
        val scene = TweenScene.buildLive(document(), "anim", half,
            lines = { _, cel -> if (cel == "La") listOf(line("l", "ink", 0f)) else listOf(line("l", "ink", 20f)) },
            brush = mapOf("ink" to ink)::get)
        assertEquals(10f, scene.layers.single().records.single().samples.first().x)
        // The saved-file path still refuses nothing here, and still ignores undeclared streams.
        assertEquals(emptyList(), TweenScene.build(document(), "anim", half) { _, _ -> error("not read") }.layers.single().records)
    }

    @Test
    fun aLayerWithNoLiveLinesIsNotDrawnAsATween() {
        val scene = TweenScene.buildLive(document(), "anim", half, lines = { _, _ -> null }, brush = { null })
        assertEquals(emptyList(), scene.layers.single().records)
    }

    @Test
    fun watercolourTravelsThroughTheReplayRulesWithItsWashFrame() {
        val a = line("w", "wash", 0f)
        val b = assertNotNull(LineTransform.apply(a, Homography.translate(20.0, 0.0), LineTransform.Weight.KEEP))
        val scene = TweenScene.buildLive(document(), "anim", half,
            lines = { _, cel -> listOf(if (cel == "La") a else b) }, brush = mapOf("wash" to wash)::get)
        val mid = scene.layers.single().records.single()
        assertEquals(10f, mid.samples.first().x)
        // The plain maths leaves the wash frame where frame A had it; the replay rules carry it halfway.
        assertEquals(WatercolourTween.betweenForReplay(listOf(a), listOf(b), 0.5f, mapOf("wash" to wash)::get), listOf(mid))
    }

    @Test
    fun aWatercolourTurnIsRefusedRatherThanDrawnWrong() {
        val a = line("w", "wash", 0f)
        val b = assertNotNull(LineTransform.apply(a, Homography.rotate(0.5, Pt(5.0, 0.0)), LineTransform.Weight.KEEP))
        assertFailsWith<DocException> {
            TweenScene.buildLive(document(), "anim", half,
                lines = { _, cel -> listOf(if (cel == "La") a else b) }, brush = mapOf("wash" to wash)::get)
        }
    }
}
