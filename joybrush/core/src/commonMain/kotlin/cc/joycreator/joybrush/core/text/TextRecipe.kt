package cc.joycreator.joybrush.core.text

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * GOTO-d (12-17): what a text layer's paint was drawn from, so the words can be changed later. The layer's pixels are the
 * truth (they draw, export and move like any paint); this is only how to draw them again. Flatten text, merging or
 * flattening the layer forgets it and the layer is plain paint from then on.
 *
 * Either a TextLab look ([look], its own colours) or plain letters ([font], a family name, in [argb]). [letterPx] is the
 * size it was drawn at, px to the em; [w] x [h] the picture that came back, so a box the person has since scaled can be
 * told apart and the new words drawn at the size the old ones are shown now.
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
) {
    /** Plain letters in the person's colour (no TextLab look). */
    val plain: Boolean get() = look == null

    /** Problems in words; empty = fine. A drawing with a broken recipe is refused at open like any broken field. */
    fun problems(): List<String> = buildList {
        if (words.isBlank()) add("its words are empty")
        if ((look == null) == (font == null)) add("it needs exactly one of a look or a font")
        if (!(letterPx > 0.0 && letterPx.isFinite())) add("its letter size is $letterPx")
        if (w <= 0 || h <= 0) add("its picture is ${w}x$h")
    }

    /**
     * The letter size for new words so they show as big as these do now: the layer's paint is [shownH] px tall where it
     * was drawn [h] px tall (the person scaled the box since). Kept within [TextStamp]'s range.
     */
    fun letterPxShown(shownH: Int): Double {
        val scale = if (shownH > 0 && h > 0) shownH.toDouble() / h else 1.0
        return (letterPx * scale).coerceIn(MIN_PX, MAX_PX)
    }

    companion object {
        const val MIN_PX = TextStamp.MIN_LETTER_PX
        const val MAX_PX = TextStamp.MAX_LETTER_PX * 2
    }
}
