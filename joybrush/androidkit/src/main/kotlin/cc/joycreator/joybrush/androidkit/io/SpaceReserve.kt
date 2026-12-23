package cc.joycreator.joybrush.androidkit.io

import java.io.File
import java.io.FileOutputStream

/**
 * A little room kept back beside the drawing for the day the phone is full. A save writes a whole new file before the
 * old one goes, so on a full phone it fails, and if Android then closes the app the marks since the last save are gone.
 * Letting go of this file makes room for that one save.
 */
object SpaceReserve {
    private const val NAME = "space.reserve"
    /**
     * Android keeps a margin from apps (over 80 MB on the test emulator), so a full phone reads 0 free above it and
     * what is let go here all becomes room. Spare over the drawing is for whatever else has dipped into that margin.
     */
    private const val SPARE = 64L shl 20
    private const val MOST = 512L shl 20
    /** Never kept unless this much would still be free: the reserve must not be what fills the phone. */
    private const val LEFT_FREE = 300L shl 20

    fun file(drawing: File): File = File(drawing.parentFile, NAME)

    /** Room for one more save of [drawing], and a quarter over. Never throws. */
    fun keep(drawing: File, usable: Long = drawing.parentFile?.usableSpace ?: 0L) {
        val reserve = file(drawing)
        try {
            val wanted = (drawing.length() * 5 / 4 + SPARE).coerceAtMost(MOST)
            // Enough while it covers the drawing and half the spare: a drawing growing by a little does not rewrite it.
            if (reserve.length() >= wanted - SPARE / 2 || usable + reserve.length() < wanted + LEFT_FREE) return
            // Written, not just sized: a sparse file holds no room.
            FileOutputStream(reserve).use { out ->
                val block = ByteArray(1 shl 20)
                var left = wanted
                while (left > 0) { val n = minOf(left, block.size.toLong()).toInt(); out.write(block, 0, n); left -= n }
                out.fd.sync()
            }
        } catch (_: Exception) {
            reserve.delete()
        }
    }

    /** True when there was room to give back. */
    fun release(drawing: File): Boolean = file(drawing).delete()
}
