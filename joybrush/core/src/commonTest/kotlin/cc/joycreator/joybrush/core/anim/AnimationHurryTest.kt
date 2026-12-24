package cc.joycreator.joybrush.core.anim

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardHistory
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocJson
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.Frame
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.export.AnimExport
import cc.joycreator.joybrush.core.export.SceneAnimExportPlan
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** ANIM-H: a clip edited in a hurry. What the export writes is what the player shows, tick for tick, in every end mode. */
class AnimationHurryTest {
    private val ends = listOf("loop", "pingpong", "hold", "blank")

    private fun board(frames: List<Frame>, end: String, fps: Float = 10f) = Board(id = "clip", name = "Clip",
        kind = BoardKind.ANIMATION, rect = RectPx(0, 0, 8, 8), fps = fps, end = end, frames = frames, currentFrameId = frames.first().id)

    /** What the player shows in the middle of tick [tick]: the frame, and how far it has slid. */
    private fun shown(b: Board, tick: Long): Pair<String, Double> {
        val step = TweenPlayback.step(listOf(b to PlaybackClock(b)), (tick + 0.5) * 1000.0 / b.fps)
        return step.frames.getValue(b.id) to (step.tweens[b.id]?.fraction ?: 0.0)
    }

    @Test
    fun aPingPongTweenSlidesAllTheWayBackToItsFirstFrame() {
        val three = board(listOf(Frame("A", 4, true), Frame("B", 2, true), Frame("C")), "pingpong")
        // A 0 1/4 1/2 3/4, B 0 1/2, C, then back: B 1/2 0, A 3/4 1/2 1/4, and A again.
        assertEquals(listOf("A" to 0.0, "A" to 0.25, "A" to 0.5, "A" to 0.75, "B" to 0.0, "B" to 0.5, "C" to 0.0,
            "B" to 0.5, "B" to 0.0, "A" to 0.75, "A" to 0.5, "A" to 0.25, "A" to 0.0), (0L..12L).map { shown(three, it) })
        val two = board(listOf(Frame("A", 4, true), Frame("B")), "pingpong")
        assertEquals(listOf("A" to 0.0, "A" to 0.25, "A" to 0.5, "A" to 0.75, "B" to 0.0,
            "A" to 0.75, "A" to 0.5, "A" to 0.25, "A" to 0.0), (0L..8L).map { shown(two, it) })
    }

    @Test
    fun aHeldLastFrameOfAPingPongHasNowhereToSlide() {
        val b = board(listOf(Frame("A", 2, true), Frame("B", 3, true)), "pingpong")
        assertEquals(listOf("A" to 0.0, "A" to 0.5, "B" to 0.0, "B" to 0.0, "B" to 0.0, "A" to 0.5, "A" to 0.0), (0L..6L).map { shown(b, it) })
        assertNull(PlaybackClock(b).exposureAt(350.0).sample!!.nextFrameId)
        assertEquals(6, AnimExport.plan(b, "Clip").frameCount)
    }

    @Test
    fun aPingPongWithNoSlideKeepsItsOldLength() {
        for (frames in listOf(listOf(Frame("A", 4), Frame("B")), listOf(Frame("A", 4), Frame("B", 2), Frame("C")))) {
            val b = board(frames, "pingpong")
            val back = if (frames.size > 2) 2 else 0
            assertEquals("A" to 0.0, shown(b, frames.sumOf { it.holdFrames } + back.toLong()))
            assertEquals(frames.size, AnimExport.plan(b, "Clip").frameCount)
        }
    }

    /** One export of a tweening clip is one whole pass of the player: the same pictures in order, repeating where it repeats. */
    @Test
    fun theExportIsWhatPlaysInEveryEndMode() {
        val random = Random(20261224)
        repeat(300) { round ->
            val frames = List(random.nextInt(2, 7)) { Frame("f$it", random.nextInt(1, 6), random.nextBoolean()) }
            for (end in ends) {
                val b = board(frames, end, fps = listOf(10f, 12f, 24f, 60f).random(random))
                val samples = AnimExport.plan(b, "Clip").tweenSamples ?: continue
                val pictures = samples.map { it.frameId to it.fraction }
                assertEquals(pictures.indices.map { shown(b, it.toLong()) }, pictures, "round $round, $end, $frames")
                if (end != "loop" && end != "pingpong") continue
                val n = pictures.size
                assertEquals(pictures, pictures.indices.map { shown(b, (n + it).toLong()) }, "the file repeats where the player does: $end, $frames")
                val scene = SceneAnimExportPlan.build(JbDocument(id = "d", name = "D", boards = listOf(b), layers = emptyList()), fullLoop = true)
                assertEquals(pictures, scene.previews.indices.map {
                    scene.previews[it].getValue("clip") to (scene.tweensAt(it)["clip"]?.fraction ?: 0.0) }, "Play all, $end, $frames")
            }
        }
    }

