package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30
import android.os.Build
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * DRG-e family (stale owner): a layer thumbnail of a new size deletes the old thumbnail texture and makes a new one. When
 * the driver refuses the new one's storage, newTexture deletes that too and throws, and `thumbTex` still named the OLD,
 * deleted texture. The next glGen hands that name to someone else while the engine's owner list (thumbTex is in
 * protectedRecordedTextureHandles, the set the recorded replay and composition take as borrowed) still claims it: exactly
 * "Recorded composition scratch aliases a borrowed owner". Delete, glGen the freed names, and no owner may still hold one.
 */
class ThumbnailTextureOwnershipTest {
    private val layer = "layer-1"

    @BeforeTest fun freshGpu() { GLES30.reset(); Build.VERSION.SDK_INT = 0 }
    @AfterTest fun putBackTheSdk() { Build.VERSION.SDK_INT = 29 }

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
        GlPaintEngine::class.java.getDeclaredField("tileProg").also { it.isAccessible = true }.set(e, stubProgram())
    }

    private fun thumbTex(e: GlPaintEngine) = GlPaintEngine::class.java.getDeclaredField("thumbTex").also { it.isAccessible = true }.getInt(e)

    @Test fun aThumbnailWhoseNewStorageIsRefusedHoldsNoDeletedName() {
        val e = engine()
        e.renderThumbnail(layer, 1024, 1024, 8, 8)
        val old = thumbTex(e)
        assertTrue(old != 0, "precondition: the first thumbnail made its texture")
        // A bigger thumbnail: the old texture is deleted, and the new one's storage is refused.
        GLES30.outOfMemoryAt = 1
        assertFailsWith<GraphicsMemoryException> { e.renderThumbnail(layer, 1024, 1024, 16, 16) }
        // The driver gives the freed names out again.
        val reissued = IntArray(4).also { GLES30.glGenTextures(it.size, it, 0) }.toSet()
        assertTrue(old in reissued, "precondition: the old thumbnail name was deleted and comes back from glGen ($reissued)")
        val held = e.protectedRecordedTextureHandles()
        assertTrue(reissued.none { it in held },
            "an owner list still holds a reissued name: ${reissued.filter { it in held }} (thumbTex ${thumbTex(e)})")
    }
}
