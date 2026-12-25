package cc.joycreator.joybrush.androidkit.gl.media

/**
 * Whether a paint stroke has the memory it asks for. A phone that looks full may be full of what this app has finished with (the
 * bytes of a save just written, old pictures) and Android has not collected yet: on a small phone watercolour was refused over
 * 347 MB of it (paint hunt, 2026-12-24). So before a stroke is refused that is cleared once and the phone is asked again. It
 * costs a pause of up to some tenths of a second, and only where the stroke would have been lost.
 */
object PaintRoom {
    /** Less than this in use on the app's own heap is not worth a pause: clearing it could not make the room. */
    const val WORTH_CLEARING = 48L * 1024 * 1024

    /** [fits]: asks the phone as it is now. [inUse]: the app's own heap in use, bytes. [clear]: collects what is finished with. */
    fun find(fits: () -> Boolean, inUse: () -> Long, clear: () -> Unit): Boolean {
        if (fits()) return true
        if (inUse() < WORTH_CLEARING) return false
        clear()
        return fits()
    }

    /** [find] on this phone. */
    fun find(fits: () -> Boolean): Boolean = find(fits, ::heapInUse) {
        val t0 = android.os.SystemClock.uptimeMillis(); val before = heapInUse()
        Runtime.getRuntime().gc()
        android.util.Log.i("JoyBrushMediaMemory", "cleared before refusing a stroke: ${(before - heapInUse()) shr 20} MB in ${android.os.SystemClock.uptimeMillis() - t0} ms")
    }

    fun heapInUse(): Long = Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }
}
