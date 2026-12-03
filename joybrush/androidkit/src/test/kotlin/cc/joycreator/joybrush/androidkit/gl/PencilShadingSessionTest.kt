package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import cc.joycreator.joybrush.core.media.MediaRoom
import cc.joycreator.joybrush.core.media.MediaStores
import kotlin.random.Random
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * The owner's Note 20 session (2026-11-28, cloud job 01): Proto Pencil a little bigger, ~15 strokes, then long back-and-forth
 * shading. Runs the real engine's media copy-on-write against the host GPU stand-in (test `android.opengl.GLES30`), which keeps
 * texture names as a driver does, so a texture let go while in use comes back as another tile's.
 */
class PencilShadingSessionTest {
    private val layer = "layer-1"
    private val pencil = listOf("p0", "paper")

    @BeforeTest fun freshGpu() = GLES30.reset()

    private fun engine(roomTiles: Int, undoMb: Long = 192) = GlPaintEngine(undoBudgetBytes = undoMb shl 20).also {
        it.initWith { }
        it.addLayer(layer)
        it.mediaBudgetBytes = roomTiles.toLong() * (pencil.sumOf { s -> MediaStores.tileBytes(256, s).toLong() } + MediaStores.tileBytes(256, MediaStores.GROUND))
    }

    private fun key(x: Int, y: Int): Long = (x.toLong() shl 32) or (y.toLong() and 0xffffffffL)

    /** No texture is in two places, and every tile's texture still exists. */
    private fun assertTilesSound(e: GlPaintEngine, where: String) {
        val owner = HashMap<Int, String>()
        val live = GLES30.liveTextures()
        for (store in pencil + MediaStores.GROUND + e.mediaLook) for (k in e.mediaTileKeys(layer, store)) {
            val tex = e.mediaTile(layer, store, k) ?: continue
            assertTrue(tex in live, "$where: $store tile $k on texture $tex, which is gone")
            owner.put(tex, "$store $k")?.let { fail("$where: texture $tex is both $it and $store $k") }
        }
    }

    /**
     * One media frame as the atlas writes it (MediaAtlas.writeTiles): the ground of first-touched tiles, then the pencil's
     * stores and its look. Sometimes the window load finds a look moved and drops that payload (requirement 5's net).
     */
    private fun frame(e: GlPaintEngine, keys: List<Long>, rnd: Random) {
        val firstTouch = keys.filter { e.mediaTile(layer, MediaStores.GROUND, it) == null }
        try {
            if (firstTouch.isNotEmpty()) e.writableMediaTiles(layer, firstTouch, listOf(MediaStores.GROUND))
            e.writableMediaTiles(layer, keys, pencil + e.mediaLook)
        } catch (_: MediaRoomException) { } catch (_: GraphicsMemoryException) { }
        if (rnd.nextInt(6) == 0) {
            val k = keys.random(rnd)
            e.distrustLooks(layer, listOf(k))
            e.dropStalePayload(layer, listOf(k))
        }
    }

    private fun session(seed: Int, roomTiles: Int, strokes: Int, undoMb: Long = 192): GlPaintEngine {
        val rnd = Random(seed)
        val e = engine(roomTiles, undoMb)
        var window = (0..5).flatMap { x -> (0..3).map { y -> key(x, y) } }
        e.mediaRoomKeep = { _, _ -> window }
        for (s in 0 until strokes) {
            // Back and forth over a band, now and then moving on, as shading does.
            val x0 = (s / 6) % 12
            window = (x0..x0 + 5).flatMap { x -> (0..3).map { y -> key(x, y) } }
            e.beginMediaStroke()
            try {
                repeat(20) { f ->
                    val x = x0 + if ((f / 5) % 2 == 0) f % 5 else 4 - f % 5
                    val y = rnd.nextInt(3)
                    frame(e, listOf(key(x, y), key(x + 1, y), key(x, y + 1), key(x + 1, y + 1)), rnd)
                }
            } finally {
                try { e.endMediaStroke() } catch (x: IllegalArgumentException) { fail("seed $seed stroke $s: ${x.message}", x) }
            }
            assertTilesSound(e, "seed $seed stroke $s")
            // After the lift the atlas writes back what it still owes, outside any stroke (it joins the newest step).
            if (rnd.nextInt(2) == 0) try { frame(e, window.shuffled(rnd).take(4), rnd) } catch (x: IllegalArgumentException) { fail("seed $seed write-back $s: ${x.message}", x) }
            assertTilesSound(e, "seed $seed write-back $s")
            when (rnd.nextInt(12)) { 0 -> e.undoStep(); 1 -> { e.undoStep(); e.redoStep() } }
            assertTilesSound(e, "seed $seed undo $s")
        }
        return e
    }

