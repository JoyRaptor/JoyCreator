package cc.joycreator.joybrush.android.timelapse

import java.io.File

/**
 * JB-TIMELAPSE: the app's film writer, which this module cannot see; the app installs it at start-up (as
 * [cc.joycreator.joybrush.android.JbScreenRecorder]'s host). Without one a time-lapse can be seen but not saved.
 */
object JbFilmMaker {
    interface Pictures {
        /** Picture [i] as ARGB, width x height of it. */
        fun at(i: Int): IntArray
        /** False to stop: nothing is left of the film then. */
        fun goOn(done: Float): Boolean
    }

    interface Host {
        /** Writes a silent mp4 to [out]: picture `i` for `times[i]` of the film's [fps] a second. Not on the main thread; throws. */
        @Throws(java.io.IOException::class)
        fun film(out: File, w: Int, h: Int, fps: Int, times: IntArray, pictures: Pictures)
    }

    @Volatile private var host: Host? = null
    @JvmStatic fun install(h: Host?) { host = h }
    internal fun installed(): Host? = host
}
