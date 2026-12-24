package cc.joycreator.joybrush.androidkit.gl.lines

import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.core.anim.TweenFrameSample
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.Frame
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionFrames
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Tiles
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * TWEEN-LIVE: the kept in-betweens across a loop, without a GPU. Replays the Note 9 probe's order (show the half-way
 * in-between, export one, a plain tick, the loop shows half-way again, then a quarter) with a fake GPU that recycles
 * texture names through a free pool, as the engine's recycleLayerTex does.
 */
class TweenPreviewsTest {
    private fun columns(r: StrokeRecord): Set<Long> = r.samples.map { Tiles.key((it.x / 100f).toInt(), 0) }.toSet()

    private val ink = BrushPreset(id = "ink", name = "Ink", size = Param(8f))
    private val frames = listOf(Frame("a", holdFrames = 4, tween = true), Frame("b"))
    private val doc = JbDocument(
        id = "doc", name = "Doc",
        boards = listOf(Board(id = "anim", name = "Anim", kind = BoardKind.ANIMATION, rect = RectPx(0, 0, 1024, 256),
            frames = frames, currentFrameId = "a")),
        layers = listOf(Layer(id = "L", name = "L", kind = LayerKind.PAINT, sharedCelId = "shared",
            cels = listOf(Cel("shared"), Cel("La"), Cel("Lb")),
            regions = listOf(RegionFrames("anim", mapOf("a" to "La", "b" to "Lb"))))),
    )

    private fun line(x: Float) = StrokeRecord("l", "ink", 1L, 0f, 1f,
        listOf(PenSample(x, 10f, 0.0), PenSample(x + 5f, 10f, 8.0)), seq = 1L)

    /** A fake GPU: compose hands out names from a free pool first (release puts them back), like the engine. */
    private class FakeGpu : TweenPreviews.Gpu<Set<Long>> {
        val free = ArrayDeque<Int>()
        var next = 1
        val live = HashSet<Int>()
        /** Runs inside each line render: the engine's replay once stopped playback here. */
        var onRender: () -> Unit = {}
        override fun sharedCel(layerId: String): String? = "shared"
        override fun render(layerId: String, record: StrokeRecord): Set<Long> {
            onRender()
            return record.samples.map { Tiles.key((it.x / 100f).toInt(), 0) }.toSet()
        }
        override fun tilesOf(unit: Set<Long>): Set<Long> = unit
        override fun discard(unit: Set<Long>) {}
        override fun compose(layerId: String, plane: LinePlane, tile: TweenOverlayPlan.Tile,
                             unitOf: (StrokeRecord) -> Set<Long>?): Int? {
            if (tile.lines.none { tile.key in (unitOf(it) ?: emptySet()) }) return null
            val tex = free.removeFirstOrNull() ?: next++
            check(live.add(tex)) { "texture $tex handed out twice" }
            return tex
        }
        override fun release(texture: Int) {
            check(live.remove(texture)) { "texture $texture released twice or never made" }
            free.addLast(texture)
        }
    }

    private lateinit var lines: NativeLines

    private fun setup(): Pair<TweenPreviews<Set<Long>>, FakeGpu> {
        lines = NativeLines { r, _ -> columns(r) }
        lines.addBrushes(mapOf("ink" to ink))
        lines.put(LinePlane("L", "La"), "l", line(10f))
        lines.put(LinePlane("L", "Lb"), "l", line(810f))
        val gpu = FakeGpu()
        return TweenPreviews(lines, TweenPreviews.BUDGET_BYTES, 256L * 256 * 4, gpu) to gpu
    }

    private fun at(tick: Long) = mapOf("anim" to TweenFrameSample.atTick(frames, tick))

    @Test
    fun theLoopReusesAKeptInBetweenAndASecondOneIsKeptBesideIt() {
        val (tweens, gpu) = setup()
        val half = at(2)
        assertEquals(0.5, half.getValue("anim").fraction)
        tweens.show(doc, half)
        val held = tweens.heldTextures
        assertTrue(held > 0, "the half-way in-between was rendered and kept")
        val shown = tweens.shown

        // Export draws its own copy and frees it; the kept one is untouched.
        tweens.renderOnce(doc, "anim", half.getValue("anim")) { }
        assertEquals(held, tweens.heldTextures)

        // A plain tick hides it but keeps it; the loop shows it again without drawing it.
        tweens.hide()
        val renders = tweens.renders
        tweens.show(doc, half)
        assertEquals(renders, tweens.renders, "the loop drew a kept in-between again")
        assertEquals(shown, tweens.shown, "the reused in-between is the one shown before")

        // A quarter is kept beside it.
        val quarter = at(1)
        assertEquals(0.25, quarter.getValue("anim").fraction)
        val (_, said) = tweens.show(doc, quarter)
        assertEquals(emptyList(), said)
        assertTrue(tweens.heldTextures > held, "a second in-between is kept (held ${tweens.heldTextures})")

        tweens.clear()
        assertEquals(0, tweens.heldTextures)
        assertEquals(emptySet(), gpu.live, "stop frees every in-between")
    }

