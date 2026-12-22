package cc.joycreator.joybrush.android.picture

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log

/**
 * A picture from the phone, read the way a person expects to see it: turned the right way up (a phone photo stores its
 * turn separately), at most [maxSide] on its long side (never enlarged), as a plain software ARGB_8888 bitmap the
 * paint code can read. Off the main thread.
 */
object PictureDecode {

    /** Null when the link cannot be read as a picture. Throws only OutOfMemoryError (the caller says so in words). */
    fun decode(resolver: ContentResolver, uri: Uri, maxSide: Int): Bitmap? {
        // JBO-5: the decoder can fail on a picture far bigger than asked for (it may read it whole first); the older reader
        // skips pixels as it reads, so it gets a second try before the person is told no.
        val first = if (Build.VERSION.SDK_INT >= 28) try { viaDecoder(resolver, uri, maxSide) }
            catch (e: Throwable) { if (e !is Exception && e !is OutOfMemoryError) throw e; Log.w("JoyBrushImport", "picture not decoded, trying the smaller reader: $e"); null } else null
        val raw = first ?: try { viaFactory(resolver, uri, maxSide) }
            catch (e: OutOfMemoryError) { throw e } catch (e: Exception) { Log.w("JoyBrushImport", "picture not read: $e"); null } ?: return null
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
        }

    /** Android 7 to 8: sample down while decoding, then apply the photo's stored turn. */
    private fun viaFactory(resolver: ContentResolver, uri: Uri, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
        val bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
        val turn = try {
            resolver.openInputStream(uri)?.use { android.media.ExifInterface(it).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL) }
        } catch (_: Exception) { null } ?: android.media.ExifInterface.ORIENTATION_NORMAL
        val m = Matrix()
        when (turn) {
            android.media.ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
            android.media.ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
            android.media.ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
            android.media.ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
            android.media.ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
            else -> return bmp
        }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
    }
}
