package cc.joycreator.joybrush.androidkit.io

/**
 * The still-picture file kinds JoyBrush can export (JBX-20). PNG keeps transparency; JPEG does not, and WebP is
 * written lossy here, so both are flattened onto a background first ([flattenOnto]) and a clear pixel becomes paper
 * rather than the black a bare JPEG encoder would make of it.
 */
enum class PictureFormat(val mime: String, val extension: String, val label: String, val keepsTransparency: Boolean) {
    PNG("image/png", ".png", "PNG", true),
    JPEG("image/jpeg", ".jpg", "JPEG", false),
    WEBP("image/webp", ".webp", "WebP", false);

    companion object {
        fun fromName(name: String?): PictureFormat = entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: PNG

        /** Straight (un-premultiplied) ARGB ints laid over [background] (opaque ARGB); a new, fully opaque array. */
        fun flattenOnto(argb: IntArray, background: Int): IntArray {
            val br = background shr 16 and 0xFF; val bg = background shr 8 and 0xFF; val bb = background and 0xFF
            return IntArray(argb.size) { i ->
                val p = argb[i]
                val a = p ushr 24
                if (a == 255) p
                else {
                    fun mix(f: Int, b: Int) = (f * a + b * (255 - a)) / 255
                    (0xFF shl 24) or (mix(p shr 16 and 0xFF, br) shl 16) or (mix(p shr 8 and 0xFF, bg) shl 8) or mix(p and 0xFF, bb)
                }
            }
        }
    }
}
