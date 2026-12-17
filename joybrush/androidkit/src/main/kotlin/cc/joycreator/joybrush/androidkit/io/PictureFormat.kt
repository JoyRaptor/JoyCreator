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
        /**
         * EVD-p: [count] straight RGBA8 pixels from [rgba] flattened onto [background] into [into] as opaque ARGB, the
         * same arithmetic as [flattenOnto], for a band of a big JPEG or WebP written straight into its bitmap.
         */
        fun flattenRgbaOnto(rgba: ByteArray, count: Int, background: Int, into: IntArray) {
            val br = background shr 16 and 0xFF; val bg = background shr 8 and 0xFF; val bb = background and 0xFF
            for (i in 0 until count) {
                val o = i * 4
                val r = rgba[o].toInt() and 0xFF; val g = rgba[o + 1].toInt() and 0xFF
                val b = rgba[o + 2].toInt() and 0xFF; val a = rgba[o + 3].toInt() and 0xFF
                into[i] = if (a == 255) (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                else (0xFF shl 24) or (((r * a + br * (255 - a)) / 255) shl 16) or
                    (((g * a + bg * (255 - a)) / 255) shl 8) or ((b * a + bb * (255 - a)) / 255)
            }
        }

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
