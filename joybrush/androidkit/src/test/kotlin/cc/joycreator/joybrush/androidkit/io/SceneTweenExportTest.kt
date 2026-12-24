package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.anim.TweenFrameSample
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Cel
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.Layer
import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.export.SceneAnimExportPlan
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * TWEEN-LIVE: Play all's export carries every clip's in-betweens, drawn by the same engine replay as a one-clip export,
 * and a scene with no tween is exported exactly as before.
 */
class SceneTweenExportTest {
    private val tile = 256 * 256 * 4
    private fun solid(r: Int, g: Int, b: Int) = ByteArray(tile).also { a ->
        for (i in 0 until tile step 4) { a[i] = r.toByte(); a[i + 1] = g.toByte(); a[i + 2] = b.toByte(); a[i + 3] = 255.toByte() }
    }

    /** One clip: frame A held 4 ticks and tweening into a blank frame B; A's cel is solid red. */
    private fun scene(tween: Boolean = true): Pair<JbContents, Triple<String, String, String>> {
        val base = JbDocument(id = "d", name = "D", boards = listOf(Board("page", "Page", BoardKind.CANVAS, RectPx(0, 0, 512, 512))),
            layers = listOf(Layer("paint", "Paint", LayerKind.PAINT, cels = listOf(Cel("shared")))))
        var n = 0
        var doc = RegionDocumentOps.create(base, "Clip", RectPx(0, 0, 256, 256)) { "id-${++n}" }.doc
        val clip = doc.boards.last().id
        doc = RegionDocumentOps.addFrame(doc, clip, NewFrame.BLANK) { "id-${++n}" }.doc
        val first = doc.boards.last().frames.first().id
        doc = RegionDocumentOps.setHold(doc, clip, first, 4)
        if (tween) doc = RegionDocumentOps.setTween(doc, clip, first, true)
        val cel = doc.layers.single().regions.single().frameCel.getValue(first)
        val key = Triple("paint", cel, DocOps.key(0, 0))
        return JbContents(doc, mapOf(key to solid(255, 0, 0)), emptyMap()) to key
    }

    private fun clipId(c: JbContents) = c.doc.boards.last().id

    @Test
    fun thePlanNamesEachInBetweenTickAndNothingElse() {
        val (c, _) = scene()
        val plan = SceneAnimExportPlan.build(c.doc)
        assertEquals(5, plan.previews.size)
        assertTrue(plan.tweensAt(0).isEmpty(), "tick 0 is the frame itself")
        assertEquals(listOf(0.25, 0.5, 0.75), (1..3).map { plan.tweensAt(it).getValue(clipId(c)).fraction })
        assertTrue(plan.tweensAt(4).isEmpty(), "the next frame is not an in-between")
        assertTrue(!plan.samePicture(1, 2), "two in-betweens of one hold are different pictures")
    }

    @Test
    fun aSceneWithNoTweenPlansExactlyAsBefore() {
        val (c, _) = scene(tween = false)
        val plan = SceneAnimExportPlan.build(c.doc)
        assertTrue(plan.tweens.isEmpty())
        val clock = cc.joycreator.joybrush.core.anim.ClipPlaybackScheduler(c.doc.boards)
        assertEquals(List(plan.previews.size) { clock.framesAt(it * 1000.0 / plan.fps) }, plan.previews)
    }

    private fun pngs(c: JbContents, tiles: SceneTweenTiles?, warnings: MutableList<String> = arrayListOf()): List<Int> {
        val files = ArrayList<AnimFile>()
        SceneAnimExportRunner.write(c, SceneAnimExportPlan.build(c.doc), false, false,
            AnimFileSink { name, mime, bytes -> files += AnimFile(name, mime, bytes) }, onWarning = { warnings += it }, tweenTiles = tiles)
        return files.filter { it.name.endsWith(".png") }.map { ImageIO.read(ByteArrayInputStream(it.bytes)).getRGB(0, 0) }
    }

    @Test
    fun pngFramesShowTheRedrawnInBetweensOfTheRightClip() {
        val (c, key) = scene()
        val asked = ArrayList<Pair<String, TweenFrameSample>>()
        val colours = pngs(c, { board, s -> asked += board to s; mapOf(key to solid(0, 0, 60 * s.tickOffset.toInt())) })
        assertEquals(listOf(0xffff0000.toInt(), 0xff00003c.toInt(), 0xff000078.toInt(), 0xff0000b4.toInt(), 0), colours)
        assertEquals(List(3) { clipId(c) }, asked.map { it.first })
        assertEquals(listOf(1L, 2L, 3L), asked.map { it.second.tickOffset })
    }

