package cc.joycreator.joybrush.androidkit.gl

import android.opengl.GLES30

/**
 * DRG-e GPU fault (Note 9 queue 344, 12-11): breadcrumbs for a GPU that dies with no Java trace. The app was killed in front
 * after "IOCTL_KGSL_GPU_COMMAND failed: errno 35" (the GPU context invalidated) and nothing of ours said how far the work got.
 *
 * While [on] (debug bench only: JbCanvasView.benchTileCheckpoints, set by the lineParity bench), each checkpoint flushes the
 * queued GL work to the GPU, reads the GL error and logs one line under [TAG] (JoyBrushTiles): a live stroke's paint pass,
 * the stroke's commit, a line edit's fresh lines and each of its tile batches. The last such line before a death is where
 * the GPU was. Reading the error clears it, so it is a bench tool, never on in the app. Off: one volatile read per checkpoint,
 * no string is built.
 */
internal class TileCheckpoints {
    @Volatile var on = false
    /** Where the lines go: the log (a host test listens here instead). */
    var log: (String) -> Unit = { android.util.Log.i(TAG, it) }

    /** Flush, read the GL error and log [say] (built only when [on]). */
    inline fun mark(say: () -> String) { if (on) flushAndLog(say()) }

    @PublishedApi internal fun flushAndLog(said: String) {
        GLES30.glFlush()
        val error = GLES30.glGetError()
        log(if (error == GLES30.GL_NO_ERROR) "$said; GL ok" else "$said; GL error 0x${Integer.toHexString(error)}")
    }

    companion object { const val TAG = "JoyBrushTiles" }
}
