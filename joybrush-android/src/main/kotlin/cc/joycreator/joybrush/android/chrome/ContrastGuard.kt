package cc.joycreator.joybrush.android.chrome

/**
 * The contrast guard (UI-JBRAND §K): the one rule for anything that wears the person's own colour, the brush button
 * first. Plain arithmetic on ARGB ints (WCAG 2 relative luminance), so it is tested without a phone.
 *
 * - Icon or words on the colour: white or black, whichever reads better ([inkOn]).
 * - Colour too close to what is behind it (contrast under 1.5:1, black on the dark strip): a 1 dp drawer-ink ring
 *   keeps the shape ([needsRing]).
 * - "Your colour everywhere": a colour with little saturation (greys, black, white) falls back to the JoyBrush gradient
 *   for sliders and the swash, because a grey fill reads as switched off ([tooGreyToFill]).
 */
object ContrastGuard {

    const val WHITE = -0x1          // 0xFFFFFFFF
    const val BLACK = -0x1000000    // 0xFF000000

    /** WCAG: icons need 3:1, words 4.5:1. */
    const val ICON_MIN = 3.0
    const val WORDS_MIN = 4.5

    /** Below this against its backing, a colour gets the ring. */
    const val RING_BELOW = 1.5

    /** Saturation (HSV, 0..1) under which "your colour" is too grey to fill a slider or swash. */
    const val GREY_SATURATION = 0.18f

    fun luminance(argb: Int): Double {
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch((argb shr 16) and 0xFF) + 0.7152 * ch((argb shr 8) and 0xFF) + 0.0722 * ch(argb and 0xFF)
    }

    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** White or black, whichever stands out more on [colour]. */
    fun inkOn(colour: Int): Int = if (contrast(WHITE, colour) >= contrast(BLACK, colour)) WHITE else BLACK

    /** True when [colour] would vanish into [behind] without a ring. */
    fun needsRing(colour: Int, behind: Int): Boolean = contrast(colour, behind) < RING_BELOW

    /** True when [colour] is too grey (or black, or white) to fill a slider or swash. */
    fun tooGreyToFill(colour: Int): Boolean {
        val r = (colour shr 16) and 0xFF
        val g = (colour shr 8) and 0xFF
        val b = colour and 0xFF
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        if (max < 24) return true                     // black: no hue to show
        return (max - min) / max.toFloat() < GREY_SATURATION
    }
}