    @Test
    fun aGifKeepsEveryInBetweenAsItsOwnPicture() {
        val (c, key) = scene()
        var gif: ByteArray? = null
        SceneAnimExportRunner.write(c, SceneAnimExportPlan.build(c.doc), true, false, AnimFileSink { _, _, bytes -> gif = bytes },
            tweenTiles = { _, s -> mapOf(key to solid(0, 0, 60 * s.tickOffset.toInt())) })
        val images = ImageIO.createImageInputStream(ByteArrayInputStream(gif!!)).use { input ->
            val reader = ImageIO.getImageReadersByFormatName("gif").next()
            try { reader.input = input; reader.getNumImages(true) } finally { reader.dispose() }
        }
        assertEquals(5, images)
    }

    @Test
    fun withNoEngineTheTweenShowsItsFrameAndSaysSo() {
        val (c, _) = scene()
        val warnings = arrayListOf<String>()
        val colours = pngs(c, null, warnings)
        assertEquals(List(4) { 0xffff0000.toInt() } + 0, colours)
        assertTrue(warnings.any { "in-betweens" in it })
    }

    @Test
    fun aSlideThatCannotBeDrawnPlaysItsFrameAndTheExportGoesOn() {
        val (c, _) = scene()
        val warnings = arrayListOf<String>()
        val colours = pngs(c, { _, _ -> throw cc.joycreator.joybrush.core.doc.DocException("This wash cannot slide") }, warnings)
        assertEquals(List(4) { 0xffff0000.toInt() } + 0, colours)
        assertEquals(1, warnings.count { "This wash cannot slide" in it })
    }

    /** ANIM-H: 300 drawings on an ordinary small clip are one GIF, from the clip and from Play all, every drawing in order. */
    @Test
    fun threeHundredDrawingsAreOneGif() {
        val frames = List(300) { cc.joycreator.joybrush.core.doc.Frame("f$it") }
        val board = Board("clip", "Clip", BoardKind.ANIMATION, RectPx(0, 0, 256, 256), fps = 10f, frames = frames, currentFrameId = "f0")
        val doc = JbDocument(id = "d", name = "D", boards = listOf(board), layers = listOf(Layer("paint", "Paint", LayerKind.PAINT,
            sharedCelId = "shared", cels = listOf(Cel("shared")) + frames.map { Cel("c-${it.id}", tiles = listOf("0_0")) },
            regions = listOf(cc.joycreator.joybrush.core.doc.RegionFrames("clip", frames.associate { it.id to "c-${it.id}" })))))
        // A few tiles shared by many frames: the test holds little, the export draws 300 pictures. Colours a GIF keeps exactly.
        val colours = List(25) { solid(8 * it, 248 - 8 * it, 128) }
        val c = JbContents(doc, frames.indices.associate { Triple("paint", "c-f$it", "0_0") to colours[it % 25] }, emptyMap())
        val wanted = frames.indices.map { 8 * (it % 25) }
        fun reds(gif: ByteArray): List<Int> = ImageIO.createImageInputStream(ByteArrayInputStream(gif)).use { input ->
            val reader = ImageIO.getImageReadersByFormatName("gif").next()
            try { reader.input = input; (0 until reader.getNumImages(true)).map { reader.read(it).getRGB(9, 9) shr 16 and 0xFF } } finally { reader.dispose() }
        }
        val done = ArrayList<Pair<Int, Int>>()
        val one = AnimExportRunner.encodeOne(AnimFormat.GIF, c, "clip", cc.joycreator.joybrush.core.export.AnimExport.plan(board, "Clip"), false,
            onFrame = { d, t -> done += d to t }).single()
        assertEquals(wanted, reds(one.bytes))
        assertTrue(done.zipWithNext().all { (a, b) -> b.first == a.first + 1 && a.second == b.second } && done.last().first == done.last().second, "steady progress")
        var all: ByteArray? = null
        SceneAnimExportRunner.write(c, SceneAnimExportPlan.build(doc), true, false, AnimFileSink { _, _, bytes -> all = bytes })
        assertEquals(wanted, reds(all!!))
    }
}
