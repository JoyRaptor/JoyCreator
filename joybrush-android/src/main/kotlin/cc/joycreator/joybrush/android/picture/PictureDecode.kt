package cc.joycreator.joybrush.android.picture

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns

/**
 * A picture from the phone, read the way a person expects to see it: turned the right way up (a phone photo stores its
 * turn separately), at most [maxSide] on its long side (never enlarged), as a plain software ARGB_8888 bitmap the
 * paint code can read. Off the main thread.
 */
object PictureDecode {

    /** Null when the link cannot be read as a picture. Throws only OutOfMemoryError (the caller says so in words). */
    fun decode(resolver: ContentResolver, uri: Uri, maxSide: Int): Bitmap? {
        val raw = try { if (Build.VERSION.SDK_INT >= 28) viaDecoder(resolver, uri, maxSide) else viaFactory(resolver, uri, maxSide) }
            catch (e: OutOfMemoryError) { throw e } catch (_: Exception) { null } ?: return null
        val plain = if (raw.config == Bitmap.Config.ARGB_8888) raw
            else raw.copy(Bitmap.Config.ARGB_8888, false).also { raw.recycle() }
        val long = maxOf(plain.width, plain.height)
        if (long <= maxSide) return plain
        val s = maxSide.toDouble() / long
        return Bitmap.createScaledBitmap(plain, maxOf(1, (plain.width * s).toInt()), maxOf(1, (plain.height * s).toInt()), true)
            .also { if (it !== plain) plain.recycle() }
    }

    /** The name the picture's app gives it, without its ending ("Beach"), or null. */
    fun name(resolver: ContentResolver, uri: Uri): String? {
        val full = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) { null } ?: uri.lastPathSegment?.substringAfterLast('/')
        return full?.substringBeforeLast('.')?.trim()?.take(40)?.takeIf { it.isNotEmpty() }
    }

    private fun viaDecoder(resolver: ContentResolver, uri: Uri, maxSide: Int): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val long = maxOf(info.size.width, info.size.height)
            if (long > maxSide) {
                val s = maxSide.toFloat() / long
                decoder.setTargetSize(maxOf(1, Math.round(info.size.width * s)), maxOf(1, Math.round(info.size.height * s)))
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            // The paint is sRGB: a wide-colour (Display P3) photo read as it is comes out dull.
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }

    /** Android 7 to 8: sample down while decoding, then apply the photo's stored turn. */
    private fun viaFactory(resolver: ContentResolver, uri: Uri, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888
            if (Build.VERSION.SDK_INT >= 26) inPreferredColorSpace = ColorSpace.get(ColorSpace.Named.SRGB)
        }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val turn = try {
            resolver.openInputStream(uri)?.use { android.media.ExifInterface(it).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL) }
        } catch (_: Exception) { null } ?: android.media.ExifInterface.ORIENTATION_NORMAL
        val t = ExifTurn.of(turn)
        if (!t.mirror && t.degrees == 0) return bmp
        val m = Matrix()
        if (t.mirror) m.postScale(-1f, 1f)
        m.postRotate(t.degrees.toFloat())
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
    }
}