    private fun clip(): Pair<JbDocument, () -> String> {
        var n = 0
        val ids = { "id-${++n}" }
        val base = JbDocument(id = "d", name = "D", boards = listOf(Board("page", "Page", BoardKind.CANVAS, RectPx(0, 0, 64, 64))),
            layers = listOf(Layer("paint", "Paint", LayerKind.PAINT, cels = listOf(Cel("shared")))))
        return RegionDocumentOps.create(base, "Clip", RectPx(0, 0, 8, 8), ids).doc to ids
    }

    /** A slides into B. Copy A to pose it in between: the copy is drawn over, and must still slide on into B, not jump. */
    @Test
    fun aCopyOfASlidingFrameSlidesOnIntoTheNextOne() {
        for (mode in listOf(NewFrame.DUPLICATE, NewFrame.LINK)) {
            val (created, ids) = clip()
            var doc = RegionDocumentOps.addFrame(created, created.boards.last().id, NewFrame.DUPLICATE, ids).doc
            val board = doc.boards.last(); val a = board.frames.first().id
            doc = RegionDocumentOps.setTween(RegionDocumentOps.setHold(doc, board.id, a, 6), board.id, a, true)
            doc = RegionDocumentOps.addFrame(RegionDocumentOps.selectFrame(doc, board.id, a), board.id, mode, ids).doc
            assertEquals(listOf(6 to true, 6 to true, 1 to false), doc.boards.last().frames.map { it.holdFrames to it.tween }, "$mode")
            assertEquals(emptyList(), DocOps.validate(doc))
        }
    }

    @Test
    fun aFrameThatDoesNotSlideIsCopiedForOneTickAndABlankNeverSlides() {
        val (created, ids) = clip()
        val id = created.boards.last().id; val a = created.boards.last().frames.single().id
        val held = RegionDocumentOps.setHold(created, id, a, 6)
        val copy = RegionDocumentOps.addFrame(held, id, NewFrame.DUPLICATE, ids).doc.boards.last().frames[1]
        assertEquals(1, copy.holdFrames); assertFalse(copy.tween)
        val blank = RegionDocumentOps.addFrame(RegionDocumentOps.setTween(held, id, a, true), id, NewFrame.BLANK, ids).doc.boards.last().frames[1]
        assertEquals(1, blank.holdFrames); assertFalse(blank.tween)
    }

    /** 300 frames: copied, linked, blanked, moved, deleted, held, tweened and undone; saved and opened; what plays is what exports. */
    @Test
    fun threeHundredFramesSurviveHurriedEditsAndUndo() {
        val random = Random(300)
        val modes = listOf(NewFrame.DUPLICATE, NewFrame.LINK, NewFrame.BLANK)
        val (created, ids) = clip()
        val id = created.boards.last().id
        var doc = created
        while (doc.boards.last().frames.size < 300) doc = RegionDocumentOps.addFrame(doc, id, modes.random(random), ids).doc
        val start = doc
        val undo = ArrayList<Pair<JbDocument, JbDocument>>()
        repeat(200) {
            val frames = doc.boards.last().frames
            val one = frames.random(random).id
            val before = RegionDocumentOps.selectFrame(doc, id, one)
            doc = when (random.nextInt(6)) {
                0 -> RegionDocumentOps.addFrame(before, id, modes.random(random), ids).doc
                1 -> RegionDocumentOps.deleteFrame(before, id, one).doc
                2 -> RegionDocumentOps.reorderFrames(before, id, frames.map { it.id }.toMutableList().also { l -> l.remove(one); l.add(random.nextInt(l.size + 1), one) })
                3 -> RegionDocumentOps.setHold(before, id, one, random.nextInt(1, 5))
                else -> RegionDocumentOps.setTween(if (frames.first { it.id == one }.holdFrames > 1) before
                    else RegionDocumentOps.setHold(before, id, one, 4), id, one, true)
            }
            undo += before to doc
        }
        assertEquals(emptyList(), DocOps.validate(doc))
        assertEquals(doc, DocJson.decode(DocJson.encode(doc)), "saved and opened again")
        for (end in ends) {
            val b = doc.boards.last().copy(end = end)
            val clock = PlaybackClock(b)
            AnimExport.plan(b, "Clip").tweenSamples!!.forEachIndexed { tick, s ->
                val step = TweenPlayback.step(listOf(b to clock), (tick + 0.5) * 1000.0 / b.fps)
                assertEquals(s.frameId to s.fraction, step.frames.getValue(id) to (step.tweens[id]?.fraction ?: 0.0), "$end tick $tick")
            }
        }
        for ((before, after) in undo.asReversed()) {
            assertEquals(after.boards.last().frames, doc.boards.last().frames)
            doc = BoardHistory.restore(before, after, doc)
        }
        assertEquals(start.boards.last().frames, doc.boards.last().frames)
        assertEquals(start.layers, doc.layers)
    }
}
