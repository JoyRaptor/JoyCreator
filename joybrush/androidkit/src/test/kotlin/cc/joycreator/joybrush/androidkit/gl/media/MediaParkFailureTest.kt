package cc.joycreator.joybrush.androidkit.gl.media

import android.opengl.GLES30
import android.os.Build
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.core.media.MediaStores
import cc.joycreator.joybrush.core.media.WaterParkPlan
import cc.joycreator.joybrush.core.paint.Tiles
import java.lang.reflect.InvocationTargetException
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Roadmap L1: the third review's park and ownership findings (tasks/joybrush/reviews/CODEX_REVIEW_WAVE3_20261101.md) were
 * fixed from the source only. Here each failure is injected into the real code on the host GPU stand-in (test
 * `android.opengl.GLES30`: texture names as a driver hands them out, an allocation refused with GL_OUT_OF_MEMORY, a blit
 * that copies nothing and raises an error, and a log of what each blit copied from where to where). Nothing is drawn;
 * who owns which name, and which texture each copy reads and writes, is real.
 *
 * - T1: a sleeping engine's freed names, handed by the driver to another owner, are never deleted again at release.
 * - T2: what a step ran in the park reaches the stores when the atlas is let go, and the park then goes.
 * - T3: a tile whose block has run this step, evicted with 0 or 1 park units free, keeps that step in its stores.
 * - T4: a park chunk whose storage fails, or a copy into the park that fails, is never counted as kept.
 */
class MediaParkFailureTest {
    private val layer = "wet"
    private val key = Tiles.key(1, 0)
    private val side = cc.joycreator.joybrush.core.media.MediaAtlasDraw.SIDE

    @BeforeTest fun freshGpu() { GLES30.reset(); Build.VERSION.SDK_INT = 0 }
    @AfterTest fun putBack() { Build.VERSION.SDK_INT = 29; MediaAtlasPark.units = MediaAtlasPark.DEFAULT_UNITS }

    // ---- reflection into the engine's private state ----
    private fun fieldOf(c: Class<*>, name: String): java.lang.reflect.Field {
        var k: Class<*>? = c
        while (k != null) { try { return k.getDeclaredField(name).also { it.isAccessible = true } } catch (_: NoSuchFieldException) { k = k.superclass } }
        throw NoSuchFieldException(name)
    }
    @Suppress("UNCHECKED_CAST")
    private fun <T> Any.peek(name: String): T = fieldOf(javaClass, name).get(this) as T
    private fun Any.poke(name: String, value: Any?) = fieldOf(javaClass, name).set(this, value)
    private fun Any.callPrivate(name: String, vararg args: Any?): Any? {
        val m = javaClass.declaredMethods.first { it.name == name && it.parameterCount == args.size }.also { it.isAccessible = true }
        try { return m.invoke(this, *args) } catch (x: InvocationTargetException) { throw x.targetException }
    }

    /** An engine whose state is made as [MediaLayerEngine.init] makes it, without compiling a program (none is drawn). */
    private fun media(atlas: Boolean, water: Boolean): MediaLayerEngine {
        val m = MediaLayerEngine(atlasMode = atlas)
        m.poke("w", 3 * side); m.poke("h", 2 * side)
        m.callPrivate("allocate")
        if (atlas) m.poke("atlas", MediaAtlasGl(3, 2, 0))
        if (water) { m.callPrivate("ensureWet"); m.poke("wetRect", floatArrayOf(0f, 0f, 3f * side, 2f * side)) }
        return m
    }

    private fun paint() = GlPaintEngine().also { it.initWith { }; it.addLayer(layer) }

    /** The atlas over [media], placed on [layer] (as MediaAtlas.place leaves it, without loading tiles). */
    private fun atlas(paint: GlPaintEngine, media: MediaLayerEngine): MediaAtlas =
        MediaAtlas(paint, media, renderLook = {}).also { it.poke("layerId", layer) }

