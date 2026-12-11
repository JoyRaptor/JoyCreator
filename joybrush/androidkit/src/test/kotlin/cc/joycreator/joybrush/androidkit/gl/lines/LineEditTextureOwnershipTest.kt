package cc.joycreator.joybrush.androidkit.gl.lines

import android.opengl.GLES30
import android.os.Build
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.androidkit.gl.GlProgram
import cc.joycreator.joybrush.androidkit.lines.LineEdit
import cc.joycreator.joybrush.androidkit.lines.LinePlane
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.Param
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.stroke.AddressedStroke
import cc.joycreator.joybrush.core.stroke.StrokeRecord
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * DRG-e alias (Note 9, 12-10): the lineParity bench recolours one 300 px soft line across a page of about 204 tiles and the
 * edit was refused "Recorded replay returned borrowed or aliased source names". Runs the real Select edit
 * ([GlPaintEngine.editLines]) on the host GPU stand-in, whose texture names behave like a driver's (a deleted name comes
 * back from the next glGen), with the GL programs stubbed out: nothing is drawn, only who owns which texture name is real.
 */
class LineEditTextureOwnershipTest {
    private val layer = "layer-1"
    private val brush = BrushPreset(id = "soft", name = "Soft", size = Param(300f))

    @BeforeTest fun freshGpu() { GLES30.reset(); Build.VERSION.SDK_INT = 0 }
    @AfterTest fun putBackTheSdk() { Build.VERSION.SDK_INT = 29 }

    private fun native(e: GlPaintEngine) = GlPaintEngine::class.java.getDeclaredField("nativeLines")
        .also { it.isAccessible = true }.get(e) as NativeLines

