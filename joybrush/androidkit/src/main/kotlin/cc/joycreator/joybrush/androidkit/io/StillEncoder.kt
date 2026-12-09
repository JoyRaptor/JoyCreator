package cc.joycreator.joybrush.androidkit.io

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Build
import cc.joycreator.joybrush.core.chrome.BoardExportLayout as Export

/** Turns the finished PNG of a picture into another still file type. A seam so JVM tests need no Android bitmaps. */
fun interface StillEncoder {
    fun reencode(png: ByteArray, format: PictureFormat): ByteArray
}

/** The file type a board export format writes, null for the formats that are not one picture. */
fun Export.Format.pictureFormat(): PictureFormat? = when (this) {
    Export.Format.PNG -> PictureFormat.PNG
    Export.Format.JPEG -> PictureFormat.JPEG
    Export.Format.WEBP -> PictureFormat.WEBP
    else -> null
}

/**
 * JPEG and WebP keep no transparency here, so clear parts are flattened onto white (the one flatten, [PictureFormat.flattenOnto];
 * the paper, when included, is already in the PNG). JPEG 92, WebP lossy 90: one fixed default each.
 */
object AndroidStillEncoder : StillEncoder {
    fun quality(format: PictureFormat) = if (format == PictureFormat.JPEG) 92 else 90

    override fun reencode(png: ByteArray, format: PictureFormat): ByteArray {
        if (format.keepsTransparency) return png
        val src = BitmapFactory.decodeByteArray(png, 0, png.size)
            ?: throw JbArchiveException("the picture could not be prepared as ${format.label}")
        try {
            val px = IntArray(src.width * src.height)
            src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
            val flat = PictureFormat.flattenOnto(px, Color.WHITE)
            val out = Bitmap.createBitmap(flat, src.width, src.height, Bitmap.Config.ARGB_8888)
            try {
                val kind = when {
                    format == PictureFormat.JPEG -> Bitmap.CompressFormat.JPEG
                    Build.VERSION.SDK_INT >= 30 -> Bitmap.CompressFormat.WEBP_LOSSY
                    else -> @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
                }
                return java.io.ByteArrayOutputStream().also {
                    if (!out.compress(kind, quality(format), it)) throw JbArchiveException("the ${format.label} file could not be written")
                }.toByteArray()
            } finally { out.recycle() }
        } finally { src.recycle() }
    }
}
