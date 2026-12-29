package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import cc.joycreator.joybrush.androidkit.brush.PackagedBrushGrains
import cc.joycreator.joybrush.core.brush.ImageMask
import cc.joycreator.joybrush.core.brush.SampleCoverage

/** PRV-a: small pictures of the pictures a brush is made of (its tips, its second tip, its texture), as the brush prints them. */
internal object TipPictures {
    /** [png] as the ink it leaves, no bigger than [side]; null when it is no picture. Not on the main thread: tips may be large. */
    fun print(png: ByteArray, side: Int, ink: Int, coverage: SampleCoverage = SampleCoverage.alpha, invert: Boolean = false): Bitmap? = try {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, size)
        var step = 1
        while (maxOf(size.outWidth, size.outHeight) / (step * 2) >= side) step *= 2
        val src = BitmapFactory.decodeByteArray(png, 0, png.size, BitmapFactory.Options().apply {
            inSampleSize = step; inPremultiplied = false; inScaled = false
        })
        if (src == null) null else {
            val px = IntArray(src.width * src.height)
            src.getPixels(px, 0, src.width, 0, 0, src.width, src.height)
            val mask = ImageMask.fromArgb(src.width, src.height, px, coverage, invert)
            val ink8 = mask.bytes(); val rgb = ink and 0xFFFFFF
            for (i in px.indices) px[i] = ((ink8[i].toInt() and 255) shl 24) or rgb
            Bitmap.createBitmap(px, src.width, src.height, Bitmap.Config.ARGB_8888)
        }
    } catch (_: Exception) { null }

    /** A texture that comes with the app, by its file name. */
    fun grain(fileName: String, side: Int): Bitmap? = try {
        val png = cc.joycreator.joybrush.androidkit.io.PackagedAssets.open("/joybrush/assets/grain/$fileName")?.use { it.readBytes() }
        png?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }?.let { b ->
            val s = minOf(side, b.width, b.height)   // a piece at its own size: shrunk, a fine texture is only grey
            Bitmap.createBitmap(b, 0, 0, s, s)
        }
    } catch (_: Exception) { null }
}

/** One of [TipPictures] on the drawer: a rounded square with the picture whole inside it. Info, not a button. */
internal class TipPictureView(context: Context, private val ground: Int, private val whole: Boolean) : View(context) {
    var picture: Bitmap? = null
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val clip = Path()
    private val box = RectF()

    override fun onDraw(canvas: Canvas) {
        val d = resources.displayMetrics.density
        box.set(0f, 0f, width.toFloat(), height.toFloat())
        paint.color = ground
        canvas.drawRoundRect(box, 6 * d, 6 * d, paint)
        val b = picture ?: return
        clip.rewind(); clip.addRoundRect(box, 6 * d, 6 * d, Path.Direction.CW)
        canvas.save(); canvas.clipPath(clip)
        val pad = if (whole) 3 * d else 0f
        val k = minOf((width - 2 * pad) / b.width, (height - 2 * pad) / b.height)
        val w = b.width * k; val h = b.height * k
        box.set((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
        paint.color = -1
        canvas.drawBitmap(b, null, box, paint)
        canvas.restore()
    }
}