    /** A GlProgram with no GL program behind it: use() and its uniforms reach the stand-in, which draws nothing. */
    private fun stubProgram(): GlProgram {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").also { it.isAccessible = true }.get(null)
        val p = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, GlProgram::class.java) as GlProgram
        GlProgram::class.java.getDeclaredField("uniforms").also { it.isAccessible = true }.set(p, HashMap<String, Int>())
        return p
    }

    private fun engine(): GlPaintEngine = GlPaintEngine().also { e ->
        e.initWith { }
        e.addLayer(layer)
        for (name in listOf("dabProg", "commitProg", "recordedComposeProg", "tileProg", "smudgeProg", "tuftProg", "compositeProg"))
            GlPaintEngine::class.java.getDeclaredField(name).also { it.isAccessible = true }.set(e, stubProgram())
        native(e).addBrushes(mapOf(brush.id to brush))
    }

    /** A zigzag over most of a page about 10 x 9 tiles big: more than the 64 names the layer pool keeps. */
    private fun wideWash(id: String, dx: Float = 0f, dy: Float = 0f): StrokeRecord {
        val samples = ArrayList<PenSample>()
        val passes = 16
        val n = 600
        for (i in 0..n) {
            val t = i.toDouble() / n
            val tri = (t * passes / 2.0).let { val f = it - kotlin.math.floor(it); if (it.toInt() % 2 == 0) f else 1.0 - f }
            samples += PenSample((200f + 2200f * tri.toFloat()) + dx, (200f + 1900f * t.toFloat()) + dy, i * 10.0)
        }
        return StrokeRecord(id, brush.id, 7L, 0f, 1f, samples, colorArgb = 0xFF2040E0.toInt(), seq = 1L)
    }

    private fun recolour(e: GlPaintEngine, plane: LinePlane, after: StrokeRecord) =
        e.editLines(LineEdit.Replace(listOf(AddressedStroke(plane.address(after.id), after))))

    @Test fun aPageWideLineCanBeRecolouredTwiceUndoneRedoneAndMoved() = placedLine()
    @Test fun aPageWideLineCanBeEditedWhenTheDriverReusesTheOldestFreedName() { GLES30.reuseOldestFreedFirst = true; placedLine() }
    @Test fun aPageWideLineDrawnWithThePenCanBeRecolouredTwiceUndoneRedoneAndMoved() = penLine()
    @Test fun aPenLineCanBeEditedWhenTheDriverReusesTheOldestFreedName() { GLES30.reuseOldestFreedFirst = true; penLine() }

    private fun placedLine() {
        val e = engine()
        val plane = LinePlane(layer, null)
        val line = wideWash("wash")
        native(e).put(plane, line.id, line, native(e).estimate(line, brush))
        assertTrue(native(e).footprint(plane, line.id).size > 64, "the line must outgrow the 64-name layer pool")
        // The lineParity bench's sequence: recolour, recolour back, undo x2, redo x2, move.
        recolour(e, plane, line.copy(colorArgb = 0xFFE04020.toInt()))
        recolour(e, plane, line)
        e.undoStep(); e.undoStep(); e.redoStep(); e.redoStep()
        recolour(e, plane, wideWash(line.id, 40f, 30f))
        val live = GLES30.liveTextures()
        assertTrue(live.size >= native(e).footprint(plane, line.id).size)
    }

    /**
     * The check is not weakened, and a refusal now says which name, which condition and who holds it: a pooled name that
     * the working-tile ledger still lists (a planted double owner) is refused, and the incident names all three.
     */
    @Test fun anAliasedReplayOutputIsRefusedAndNamedInTheIncidentLog() {
        val log = java.io.File.createTempFile("incidents", ".log").also { it.deleteOnExit() }
        val before = cc.joycreator.joybrush.androidkit.diag.TileIncidents.file
        cc.joycreator.joybrush.androidkit.diag.TileIncidents.file = log
        try {
            val e = engine()
            val plane = LinePlane(layer, null)
            val line = wideWash("wash")
            native(e).put(plane, line.id, line, native(e).estimate(line, brush))
            // Plant: one name both pooled and still listed as a staged working tile.
            val name = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
            @Suppress("UNCHECKED_CAST")
            (GlPaintEngine::class.java.getDeclaredField("freeLayerTex").also { it.isAccessible = true }.get(e) as ArrayDeque<Int>).addLast(name)
            val ledger = GlPaintEngine::class.java.getDeclaredField("recordedWorkingTiles").also { it.isAccessible = true }.get(e)
            val epoch = GlPaintEngine::class.java.getDeclaredField("physicalContextEpoch").also { it.isAccessible = true }.getLong(e)
            ledger.javaClass.getMethod("register", Long::class.javaPrimitiveType, Collection::class.java, Long::class.javaPrimitiveType)
                .invoke(ledger, epoch, listOf(name), 4L)
            val refused = kotlin.test.assertFailsWith<IllegalArgumentException> { recolour(e, plane, line.copy(colorArgb = 0xFFE04020.toInt())) }
            kotlin.test.assertEquals("Recorded replay returned borrowed or aliased source names", refused.message)
            val said = log.readText()
            assertTrue(said.contains("texture $name (pool): broke borrowed at start") && said.contains("recordedWorkingTiles"), said)
        } finally {
            cc.joycreator.joybrush.androidkit.diag.TileIncidents.file = before
        }
    }

    private fun penLine(after: (GlPaintEngine, String) -> Unit = { _, _ -> }) {
        val e = engine()
        val plane = LinePlane(layer, null)
        val line = wideWash("wash")
        // The pen path, as the bench draws it: the stroke's own dabs, kept as a line at the lift.
        val replay = cc.joycreator.joybrush.core.vector.InkReplay.replay(line, brush)
        e.beginStroke(layer, line.colorArgb, replay.strokeOpacity, cc.joycreator.joybrush.core.paint.Accumulate.WASH,
            cc.joycreator.joybrush.core.paint.StrokeBlend.NORMAL, cc.joycreator.joybrush.core.paint.TipShape(hardness = replay.strokeHardness),
            replay.strokeGrain)
        e.addDabs(replay.dabs)
        e.setPendingLine(line, mapOf(brush.id to brush))
        e.endStroke()
        after(e, "pen")
        val kept = native(e).lines(plane).single()
        assertTrue(native(e).footprint(plane, kept.id).size > 64, "the line must outgrow the 64-name layer pool")
        recolour(e, plane, kept.copy(colorArgb = 0xFFE04020.toInt())); after(e, "recolour")
        recolour(e, plane, kept); after(e, "recolour back")
        e.undoStep(); after(e, "undo"); e.undoStep(); after(e, "undo 2")
        e.redoStep(); after(e, "redo"); e.redoStep(); after(e, "redo 2")
        recolour(e, plane, kept.copy(samples = kept.samples.map { it.copy(x = it.x + 40f, y = it.y + 30f) })); after(e, "move")
    }

    /**
     * Every texture name some owner list of the engine holds, with the lists that hold it: what [GlPaintEngine.composeRecordedTile]
     * and the replay take as borrowed (layers, pools, history, staged and pending tiles, the lines' bases and slabs).
     */
    private fun owners(e: GlPaintEngine): Map<Int, String> {
        val out = HashMap<Int, String>()
        fun add(what: String, names: Collection<Int>) = names.forEach { if (it != 0) out.merge(it, what) { a, b -> "$a, $b" } }
        add("engine inventory", e.protectedRecordedTextureHandles())
        add("undo", e.undo.heldTextures())
        add("line bases and slabs", native(e).textures())
        @Suppress("UNCHECKED_CAST")
        add("pending", (GlPaintEngine::class.java.getDeclaredField("recordedPendingTileBytes").also { it.isAccessible = true }.get(e) as Map<Int, Long>).keys)
        val ledger = GlPaintEngine::class.java.getDeclaredField("recordedWorkingTiles").also { it.isAccessible = true }.get(e)
        val epoch = GlPaintEngine::class.java.getDeclaredField("physicalContextEpoch").also { it.isAccessible = true }.getLong(e)
        @Suppress("UNCHECKED_CAST")
        add("staged", (ledger.javaClass.getMethod("snapshot", Long::class.javaPrimitiveType).invoke(ledger, epoch) as Map<Int, Long>).keys)
        return out
    }

    /**
     * The driver is asked for the names it would hand out next (the ones deleted most recently, on the Note 9): none may be
     * one an owner list still holds, or the next replay or composition would alias it. They are given straight back.
     */
    private fun noOwnerHoldsTheNextNames(e: GlPaintEngine, step: String) {
        val held = owners(e)
        val dead = held.filterKeys { !GLES30.glIsTexture(it) }
        kotlin.test.assertEquals(emptyMap(), dead, "after $step: owner lists hold deleted names")
        val next = IntArray(16).also { GLES30.glGenTextures(it.size, it, 0) }
        val reissued = next.filter { it in held }.associateWith { held.getValue(it) }
        GLES30.glDeleteTextures(next.size, next.reversedArray(), 0)
        kotlin.test.assertEquals(emptyMap(), reissued, "after $step: the driver reissued names an owner still holds")
    }

    @Test fun noOwnerListKeepsADeletedNameThroughAPageWideEditWhenTheNewestFreedNameComesBackFirst() {
        GLES30.reuseNewestFreedFirst = true
        penLine(::noOwnerHoldsTheNextNames)
    }

    @Test fun noOwnerListKeepsADeletedNameThroughAPageWideEditWhenTheOldestFreedNameComesBackFirst() {
        GLES30.reuseOldestFreedFirst = true
        penLine(::noOwnerHoldsTheNextNames)
    }

    /**
     * DRG-e GPU fault (Note 9 queue 344, 12-11): the app died in front with "IOCTL_KGSL_GPU_COMMAND failed: errno 35" (the GPU
     * context invalidated). A draw that renders into or samples a texture name already deleted can fault an Adreno: the
     * stand-in now records every such use (GLES30.deadUses). Through the pen stroke, its lift and the whole edit sequence
     * none may happen, whichever freed name the driver hands back first.
     */
    @Test fun noDrawTouchesADeletedTextureThroughAPageWideStrokeAndItsEdits() {
        GLES30.reuseNewestFreedFirst = true
        penLine { _, step -> kotlin.test.assertEquals(emptyList(), GLES30.deadUses.toList(), "after $step: GL used deleted texture names") }
    }

    /** The same sequence: no draw renders into a texture that is also bound for sampling (a feedback loop, undefined in GL). */
    @Test fun noDrawRendersIntoATextureItSamplesThroughAPageWideStrokeAndItsEdits() {
        GLES30.reuseNewestFreedFirst = true
        penLine { _, step -> kotlin.test.assertEquals(emptyList(), GLES30.feedbacks.distinct(), "after $step: feedback loops") }
    }

    /**
     * DRG-e GPU fault: with the bench's checkpoints on, the stroke's paint pass, its commit, the edit's fresh lines and every
     * tile batch each leave one JoyBrushTiles line (flushed, with the GL error), so the last line before a GPU death says
     * how far the work got. Off (the app), not one line.
     */
    @Test fun benchCheckpointsMarkEveryStrokePassCommitAndEditBatchOnlyWhenOn() {
        val said = ArrayList<String>()
        var made: GlPaintEngine? = null
        penLine { e, step -> if (step == "pen") { made = e; e.tileCheckpoints.log = { said += it }; e.tileCheckpoints.on = true } }
        val e = checkNotNull(made)
        assertTrue(said.any { it.startsWith("line edit: 1 fresh lines drawn") }, said.joinToString("\n"))
        assertTrue(said.any { it.startsWith("line edit batch 1/") && it.endsWith("GL ok") }, said.joinToString("\n"))
        said.clear(); e.tileCheckpoints.on = false
        val plane = LinePlane(layer, null)
        recolour(e, plane, native(e).lines(plane).single().copy(colorArgb = 0xFF10A040.toInt()))
        kotlin.test.assertEquals(emptyList(), said.toList())
        // The stroke's own pass and commit, on a fresh engine.
        val f = engine()
        f.tileCheckpoints.log = { said += it }; f.tileCheckpoints.on = true
        val line = wideWash("wash2")
        val replay = cc.joycreator.joybrush.core.vector.InkReplay.replay(line, brush)
        f.beginStroke(layer, line.colorArgb, replay.strokeOpacity, cc.joycreator.joybrush.core.paint.Accumulate.WASH,
            cc.joycreator.joybrush.core.paint.StrokeBlend.NORMAL, cc.joycreator.joybrush.core.paint.TipShape(hardness = replay.strokeHardness),
            replay.strokeGrain)
        f.addDabs(replay.dabs)
        f.endStroke()
        assertTrue(said.any { it.startsWith("stroke pass 1: ") } && said.any { it.startsWith("stroke commit: ") && it.contains("after 1 passes") },
            said.joinToString("\n"))
    }

    /**
     * DRG-e (Note 9 queue 89, 12-10): "Recorded composition scratch aliases a borrowed owner" said nothing of who held the
     * name. The check stays; before it refuses, the incident log now names the scratch texture, the condition it broke and
     * every owner list holding it, and whether the driver still has it. Planted here: a history step still lists a texture
     * that was deleted, and the driver (newest freed first, as the Note 9's) hands that name back as composition scratch.
     */
    @Test fun aStaleOwnerReissuedAsCompositionScratchIsRefusedAndNamedInTheIncidentLog() {
        val log = java.io.File.createTempFile("incidents", ".log").also { it.deleteOnExit() }
        val before = cc.joycreator.joybrush.androidkit.diag.TileIncidents.file
        cc.joycreator.joybrush.androidkit.diag.TileIncidents.file = log
        try {
            GLES30.reuseNewestFreedFirst = true
            val e = engine()
            val source = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
            val stale = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
            e.undo.push(cc.joycreator.joybrush.core.paint.UndoLog.Step(listOf(
                cc.joycreator.joybrush.core.paint.UndoLog.TileChange(layer, 0L, stale, source))))
            GLES30.glDeleteTextures(1, intArrayOf(stale), 0)   // let go while the step still lists it
            val refused = kotlin.test.assertFailsWith<IllegalStateException> {
                e.composeRecordedTile(listOf(GlPaintEngine.OrderedRecordedUnit(1L, source, "normal")))
            }
            kotlin.test.assertEquals("Recorded composition scratch aliases a borrowed owner", refused.message)
            val said = log.readText()
            assertTrue(said.contains("scratch texture $stale (glGen): broke borrowed at start") &&
                said.contains("held now by undo") && said.contains("glIsTexture=true"), said)
            // The refusal let go of only what it made: the source stays.
            assertTrue(GLES30.glIsTexture(source))
        } finally {
            cc.joycreator.joybrush.androidkit.diag.TileIncidents.file = before
        }
    }
}