    @Test fun longShadingNeverOwnsATextureTwice() {
        for (seed in 1..40) session(seed, roomTiles = 30, strokes = 60).also { assertTrue(it.mediaTilesSet > 0, "the room filled and old paint set") }
    }

    @Test fun longShadingWithASmallUndoNeverOwnsATextureTwice() {
        for (seed in 1..20) session(seed, roomTiles = 100_000, strokes = 60, undoMb = 24)
        for (seed in 1..20) session(seed, roomTiles = 30, strokes = 60, undoMb = 24)
    }

    @Test fun longShadingOnAPhoneShortOfGraphicsMemoryNeverOwnsATextureTwice() {
        for (seed in 1..20) { GLES30.reset(); GLES30.failOneIn = 40; session(seed, roomTiles = 100_000, strokes = 60) }
        for (seed in 1..20) { GLES30.reset(); GLES30.failOneIn = 40; session(seed, roomTiles = 30, strokes = 60, undoMb = 24) }
    }

    @Test fun longShadingWithRoomToSpareNeverOwnsATextureTwice() {
        for (seed in 1..20) session(seed, roomTiles = 100_000, strokes = 60)
    }

    /** Shading that wanders across the page: what the room holds after each stroke. */
    private fun heldAfterEachStroke(e: GlPaintEngine, strokes: Int): List<Long> {
        val rnd = Random(7)
        val held = ArrayList<Long>()
        for (s in 0 until strokes) {
            val x0 = s * 2
            val window = (x0..x0 + 5).flatMap { x -> (0..3).map { y -> key(x, y) } }
            e.mediaRoomKeep = { _, _ -> window }
            e.beginMediaStroke()
            repeat(20) { f -> val x = x0 + f % 5; val y = rnd.nextInt(3); frame(e, listOf(key(x, y), key(x + 1, y), key(x, y + 1), key(x + 1, y + 1)), rnd) }
            e.endMediaStroke()
            held += e.mediaResidentBytes()
        }
        return held
    }

    @Test fun aLongDryMediaSessionLevelsOffAtTheRoom() {
        val e = engine(roomTiles = 40)
        val held = heldAfterEachStroke(e, 80)
        assertTrue(held.all { it <= e.mediaBudgetBytes }, "never past the room: ${held.max() shr 20} of ${e.mediaBudgetBytes shr 20} MB")
        assertTrue(held.takeLast(40).max() - held.takeLast(40).min() <= MediaRoom.slack(e.mediaBudgetBytes) + 4L * (2 * MediaStores.tileBytes(256) + MediaStores.tileBytes(256, MediaStores.GROUND)),
            "levels off: the last 40 strokes hold about the same")
        assertTrue(e.mediaTilesSet > 0, "old pencil paint set to make the room")
    }

    @Test fun withoutARoomTheSameSessionNeverLetsGo() {
        // What the Note 20 had: the engine's default, no ceiling. Held only grows (the canvas now always sets the room).
        val e = GlPaintEngine().also { it.initWith { }; it.addLayer(layer) }
        assertEquals(Long.MAX_VALUE, e.mediaBudgetBytes)
        val held = heldAfterEachStroke(e, 80)
        assertTrue(held.zipWithNext().all { (a, b) -> b >= a } && held.last() > 4 * held.first(), "grows without end")
        assertEquals(0, e.mediaTilesSet)
    }
}
