package cc.joycreator.joybrush.core.layers

import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.media.MediaWindowMath
import cc.joycreator.joybrush.core.paint.Tiles

/**
 * The blend modes as a painter meets them (JB-2.04): in the groups every painting app uses — darken, lighten, contrast,
 * difference, colour — with names in the app's own spelling. The GPU composites all 27 (JB-2.20b), so every mode is
 * offered; a test pins that each appears exactly once, so a 28th mode cannot be forgotten by the picker.
 */
object BlendNames {

    val GROUPS: List<Pair<String, List<BlendMode>>> = listOf(
        "Normal" to listOf(BlendMode.NORMAL),
        "Darken" to listOf(BlendMode.DARKEN, BlendMode.MULTIPLY, BlendMode.COLOR_BURN, BlendMode.LINEAR_BURN, BlendMode.DARKER_COLOR),
        "Lighten" to listOf(BlendMode.LIGHTEN, BlendMode.SCREEN, BlendMode.COLOR_DODGE, BlendMode.ADD, BlendMode.LIGHTER_COLOR),
        "Contrast" to listOf(
            BlendMode.OVERLAY, BlendMode.SOFT_LIGHT, BlendMode.HARD_LIGHT, BlendMode.VIVID_LIGHT,
            BlendMode.LINEAR_LIGHT, BlendMode.PIN_LIGHT, BlendMode.HARD_MIX,
        ),
        "Difference" to listOf(BlendMode.DIFFERENCE, BlendMode.EXCLUSION, BlendMode.SUBTRACT, BlendMode.DIVIDE),
        "Colour" to listOf(BlendMode.HUE, BlendMode.SATURATION, BlendMode.COLOR, BlendMode.LUMINOSITY),
        "Cut" to listOf(BlendMode.ERASE_BELOW),
    )

    /** Every mode, in picker order. */
    val ORDER: List<BlendMode> = GROUPS.flatMap { it.second }

    fun name(mode: BlendMode): String = when (mode) {
        BlendMode.NORMAL -> "Normal"
        BlendMode.MULTIPLY -> "Multiply"
        BlendMode.SCREEN -> "Screen"
        BlendMode.OVERLAY -> "Overlay"
        BlendMode.ADD -> "Add"
        BlendMode.DARKEN -> "Darken"
        BlendMode.LIGHTEN -> "Lighten"
        BlendMode.ERASE_BELOW -> "Erase below"
        BlendMode.DIFFERENCE -> "Difference"
        BlendMode.COLOR -> "Colour"
        BlendMode.COLOR_DODGE -> "Colour dodge"
        BlendMode.COLOR_BURN -> "Colour burn"
        BlendMode.LINEAR_BURN -> "Linear burn"
        BlendMode.HARD_LIGHT -> "Hard light"
        BlendMode.SOFT_LIGHT -> "Soft light"
        BlendMode.VIVID_LIGHT -> "Vivid light"
        BlendMode.LINEAR_LIGHT -> "Linear light"
        BlendMode.PIN_LIGHT -> "Pin light"
        BlendMode.HARD_MIX -> "Hard mix"
        BlendMode.EXCLUSION -> "Exclusion"
        BlendMode.SUBTRACT -> "Subtract"
        BlendMode.DIVIDE -> "Divide"
        BlendMode.DARKER_COLOR -> "Darker colour"
        BlendMode.LIGHTER_COLOR -> "Lighter colour"
        BlendMode.HUE -> "Hue"
        BlendMode.SATURATION -> "Saturation"
        BlendMode.LUMINOSITY -> "Luminosity"
    }

    /** At most 5 letters for the corner of a 52 dp thumbnail: "Mult", "Scrn", "Ovly". */
    fun short(mode: BlendMode): String = when (mode) {
        BlendMode.NORMAL -> ""
        BlendMode.MULTIPLY -> "Mult"
        BlendMode.SCREEN -> "Scrn"
        BlendMode.OVERLAY -> "Ovly"
        BlendMode.ADD -> "Add"
        BlendMode.DARKEN -> "Dark"
        BlendMode.LIGHTEN -> "Light"
        BlendMode.ERASE_BELOW -> "Cut"
        BlendMode.DIFFERENCE -> "Diff"
        BlendMode.COLOR -> "Col"
        BlendMode.COLOR_DODGE -> "Dodge"
        BlendMode.COLOR_BURN -> "Burn"
        BlendMode.LINEAR_BURN -> "LBurn"
        BlendMode.HARD_LIGHT -> "HardL"
        BlendMode.SOFT_LIGHT -> "SoftL"
        BlendMode.VIVID_LIGHT -> "Vivid"
        BlendMode.LINEAR_LIGHT -> "LinL"
        BlendMode.PIN_LIGHT -> "Pin"
        BlendMode.HARD_MIX -> "HMix"
        BlendMode.EXCLUSION -> "Excl"
        BlendMode.SUBTRACT -> "Sub"
        BlendMode.DIVIDE -> "Div"
        BlendMode.DARKER_COLOR -> "DkCol"
        BlendMode.LIGHTER_COLOR -> "LtCol"
        BlendMode.HUE -> "Hue"
        BlendMode.SATURATION -> "Sat"
        BlendMode.LUMINOSITY -> "Lum"
    }
}