    /**
     * The Note 9 fault (12-05; emulator trace 12-07): the engine's replay stopped playback from inside the render it lent
     * a tween, so every kept in-between was wiped each time a new one was drawn and the loop drew them all again. A stop
     * during a draw must be caught and said, never leave an orphan in-between behind.
     */
    @Test
    fun aStopDuringADrawIsCaughtAndKeepsNothing() {
        val (tweens, gpu) = setup()
        gpu.onRender = { tweens.clear() }
        val (_, said) = tweens.show(doc, at(2))
        assertEquals(listOf("Playback stopped while an in-between was being drawn"), said)
        assertEquals(0, tweens.heldTextures)
        assertEquals(emptySet(), gpu.live, "the orphaned in-between was freed")
    }

    /** Lifetime: an edit to the lines frees every kept in-between before the new one is drawn (nothing stale, nothing leaked). */
    @Test
    fun anEditFreesTheKeptInBetweens() {
        val (tweens, gpu) = setup()
        tweens.show(doc, at(2)); tweens.show(doc, at(1))
        val before = tweens.renders
        lines.put(LinePlane("L", "Lb"), "l", line(610f))       // the person moved frame B's line
        tweens.show(doc, at(2))
        assertEquals(before + 1, tweens.renders, "the in-between is drawn again from the edited lines")
        assertEquals(tweens.heldTextures, gpu.live.size, "only the new in-between holds textures")
        assertTrue(tweens.lastReset.startsWith("the lines changed"))
    }

    /** Lifetime: another drawing (a new or reopened document) frees every kept in-between. */
    @Test
    fun aNewDocumentFreesTheKeptInBetweens() {
        val (tweens, gpu) = setup()
        tweens.show(doc, at(2)); tweens.show(doc, at(1))
        tweens.show(doc.copy(id = "other"), at(2))
        assertEquals(tweens.heldTextures, gpu.live.size, "the old drawing's in-betweens were freed")
        assertTrue(tweens.lastReset.startsWith("the document object changed"))
        tweens.clear()
        assertEquals(emptySet(), gpu.live)
    }

    /** ANIM-H: one slide that cannot be drawn plays its frame; the clip's other slides still slide, on every loop. */
    @Test
    fun oneRefusedSlideLeavesTheOthersSliding() {
        lines = NativeLines { r, _ -> columns(r) }
        lines.addBrushes(mapOf("ink" to ink))
        lines.put(LinePlane("L", "La"), "l", line(10f))
        lines.put(LinePlane("L", "Lb"), "l", line(410f))
        lines.put(LinePlane("L", "Lc"), "l", line(810f))
        val three = listOf(Frame("a", 4, true), Frame("b", 4, true), Frame("c"))
        val clip = doc.copy(boards = listOf(doc.boards.single().copy(frames = three)),
            layers = listOf(doc.layers.single().copy(cels = listOf(Cel("shared"), Cel("La"), Cel("Lb"), Cel("Lc")),
                regions = listOf(RegionFrames("anim", mapOf("a" to "La", "b" to "Lb", "c" to "Lc"))))))
        val gpu = FakeGpu()
        val tweens = TweenPreviews(lines, TweenPreviews.BUDGET_BYTES, 256L * 256 * 4, gpu)
        gpu.onRender = { throw IllegalStateException("This line cannot slide") }
        val slide = { tick: Long -> mapOf("anim" to TweenFrameSample.atTick(three, tick)) }
        assertEquals(listOf("This line cannot slide"), tweens.show(clip, slide(1)).second)
        gpu.onRender = {}
        repeat(2) { loop ->
            assertEquals(emptyList(), tweens.show(clip, slide(2)).second, "said once")
            assertTrue(tweens.shown.isEmpty(), "loop $loop: the refused slide plays its frame")
            assertEquals(emptyList(), tweens.show(clip, slide(6)).second)
            assertTrue(tweens.shown.isNotEmpty(), "loop $loop: the next slide still slides")
        }
        tweens.clear()
        assertEquals(emptySet(), gpu.live)
    }

    /** ANIM-H: the export hears a slide that cannot be drawn as a refusal in words, so it can go on with the frame as playback does. */
    @Test
    fun theExportHearsARefusedSlideAsARefusal() {
        val (tweens, gpu) = setup()
        gpu.onRender = { throw IllegalStateException("This line cannot slide") }
        val e = kotlin.test.assertFailsWith<cc.joycreator.joybrush.core.doc.DocException> {
            tweens.renderOnce(doc, "anim", at(2).getValue("anim")) { } }
        assertEquals("This line cannot slide", e.message)
        // A stop while it draws is a fault, not a refusal.
        gpu.onRender = { tweens.clear() }
        kotlin.test.assertFailsWith<IllegalStateException> { tweens.renderOnce(doc, "anim", at(2).getValue("anim")) { } }
        assertEquals(emptySet(), gpu.live)
    }
}
