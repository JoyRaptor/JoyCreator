package cc.joycreator.joybrush.android.text

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil

/**
 * GOTO-d (12-17): plain letters for the Text tool, beside TextLab's looks: the person's words in one of the phone's own
 * font families, in the brush colour, see-through around them. Drawn here (no TextLab needed), so a text layer can be
 * drawn again the same way whenever its words change.
 */
object PlainLetters {

    /** A font family the phone always has. [key] is what a text layer keeps; [name] is what the person reads. */
    class Family(val key: String, val name: String, val label: String)

    val families = listOf(
        Family("sans-serif", "Sans", "Sans: clean, plain letters"),
        Family("serif", "Serif", "Serif: book letters with small feet"),
        Family("sans-serif-condensed", "Narrow", "Narrow: tall, close-set letters for labels"),
        Family("monospace", "Mono", "Mono: typewriter letters, every one the same width"),
        Family("casual", "Hand", "Hand: friendly, hand-lettered look"),
        Family("cursive", "Script", "Script: joined-up handwriting"),
    )

    fun family(key: String?): Family = families.firstOrNull { it.key == key } ?: families.first()

    fun typeface(key: String?): Typeface = Typeface.create(family(key).key, Typeface.NORMAL)

    /** A picture of words and the letter size it was really drawn at, px to the em. */
    class Drawn(val picture: Bitmap, val letterPx: Double)

    /** [render] at [letterPx], or smaller when that picture would be too big for the phone (the caller shows it larger). */
    fun fit(words: String, familyKey: String?, argb: Int, letterPx: Double, wrapEm: Double?): Drawn? {
        var px = letterPx
        while (px >= letterPx / 5) { render(words, familyKey, argb, px, wrapEm)?.let { return Drawn(it, px) }; px *= 0.8 }
        return null
    }

    /**
     * [words] at [letterPx] px to the em in [argb], one line per typed line and wrapped between words at [wrapEm] letter
     * sizes (null: never), with room around so that no part of a letter is cut, whatever the script: marks stacked over and
     * under it, a swash, an emoji. Null when there is nothing to draw or the picture would be too big for the phone.
     */
    fun render(words: String, familyKey: String?, argb: Int, letterPx: Double, wrapEm: Double? = null): Bitmap? {
        var room = 0.5
        while (true) {
            val b = renderWith(words, familyKey, argb, letterPx, wrapEm, room) ?: return null
            if (room >= 4.0 || !touchesTheEdge(b)) return b
            b.recycle(); room *= 2
        }
    }

    /** The box of everything drawn in [b], px; null when it is blank. */
    fun inkBox(b: Bitmap): cc.joycreator.joybrush.core.doc.RectPx? {
        val row = IntArray(b.width)
        var x0 = b.width; var y0 = -1; var x1 = -1; var y1 = -1
        for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            val first = row.indexOfFirst { it ushr 24 != 0 }
            if (first < 0) continue
            if (y0 < 0) y0 = y
            y1 = y; x0 = minOf(x0, first); x1 = maxOf(x1, row.indexOfLast { it ushr 24 != 0 })
        }
        return if (x1 < 0) null else cc.joycreator.joybrush.core.doc.RectPx(x0, y0, x1 - x0 + 1, y1 - y0 + 1)
    }

    private fun touchesTheEdge(b: Bitmap): Boolean {
        val row = IntArray(b.width); val col = IntArray(b.height)
        for (y in intArrayOf(0, b.height - 1)) { b.getPixels(row, 0, b.width, 0, y, b.width, 1); if (row.any { it ushr 24 != 0 }) return true }
        for (x in intArrayOf(0, b.width - 1)) { b.getPixels(col, 0, 1, x, 0, 1, b.height); if (col.any { it ushr 24 != 0 }) return true }
        return false
    }

    /** How wide the lines may run, px: [wrapEm] letter sizes, but never narrower than a word (up to twice the width). */
    private fun lineWidth(words: String, paint: TextPaint, wrapEm: Double?): Int {
        // getDesiredWidth, not measureText: lines that mix directions or fall back to other fonts measure wider as laid out
        val widest = ceil(Layout.getDesiredWidth(words, paint).toDouble()).toInt().coerceAtLeast(1) + 2
        val wrap = wrapEm?.let { ceil(it * paint.textSize).toInt() } ?: return widest
        if (widest <= wrap) return widest
        val breaks = java.text.BreakIterator.getLineInstance().apply { setText(words) }
        var longest = 0f
        var from = breaks.first(); var to = breaks.next()
        while (to != java.text.BreakIterator.DONE) {
            longest = maxOf(longest, Layout.getDesiredWidth(words.substring(from, to).trimEnd(), paint)); from = to; to = breaks.next()
        }
        val word = ceil(longest.toDouble()).toInt() + 2
        return if (word <= wrap || word > 2L * wrap) wrap.coerceAtLeast(1) else word
    }

    private fun renderWith(words: String, familyKey: String?, argb: Int, letterPx: Double, wrapEm: Double?, room: Double): Bitmap? {
        if (words.isBlank()) return null
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typeface(familyKey)
            textSize = letterPx.toFloat()
            color = argb
            isSubpixelText = true   // the same line breaks at every size
        }
        val widest = lineWidth(words, paint, wrapEm)
        val layout = StaticLayout.Builder.obtain(words, 0, words.length, paint, widest)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(true).build()
        val pad = ceil(letterPx * room).toInt()
        // Only as wide as the longest line: a wrapped block with an empty strip beside it lands off to one side.
        val left = kotlin.math.floor((0 until layout.lineCount).minOf { layout.getLineLeft(it) }.toDouble()).toInt()
        val right = ceil((0 until layout.lineCount).maxOf { layout.getLineRight(it) }.toDouble()).toInt()
        val w = (right - left).coerceAtLeast(1) + 2 * pad
        val h = layout.height + 2 * pad
        if (w <= 0 || h <= 0 || w.toLong() * h > MAX_PIXELS) return null
        return try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                c.translate((pad - left).toFloat(), pad.toFloat())
                layout.draw(c)
            }
        } catch (_: OutOfMemoryError) { null }
    }

    /** About 16 tiles of 256 x 256 a side: words bigger than that are refused in words, not drawn. */
    private const val MAX_PIXELS = 4096L * 4096L
}