/**
 * How many layers this device may hold (JB-2.04, blueprint §2: "a layer budget computed at runtime … so the Note 9 never
 * gets pushed into a crash"). A layer's pixels live in GPU textures, which on a phone come out of the same RAM as
 * everything else, so the budget is a share of the device's RAM divided by what one layer covering the whole page
 * costs. Sparse layers cost less, so this is a floor on what fits, which is the safe way round. Clamped so a tiny phone
 * still gets [MIN] and a huge tablet is not promised [MAX]+ layers it would take minutes to save.
 *
 * Note 9 (6 GB, 1080 × 2220): 6 GiB × 6% ≈ 368.6 MiB; the page is 5 × 9 = 45 tiles × 256 KiB = 11.25 MiB; so 32 layers.
 */
object LayerBudget {
    const val RAM_SHARE = 0.06
    const val MIN = 4
    const val MAX = 64

    fun maxLayers(totalRamBytes: Long, pageW: Int, pageH: Int): Int {
        if (totalRamBytes <= 0L || pageW <= 0 || pageH <= 0) return MIN
        val size = Tiles.SIZE.toLong()
        val tiles = ((pageW + size - 1) / size) * ((pageH + size - 1) / size)
        val layerBytes = tiles * size * size * 4L
        val n = (totalRamBytes * RAM_SHARE / layerBytes).toLong()
        return n.coerceIn(MIN.toLong(), MAX.toLong()).toInt()
    }

    /**
     * The share of the phone's memory resident media state may take (the Lead's ceiling, 2026-10-07): 384 (256 until 2026-12-18) MB on a 6 GB
     * phone. Past it a stroke stops growing its layer and says so ([mediaFullMessage]); it never crashes.
     *
     * It is about 7 by 7 cm of oil, and the owner filled it in one sitting (2026-10-31), but it can't simply rise: a save
     * holds every store in the app's 512 MB heap at once (readContents), so past roughly this a save itself runs out of
     * memory. Saves have to stream to disk first.
     */
    // 2026-12-18 (ATL-b): raised from 256 to 384 MB per 6 GB. A save keeps at most savePaintBudgetBytes (128 MB) as paint and a leave
    // reads only what changed, so the save's heap does not grow with this room: Note 9, 222 paint + 498 picture tiles, whole leave-save
    // peak 283 MB of 512 (171 MB with the budget forced to 16 MB), changed-only leaves 112-174 MB, no out-of-memory.
    const val MEDIA_RAM_SHARE = 384.0 / (6 * 1024)

    fun mediaBudgetBytes(totalRamBytes: Long): Long =
        if (totalRamBytes <= 0L) MIN_MEDIA_BYTES else maxOf(MIN_MEDIA_BYTES, (totalRamBytes * MEDIA_RAM_SHARE).toLong())

    /**
     * How much pencil, watercolour and oil state (bytes of store tiles, uncompressed) a save keeps as workable paint: a
     * quarter of the app's heap, and no more than [SAVE_PAINT_MAX_BYTES]. A save reads all of it back with the pen waiting
     * and holds it in the heap until the file is written, and so does opening the file. Measured on the Note 9 (512 MB
     * heap, 2026-11-15, a full page of oil, 264 picture tiles): 128 MB of stores read back in 1.1 s and written in 8.8 s
     * (53 MB on disk, heap 211 MB); 64 MB 0.6 s and 6.8 s; all 264 MB 1.9 s and 14.1 s (98 MB on disk, heap 352 MB).
     * Past the budget the newest paint is kept as paint and the rest as its picture ([cc.joycreator.joybrush.core.media.MediaRoom.newestWithin]).
     * It can grow when a save rereads and rewrites only the tiles that changed.
     */
    fun savePaintBudgetBytes(heapMaxBytes: Long): Long =
        if (heapMaxBytes <= 0L) SAVE_PAINT_MAX_BYTES / 2 else minOf(SAVE_PAINT_MAX_BYTES, heapMaxBytes / 4)

