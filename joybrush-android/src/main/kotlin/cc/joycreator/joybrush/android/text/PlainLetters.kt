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

    /**
     * [words] at [letterPx] px to the em in [argb], one line per typed line, a little room around so no letter is cut.
     * Null when there is nothing to draw or the picture would be too big for the phone.
     */
    fun render(words: String, familyKey: String?, argb: Int, letterPx: Double): Bitmap? {
        if (words.isBlank()) return null
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typeface(familyKey)
            textSize = letterPx.toFloat()
            color = argb
        }
        val widest = words.lines().maxOf { ceil(paint.measureText(it).toDouble()).toInt() }.coerceAtLeast(1)
        val layout = StaticLayout.Builder.obtain(words, 0, words.length, paint, widest)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(true).build()
        val pad = ceil(letterPx * 0.15).toInt()
        val w = widest + 2 * pad
        val h = layout.height + 2 * pad
        if (w <= 0 || h <= 0 || w.toLong() * h > MAX_PIXELS) return null
        return try {
            Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b)
                c.translate(pad.toFloat(), pad.toFloat())
                layout.draw(c)
            }
        } catch (_: OutOfMemoryError) { null }
    }

    /** About 16 tiles of 256 x 256 a side: words bigger than that are refused in words, not drawn. */
    private const val MAX_PIXELS = 4096L * 4096L
}
