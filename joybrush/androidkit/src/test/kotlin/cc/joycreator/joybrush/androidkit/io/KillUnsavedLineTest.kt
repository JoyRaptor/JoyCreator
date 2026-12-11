package cc.joycreator.joybrush.androidkit.io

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
import cc.joycreator.joybrush.core.doc.TILE_SIZE
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.StrokeCodec
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * WC-b: the app process killed while an unsaved new line sits on an animation frame. The line lives only in the working
 * save (nothing was saved to a file of the person's). A kill runs nothing: the next start finds whatever the disk holds,
 * and must open the newest WHOLE working save with the line record byte for byte, on the same frame, with the same
 * picture and the frozen brush the record names. Host half; the phone half is `wc-b-queue.ps1` (kill after Home).
 */
class KillUnsavedLineTest {
    private val board = "anim"
    private val layer = "paint"
    private val celA = "cel-f0"
    private val celB = "cel-f1"
    private val brushId = "joybrush.watercolour"
    private val strokesA = "layers/$layer/$celA/strokes.jbs"
    private val strokesB = "layers/$layer/$celB/strokes.jbs"

    private val frozen = mapOf(brushId to BrushPreset(id = brushId, name = "Watercolour line", size = Param(24f)))

    private fun line(id: String, seq: Long, y: Float, width: Float = 1f) = StrokeRecord(
        id = id, seq = seq, brushId = brushId, seed = 11L, smoothing = 0.4f, screenPerDoc = 1f, widthScale = width,
        samples = listOf(PenSample(8f, y, 0.0, 0.6f, 0f, 0f, 0f), PenSample(40f, y + 3f, 16.0, 0.8f, 0f, 0f, 0f),
            PenSample(80f, y, 32.0, 0.5f, 0f, 0f, 0f)),
    )

    private fun doc(name: String, withNewLine: Boolean) = JbDocument(
        id = "doc-wcb", name = name,
        boards = listOf(Board(id = board, name = "Anim", kind = BoardKind.ANIMATION, rect = RectPx(0, 0, TILE_SIZE, TILE_SIZE),
            fps = 12f, frames = listOf(Frame("f0"), Frame("f1")))),
        layers = listOf(Layer(id = layer, name = "Paint", kind = LayerKind.PAINT, animatedIn = board,
            cels = listOf(Cel(id = celA, tiles = listOf("0_0"), strokesFile = if (withNewLine) strokesA else null),
                Cel(id = celB, tiles = listOf("0_0"), strokesFile = strokesB)),
            frameCel = mapOf("f0" to celA, "f1" to celB))),
        activeLayerId = layer, activeBoardId = board, brushes = listOf(brushId),
    )

    private fun tile(seed: Int) = ByteArray(TILE_BYTES) { ((it * 7 + seed * 29 + (it shr 11)) and 0xFF).toByte() }

    /** Frame 1 already held one saved line; [withNewLine] adds the new one the person has just drawn on frame 0. */
    private fun drawing(name: String, seed: Int, withNewLine: Boolean) = JbContents(
        doc = doc(name, withNewLine),
        tiles = mapOf(Triple(layer, celA, "0_0") to tile(seed), Triple(layer, celB, "0_0") to tile(seed + 1)),
        strokes = buildMap {
            put(layer to celB, listOf(line("old", 1, 20f)))
            if (withNewLine) put(layer to celA, listOf(line("new-line", 1, 50f, width = 2.1f)))
        },
        brushes = frozen,
    )

    private fun records(c: JbContents) = c.strokes.mapKeys { "${it.key.first}/${it.key.second}" }.mapValues { StrokeCodec.encodeAll(it.value).toList() }

    private fun assertSame(want: JbContents, got: JbContents) {
        assertEquals(want.doc.name, got.doc.name)
        assertEquals(want.doc.layers, got.doc.layers, "the frames' cels")
        for ((k, v) in want.tiles) assertContentEquals(v, got.tiles.getValue(k), "picture tile $k")
        assertEquals(records(want), records(got), "the line records")
        assertEquals(want.brushes.keys, got.brushes.keys, "the frozen brushes")
        assertTrue(got.strokes.getValue(layer to celA).any { it.id == "new-line" && it.widthScale == 2.1f }, "the new line is on frame 0")
    }

    private class Stalling(private val all: Map<Triple<String, String, String>, ByteArray>, private val stopAt: Int) :
        AbstractMap<Triple<String, String, String>, ByteArray>(), TileStream<Triple<String, String, String>> {
        val reached = CountDownLatch(1)
        private val never = CountDownLatch(1)
        private var given = 0
        override val keys get() = all.keys
        override val entries get() = all.entries
        override fun sizeOf(key: Triple<String, String, String>) = all[key]?.size
        override fun take(key: Triple<String, String, String>): ByteArray {
            if (++given == stopAt) { reached.countDown(); never.await() }
            return all.getValue(key)
        }
    }

    private fun inDirectory(test: (File) -> Unit) {
        val dir = Files.createTempDirectory("joybrush-killline-").toFile()
        try { test(dir) } finally { dir.walkBottomUp().forEach { it.delete() } }
    }

    @Test fun killedAfterTheWorkingSaveTheNewLineComesBack() = inDirectory { dir ->
        val file = File(dir, "working.joybrush")
        val drawn = drawing("Drawn", 2, withNewLine = true)
        JbArchive.saveCarrying(file, drawn, null)
        // The kill: nothing else runs. The next start reads the working file.
        val opened = DrawingHistory.readWorking(file) { JbArchive.open(it) }!!
        assertFalse(opened.recoveredBackup)
        assertSame(drawn, opened.contents)
    }

    @Test fun killedWhileTheNextSaveIsHalfWrittenTheNewLineStillComesBack() = inDirectory { dir ->
        val file = File(dir, "working.joybrush")
        val drawn = drawing("Drawn", 2, withNewLine = true)
        JbArchive.saveCarrying(file, drawn, null)
        // A later save (one more stroke on the way) is killed half written.
        val later = drawing("Later", 3, withNewLine = true)
        val stalling = Stalling(later.tiles, stopAt = 2)
        val save = Thread { try { JbArchive.saveCarrying(file, later.copy(tiles = stalling), null) } catch (_: Throwable) {} }
        save.isDaemon = true
        save.start()
        assertTrue(stalling.reached.await(20, TimeUnit.SECONDS), "the save reached its 2nd tile")
        assertTrue(File(file.path + ".tmp").isFile, "half of the later file is on the disk")
        val opened = DrawingHistory.readWorking(file) { JbArchive.open(it) }!!
        assertFalse(opened.recoveredBackup)
        assertSame(drawn, opened.contents)
    }

    @Test fun killedBetweenTheTwoMovesTheNewestSaveWithTheLineOpens() = inDirectory { dir ->
        val file = File(dir, "working.joybrush")
        JbArchive.saveCarrying(file, drawing("Before", 1, withNewLine = false), null)
        val drawn = drawing("Drawn", 2, withNewLine = true)
        val made = File(dir, "made.joybrush")
        JbArchive.saveCarrying(made, drawn, null)
        assertTrue(file.renameTo(File(file.path + ".bak")))
        assertTrue(made.renameTo(File(file.path + ".tmp")))
        val opened = DrawingHistory.readWorking(file) { JbArchive.open(it) }!!
        assertFalse(opened.recoveredBackup, "the newest save, not the one before it")
        assertSame(drawn, opened.contents)
    }
}
