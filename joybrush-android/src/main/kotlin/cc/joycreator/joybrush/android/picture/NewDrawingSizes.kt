package cc.joycreator.joybrush.android.picture

import cc.joycreator.joybrush.androidkit.io.ExportPicture
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * EVD-d: the page sizes a new drawing offers ("New at size…"; a plain New is the screen's size at once, EVD-q). The
 * screen first; then a photo's own size, and a few fixed pages for work that leaves the phone: a square post, a wide
 * or tall video frame, and A4 for print. Every page fits in one exported picture ([MAX_PAGE_PX]), so a page painted
 * edge to edge still exports whole. Pure.
 */
object NewDrawingSizes {
    /** No page side beyond this. */
    const val MAX_SIDE = 4096

    /**
     * No page holds more pixels than one exported picture can ([ExportPicture.MAX_PICTURE_PX], 4096 x 4096 since EVD-p
     * exports in bands): a 12-megapixel photo (4000 x 3000) keeps its own size, and "Export as JPEG" of the whole
     * drawing is the photo's size.
     */
    const val MAX_PAGE_PX = ExportPicture.MAX_PICTURE_PX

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

    /**
     * The page a photo of [w] x [h] gets: its own size, made smaller (never stretched) when a side is over [MAX_SIDE]
     * or it holds more than [MAX_PAGE_PX] pixels. Rounded down, so the page never goes past either limit.
     */
    fun photoPage(w: Int, h: Int): Pair<Int, Int> {
        require(w > 0 && h > 0) { "empty photo" }
        val bySide = MAX_SIDE.toDouble() / max(w, h)
        val byArea = sqrt(MAX_PAGE_PX.toDouble() / (w.toLong() * h))
        val s = min(1.0, min(bySide, byArea))
        if (s >= 1.0) return w to h
        return max(1, floor(w * s).toInt()) to max(1, floor(h * s).toInt())
    }
}
