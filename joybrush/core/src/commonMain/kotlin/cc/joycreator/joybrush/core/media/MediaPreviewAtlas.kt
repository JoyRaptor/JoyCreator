package cc.joycreator.joybrush.core.media

/**
 * A brush settings preview's media atlas (the stage, BUI-c): a fixed grid of slots (JbCanvasView.PREVIEW_SLOTS, 4 x 3),
 * never sized from the phone. Its water is sized for that grid, not for a drawing's atlas.
 */
object MediaPreviewAtlas {
    /** The preview's water on 2 x 2 px cells (COARSE_WATER_20261021): a quarter of the water's memory. */
    const val COARSE_WATER = false

    /** Water park units a preview may make. */
    const val PARK_UNITS = 24

    /**
     * What a preview atlas of [cols] x [rows] slots holds at its most, by the stores' formats (MediaAtlasMemory): the paint
     * states, ground, look and paper bakes, and with [water] its water and park. A pencil's dry delta adds 8 B a px.
     */
    fun bytes(cols: Int, rows: Int, water: Boolean): Long {
        val w = cols * MediaAtlasDraw.SIDE
        val h = rows * MediaAtlasDraw.SIDE
        val dry = MediaAtlasMemory.dryBytes(w, h) + MediaAtlasMemory.lookBytes(w, h) + MediaAtlasMemory.bakeBytes(w, h, false)
        if (!water) return dry
        val wf = if (COARSE_WATER) 2 else 1
        return dry + MediaAtlasMemory.waterBytes(w, h, wf, capInput = false) + MediaAtlasMemory.parkBytes(PARK_UNITS, wf)
    }
}
