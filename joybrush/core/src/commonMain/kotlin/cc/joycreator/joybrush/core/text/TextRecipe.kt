package cc.joycreator.joybrush.core.text

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.ColourAdjust
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.shape.Pt
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * GOTO-d (12-17): what a text layer's paint was drawn from, so the words can be changed later. The layer's pixels are the
 * truth (they draw, export and move like any paint); this is only how to draw them again. Flatten text, merging or
 * flattening the layer forgets it and the layer is plain paint from then on.
 *
 * Either a TextLab look ([look], its own colours) or plain letters ([font], a family name, in [argb]). [letterPx] is the
 * size it was drawn at, px to the em; [w] x [h] the picture that came back, so a box the person has since scaled can be
 * told apart and the new words drawn at the size the old ones are shown now.
 *
 * [place] (v18, edge hunt 12-23) is where that picture is now: the nine numbers of the [Homography] from its pixels to the
 * document. Moving, sizing, turning, flipping or stretching the words in the Select box moves it in the same undo step
 * ([moved]), so new words or another font come back exactly as the old ones stand ([place] was guessed from the paint's
 * box before: letters shrank at every change, and a turn or a flip was forgotten). Null on a drawing from before.
 * [wrapEm] is the width the lines wrap at, in letter sizes; null = only where a new line was typed.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class TextRecipe(
    val words: String,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val look: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val font: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val argb: Int = 0xFF000000.toInt(),
    val letterPx: Double,
    val w: Int,
    val h: Int,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val place: List<Double>? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val wrapEm: Double? = null,
) {
    /** Plain letters in the person's colour (no TextLab look). */
    val plain: Boolean get() = look == null

    /** Problems in words; empty = fine. A drawing with a broken recipe is refused at open like any broken field. */
    fun problems(): List<String> = buildList {
        if (words.isBlank()) add("its words are empty")
        if ((look == null) == (font == null)) add("it needs exactly one of a look or a font")
        if (!(letterPx > 0.0 && letterPx.isFinite())) add("its letter size is $letterPx")
        if (w <= 0 || h <= 0) add("its picture is ${w}x$h")
        if (place != null && (place.size != 9 || place.any { !it.isFinite() })) add("its place is not nine numbers")
        if (wrapEm != null && !(wrapEm > 0.0 && wrapEm.isFinite())) add("its lines wrap at $wrapEm")
    }

    /** From the picture's pixels to the document, or null when the drawing does not say ([place]). */
    fun map(): Homography? = place?.takeIf { it.size == 9 }?.let { Homography(it.toDoubleArray()) }

    fun at(h: Homography): TextRecipe = copy(place = h.m.toList())

    /** The words after their paint went through [delta] (document -> document). */
    fun moved(delta: Homography): TextRecipe = map()?.then(delta)?.takeIf { m -> m.m.all { it.isFinite() } }?.let(::at) ?: this

    /** The words after their paint was recoloured by [adj]: plain letters keep the new colour when they are changed. */
    fun recoloured(adj: ColourAdjust): TextRecipe = if (plain) copy(argb = adj.argb(argb)) else this

    /** How big a letter is on the page now, px to the em, where the words' middle stands ([m], their [map]). */
    fun letterPxOn(m: Homography): Double {
        val x = w / 2.0; val y = h / 2.0
        val o = m.apply(Pt(x, y)); val a = m.apply(Pt(x + 0.5, y)); val b = m.apply(Pt(x, y + 0.5))
        val area = abs((a.x - o.x) * (b.y - o.y) - (a.y - o.y) * (b.x - o.x)) * 4
        val s = sqrt(area)
        return if (s.isFinite() && s > 0.0) letterPx * s else letterPx
    }

    /**
     * Where a new picture ([newW] x [newH], drawn at [drawnPx] to the em) goes so that its middle is where this one's is
     * ([m]), turned and stretched as this one is, its letters [shownPx] on the page.
     */
    fun placeFor(m: Homography, newW: Int, newH: Int, drawnPx: Double, shownPx: Double): Homography {
        val f = shownPx / letterPxOn(m) * letterPx / drawnPx
        val toOld = Homography(doubleArrayOf(f, 0.0, w / 2.0 - f * newW / 2.0, 0.0, f, h / 2.0 - f * newH / 2.0, 0.0, 0.0, 1.0))
        return toOld.then(m).wholePixels()
    }

    /**
     * A drawing from before [place]: the words stood upright, so where their paint is ([box]) and where the letters are in
     * their picture ([ink], when it could be drawn again) say it. Without [ink], the whole picture's height, as before.
     */
    fun placeFrom(box: RectPx, ink: RectPx?): Homography {
        val from = ink ?: RectPx(0, 0, w, h)
        val s = if (box.h > 0 && from.h > 0) box.h.toDouble() / from.h else 1.0
        val k = if (abs(s - 1.0) * from.h <= 2.0) 1.0 else s
        return Homography(doubleArrayOf(k, 0.0, box.x + box.w / 2.0 - k * (from.x + from.w / 2.0),
            0.0, k, box.y + box.h / 2.0 - k * (from.y + from.h / 2.0), 0.0, 0.0, 1.0)).wholePixels()
    }

    companion object {
        const val MIN_PX = TextStamp.MIN_LETTER_PX
        const val MAX_PX = TextStamp.MAX_LETTER_PX * 2
    }
}