    const val SAVE_PAINT_MAX_BYTES = 128L shl 20

    /**
     * How big a drawing may grow before it could not be opened again (ATL-j, Note 9, 2026-12-19). A save WRITES a drawing of any
     * size one tile at a time (heap 181 MB while writing about 1,860 picture tiles), but opening reads every picture tile into the
     * heap: 989 picture tiles and 206 paint tiles (about 350 MB) opened again; about 1,860 picture tiles could not be. So new paint is
     * refused, in words ([reopenFullMessage]), once the picture tiles and the paint a save keeps come to 25/32 of the app's heap
     * (400 MB of 512): a drawing that saves but cannot be reopened is worse than a stroke that is declined.
     */
    /** Bench only (ATL-k): false lets a drawing grow past the line, to measure what really happens there. */
    @Volatile var reopenLineOn: Boolean = true

    fun reopenBudgetBytes(heapMaxBytes: Long): Long = (if (heapMaxBytes <= 0L) 512L shl 20 else heapMaxBytes) / 32 * 25

    /** What opening the drawing again holds at once: every picture tile, and as much paint as a save keeps ([savePaintBytes]). */
    fun reopenCostBytes(pictureTiles: Int, residentPaintBytes: Long, savePaintBytes: Long): Long =
        pictureTiles.toLong() * Tiles.SIZE * Tiles.SIZE * 4 + minOf(residentPaintBytes, savePaintBytes)

    fun reopenFullMessage() = "This drawing is as big as this phone can open again, so it can't take more paint. Take some away, or start another drawing."

    /** The floor, for a phone that does not say how much memory it has: room for one 5 cm square of every store. */
    const val MIN_MEDIA_BYTES = 64L shl 20

    /**
     * The media window's own reservation (the Lead, 2026-10-07): the TOOL, kept apart from [mediaBudgetBytes] (the
     * painting) and from the layer slots. Full-float state ×2 (96 B/px), the dry delta, the paper bakes, the look and the
     * ground (JB-2.40) make 132 B/px; water adds its two buffers, the flow, the run and input targets and the bead field,
     * 108 B/px more. Wet targets are made only when a wet or thinned medium first touches the window.
     */
    val MEDIA_WINDOW_DRY_BYTES: Long = MediaWindowMath.PX.toLong() * MediaWindowMath.PX * 132
    val MEDIA_WINDOW_WET_BYTES: Long = MEDIA_WINDOW_DRY_BYTES + MediaWindowMath.PX.toLong() * MediaWindowMath.PX * 108

    /**
     * Whether the window (or its water) can be made now, from what the phone says is free: [availBytes] less twice its
     * low-memory [thresholdBytes], so painting never pushes the phone into killing apps. [haveBytes] is what the window
     * already holds (making the water on a dry window needs only the difference).
     */
    fun windowFits(availBytes: Long, thresholdBytes: Long, wet: Boolean, haveBytes: Long = 0L): Boolean =
        fits(availBytes, thresholdBytes, (if (wet) MEDIA_WINDOW_WET_BYTES else MEDIA_WINDOW_DRY_BYTES) - haveBytes)

    /** The same rule for a known size: [needBytes] more can be made, leaving twice the low-memory threshold free. */
    fun fits(availBytes: Long, thresholdBytes: Long, needBytes: Long): Boolean =
        needBytes <= 0L || availBytes - 2 * thresholdBytes >= needBytes

    // Sentences an artist reads: no megabytes, no "memory", and something they can do (the owner's bar, 2026-11-09).
    fun windowRefusal(wet: Boolean): String =
        if (wet) "The phone is too busy to paint with watercolour right now. Close a few other apps and try again."
        else "The phone is too busy for pencil and oil right now. Close a few other apps and try again."

    /**
     * Only reached when nothing can set to make room (MediaRoom): what fills the room is wet, or under the brush. Old dry
     * paint sets by itself long before this, so the artist normally never reads it.
     */
    @Suppress("UNUSED_PARAMETER")
    fun mediaFullMessage(budgetBytes: Long): String =
        "There is more wet paint on this drawing than this phone can keep at once. Give it a moment to dry, then paint on."
}
