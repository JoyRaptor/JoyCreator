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

    /**
     * EVD-p: [region] of the drawing (null: the active board's) as one still file, written straight from the
     * renderer's bands: PNG through [CanvasPng.encodeRegion], JPEG and WebP into one bitmap a band at a time, with no
     * PNG in between. So a 4096 x 4096 page is a 64 MiB bitmap and a 40 MiB band, not a PNG decoded back into two
     * bitmaps and two pixel arrays.
     */
    fun encodeRegion(contents: JbContents, region: cc.joycreator.joybrush.core.doc.RectPx?, includePaper: Boolean,
        format: PictureFormat, onWarning: (String) -> Unit = {}): ByteArray {
        if (format.keepsTransparency) return CanvasPng.encodeRegion(contents, region, includePaper, onWarning = onWarning)
        var bmp: Bitmap? = null
        try {
            var band = IntArray(0)
            CanvasPng.renderStrips(contents, region, includePaper, onWarning = onWarning) { rect, y0, rows, rgba ->
                val b = bmp ?: Bitmap.createBitmap(rect.w, rect.h, Bitmap.Config.ARGB_8888).also { bmp = it }
                val n = rect.w * rows
                if (band.size < n) band = IntArray(n)
                PictureFormat.flattenRgbaOnto(rgba, n, Color.WHITE, band)
                b.setPixels(band, 0, rect.w, 0, y0, rect.w, rows)
            }
            val out = bmp ?: throw JbArchiveException("an empty area has no picture to export")
            return compress(out, format)
        } finally { bmp?.recycle() }
    }

    private fun compress(out: Bitmap, format: PictureFormat): ByteArray {
        val kind = when {
            format == PictureFormat.JPEG -> Bitmap.CompressFormat.JPEG
            Build.VERSION.SDK_INT >= 30 -> Bitmap.CompressFormat.WEBP_LOSSY
            else -> @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
        }
        return java.io.ByteArrayOutputStream().also {
            if (!out.compress(kind, quality(format), it)) throw JbArchiveException("the ${format.label} file could not be written")
        }.toByteArray()
    }

    override fun reencode(png: ByteArray, format: PictureFormat): ByteArray {
        if (format.keepsTransparency) return png
        val src = BitmapFactory.decodeByteArray(png, 0, png.size)
            ?: throw JbArchiveException("the picture could not be prepared as ${format.label}")
        try {
            val px = IntArray(src.width * src.height)
            src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
            val flat = PictureFormat.flattenOnto(px, Color.WHITE)
            val out = Bitmap.createBitmap(flat, src.width, src.height, Bitmap.Config.ARGB_8888)
            try { return compress(out, format) } finally { out.recycle() }
        } finally { src.recycle() }
    }
}
