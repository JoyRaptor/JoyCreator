package cc.joycreator.joybrush.android.picture

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * EVD-d: the page sizes a new drawing offers. The screen stays first (a quick sketch is one tap, as before); then a
 * photo's own size, and a few fixed pages for work that leaves the phone: a square post, a wide or tall video frame,
 * and A4 for print at 300 dpi. Pure.
 */
object NewDrawingSizes {
    /** No page side beyond this: a 12-megapixel photo is made smaller to it, keeping its shape. */
    const val MAX_SIDE = 4096

    /** One choice. [w] and [h] are 0 for the two that are not fixed: the screen, and a photo's own size. */
    data class Choice(val id: String, val label: String, val hover: String, val w: Int = 0, val h: Int = 0)

    const val SCREEN = "screen"
    const val PHOTO = "photo"

    val choices: List<Choice> = listOf(
        Choice(SCREEN, "Screen size", "A page the size of this screen, as a quick sketch has"),
        Choice(PHOTO, "From a photo…", "Pick a photo: it becomes the bottom layer and the page takes its size"),
        Choice("square", "Square · 2048 × 2048", "A square page, for a post", 2048, 2048),
        Choice("wide", "Wide · 1920 × 1080", "A landscape video frame", 1920, 1080),
        Choice("tall", "Tall · 1080 × 1920", "A portrait video frame or a phone story", 1080, 1920),
        Choice("a4", "A4 print · 2480 × 3508", "An A4 sheet at 300 dots an inch, for printing", 2480, 3508),
    )

    /** The page a photo of [w] x [h] gets: its own size, made smaller (never stretched) when a side is over [MAX_SIDE]. */
    fun photoPage(w: Int, h: Int): Pair<Int, Int> {
        require(w > 0 && h > 0) { "empty photo" }
        val long = max(w, h)
        if (long > 0) return w to h   // FAIL-FIRST STUB: no limit
        val s = MAX_SIDE.toDouble() / long
        return max(1, (w * s).roundToInt()) to max(1, (h * s).roundToInt())
    }
}