    /** A water job running block by block, on step [k] (what MediaLayerEngine.runBlocks sets up; its passes are not run). */
    private fun blockJob(media: MediaLayerEngine, k: Int = 0) {
        val cls = Class.forName("cc.joycreator.joybrush.androidkit.gl.media.MediaLayerEngine\$WaterJob")
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").also { it.isAccessible = true }.get(null)
        val job = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, cls)
        fieldOf(cls, "blocks").set(job, emptyList<Any>())
        fieldOf(cls, "k").setInt(job, k)
        media.poke("job", job)
    }

    private class Half(val p0: Int, val p1: Int, val w0: Int, val w1: Int)
    /** Paint half [p] and water half [w] of [media]: the textures a copy of that half reads. */
    private fun half(media: MediaLayerEngine, p: Int, w: Int): Half {
        val s = media.peek<Array<Any>>("state")[p]; val ws = media.peek<Array<Any>>("wet")[w]
        return Half(s.peek("p0"), s.peek("p1"), ws.peek("w0"), ws.peek("w1"))
    }

    private fun copied(src: Int, dst: Int) = GLES30.blits.any { it[0] == src && it[1] == dst }
    private fun MediaAtlas.parkIfLive(slot: Int, key: Long) { callPrivate("parkIfLive", slot, key) }
    private fun MediaAtlas.parked(): Map<Long, Int> = peek("parked")
    private fun MediaAtlas.parkedNext(): Map<Long, Int> = peek("parkedNext")

    /** A park of 8 units (one chunk) with only [free] of them free. */
    private fun fullPark(a: MediaAtlas, free: Int): MediaWaterPark {
        MediaAtlasPark.units = 8
        val p = MediaWaterPark(1, 8)
        repeat(8 - free) { assertNotNull(p.take()) }
        assertEquals(8, p.capacity)
        a.poke("park", p)
        return p
    }

    /** The tile [key] in slot 0, its block run this step (k = 0): its new state is the next halves, paint 1 and water 1. */
    private fun blockDone(a: MediaAtlas, media: MediaLayerEngine) {
        blockJob(media, 0)
        a.poke("waterDomainKeys", setOf(key))
        a.peek<MutableSet<Long>>("doneThisStep").add(key)
    }

    /** Every paint and water store of [key] was written from the step's NEXT half (state 1, water 1). */
    private fun assertNextHalfInStores(paint: GlPaintEngine, media: MediaLayerEngine, why: String) {
        val next = half(media, 1, 1)
        for ((store, src) in listOf("p0" to next.p0, "p1" to next.p1, "w0" to next.w0, "w1" to next.w1)) {
            val dst = assertNotNull(paint.mediaTile(layer, store, key), "$why: no $store store was written")
            assertTrue(copied(src, dst), "$why: the $store store was not written from the half the step wrote")
        }
    }

    // ---- T1 ----

    private fun sleepThenAnotherOwnerThenRelease(oldestFirst: Boolean) {
        GLES30.reuseOldestFreedFirst = oldestFirst
        val m = media(atlas = false, water = true)
        val made = GLES30.liveTextures()
        m.sleep()
        val freed = made - GLES30.liveTextures()
        assertTrue(freed.containsAll(m.paintTextureNames()), "sleep lets the paint state go")
        // A stroke's new tiles: the driver hands the freed names back, every one of them.
        val other = IntArray(freed.size).also { GLES30.glGenTextures(it.size, it, 0) }.toSet()
        assertEquals(freed, other, "the stand-in must reuse the freed names, or this test proves nothing")
        m.release()
        assertTrue(other.all(GLES30::glIsTexture), "release deleted another owner's texture: ${other.filterNot(GLES30::glIsTexture)}")
        m.release()
        assertTrue(other.all(GLES30::glIsTexture), "a second release deleted another owner's texture")
    }

    @Test fun t1SleepingEngineNeverDeletesNamesTheDriverGaveToAnotherOwner() = sleepThenAnotherOwnerThenRelease(oldestFirst = false)
    @Test fun t1TheSameWhenTheDriverReusesTheOldestFreedNameFirst() = sleepThenAnotherOwnerThenRelease(oldestFirst = true)

    @Test fun t1WokenEngineReleasesOnlyItsOwnNewNames() {
        val m = media(atlas = false, water = true)
        m.sleep()
        val other = IntArray(4).also { GLES30.glGenTextures(it.size, it, 0) }.toSet()
        m.wake()
        val woken = m.paintTextureNames().toSet()
        assertTrue(woken.none { it in other })
        m.release()
        assertTrue(other.all(GLES30::glIsTexture), "release after wake deleted another owner's texture")
        assertTrue(woken.none(GLES30::glIsTexture), "release after wake leaked the woken state")
    }

    @Test fun t1AStateThatFailedToBeMadeOwnsNothingAtRelease() {
        val m = MediaLayerEngine(atlasMode = false)
        m.poke("w", side); m.poke("h", side)
        GLES30.outOfMemoryAt = 4   // the second half's first plane
        val refused = runCatching { m.callPrivate("allocate") }.exceptionOrNull()
        assertTrue(refused is cc.joycreator.joybrush.androidkit.gl.GraphicsMemoryException, "allocation was not refused: $refused")
        assertTrue(GLES30.liveTextures().isEmpty(), "a half-made state leaked: ${GLES30.liveTextures()}")
        val other = IntArray(3).also { GLES30.glGenTextures(it.size, it, 0) }.toSet()
        m.release()
        assertTrue(other.all(GLES30::glIsTexture), "release of a failed state deleted another owner's texture")
    }

    // ---- T4: allocation ----

    @Test fun t4AParkChunkWhoseStorageFailsIsAllOrNothing() {
        for (plane in 1..WaterParkPlan.Plane.entries.size) {
            GLES30.reset()
            val park = MediaWaterPark(1, 16)
            GLES30.outOfMemoryAt = plane
            assertNull(park.take(), "plane $plane failed: no unit")
            assertEquals(0, park.capacity, "plane $plane failed: half a chunk was kept")
            assertTrue(GLES30.liveTextures().isEmpty(), "plane $plane failed: the chunk's other planes leaked ${GLES30.liveTextures()}")
            assertNotNull(park.take(), "the park grows once memory is back")
            assertEquals(8, park.capacity)
            park.release()
            assertTrue(GLES30.liveTextures().isEmpty())
        }
    }

    @Test fun t4ARunningTileWhoseParkCannotBeMadeLeavesThroughItsStores() {
        val paint = paint(); val m = media(atlas = true, water = true); val a = atlas(paint, m)
        MediaAtlasPark.units = 8
        blockDone(a, m)
        val before = GLES30.liveTextures()
        GLES30.outOfMemoryAt = 3
        a.parkIfLive(0, key)
        assertTrue(a.parked().isEmpty() && a.parkedNext().isEmpty(), "a park with no storage was counted as holding the tile")
        assertTrue((GLES30.liveTextures() - before).all { t -> MediaStores.PAYLOAD.any { paint.mediaTile(layer, it, key) == t } },
            "the failed chunk leaked")
        assertNextHalfInStores(paint, m, "park storage failed")
    }

    // ---- T4: copy ----

    @Test fun t4AFailedCopyIntoTheParkIsNotKept() {
        val paint = paint(); val m = media(atlas = true, water = true); val a = atlas(paint, m)
        MediaAtlasPark.units = 8
        a.peek<cc.joycreator.joybrush.core.media.MediaAtlasWater>("water").touched(listOf(key), 0L)
        GLES30.failBlitAt = 3   // the third of the seven planes
        a.parkIfLive(0, key)
        assertTrue(a.parked().isEmpty(), "a tile whose copy into the park failed was counted as parked")
        val park = a.peek<MediaWaterPark>("park")
        assertEquals(0, park.used, "the failed copy's unit was not given back")
        assertEquals(0, a.parkedTotal)
        // And the same tile parks once the copy works.
        GLES30.blits.clear()
        a.parkIfLive(0, key)
        val unit = assertNotNull(a.parked()[key], "a good copy parks the tile")
        assertEquals(1, park.used)
        assertTrue(copied(half(m, 0, 0).p0, park.texture(unit, WaterParkPlan.Plane.P0)))
    }

    @Test fun t4AFailedCopyOfTheStepsNextHalfKeepsItInTheStores() {
        val paint = paint(); val m = media(atlas = true, water = true); val a = atlas(paint, m)
        val park = fullPark(a, free = 2)
        blockDone(a, m)
        GLES30.failBlitAt = 7 + 2   // the next half's second plane (the current half is 7 copies)
        a.parkIfLive(0, key)
        assertTrue(a.parked().isEmpty() && a.parkedNext().isEmpty(), "a failed copy was counted as kept")
        assertEquals(6, park.used, "the units of a failed copy were not given back")
        assertNextHalfInStores(paint, m, "the next half's copy failed")
    }

    // ---- T3 ----

    private fun exhausted(free: Int) {
        val paint = paint(); val m = media(atlas = true, water = true); val a = atlas(paint, m)
        val park = fullPark(a, free)
        blockDone(a, m)
        a.parkIfLive(0, key)
        assertTrue(a.parked().isEmpty() && a.parkedNext().isEmpty(), "$free free: the tile cannot be parked whole")
        assertEquals(8 - free, park.used, "$free free: a unit taken for the tile was not given back")
        assertNextHalfInStores(paint, m, "$free park units free")
    }

    @Test fun t3AFullParkKeepsTheStepAlreadyRunInTheStores() = exhausted(free = 0)
    @Test fun t3AParkWithOneUnitFreeKeepsTheStepAlreadyRunInTheStores() = exhausted(free = 1)

    // ---- T3 with room, then T2 ----

    @Test fun t2T3TwoUnitsParkBothHalvesAndTheStepReachesTheStoresWhenTheAtlasIsLetGo() {
        val paint = paint(); val m = media(atlas = true, water = true); val a = atlas(paint, m)
        val park = fullPark(a, free = 2)
        blockDone(a, m)
        a.parkIfLive(0, key)
        val current = assertNotNull(a.parked()[key]); val next = assertNotNull(a.parkedNext()[key])
        assertEquals(8, park.used)
        val now = half(m, 0, 0); val then = half(m, 1, 1)
        assertTrue(copied(now.p0, park.texture(current, WaterParkPlan.Plane.P0)) && copied(then.p0, park.texture(next, WaterParkPlan.Plane.P0)))
        assertTrue(copied(then.w1, park.texture(next, WaterParkPlan.Plane.W1)))
        assertNull(paint.mediaTile(layer, "p0", key), "parked whole: nothing went to the stores yet")
        // The step ends: the next half becomes the tile's state, held only in the park.
        m.blockHost!!.stepDone(0)
        assertEquals(next, a.parked()[key]); assertTrue(a.parkedNext().isEmpty())
        assertEquals(7, park.used, "the old half's unit goes back at the flip")
        // The job ends and the water stops; the atlas is let go (idle, layer switch): what ran in the park is published first.
        m.poke("job", null); m.poke("wetRect", null)
        GLES30.blits.clear()
        val parkTextures = WaterParkPlan.Plane.entries.associateWith { park.texture(next, it) }
        a.release()
        for (store in MediaStores.ALL) {
            val plane = WaterParkPlan.Plane.valueOf(store.uppercase())
            val dst = assertNotNull(paint.mediaTile(layer, store, key), "the parked step never reached the $store store")
            assertTrue(copied(parkTextures.getValue(plane), dst), "the $store store was not written from the park")
        }
        assertNull(a.peek<MediaWaterPark?>("park"), "the park outlived the atlas")
        assertTrue(parkTextures.values.none(GLES30::glIsTexture), "the park's textures leaked")
    }
}
