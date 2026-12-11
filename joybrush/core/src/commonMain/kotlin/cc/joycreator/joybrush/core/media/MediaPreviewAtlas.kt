package cc.joycreator.joybrush.core.media

/**
 * A brush settings preview's media atlas (the stage, BUI-c): a fixed grid of slots (JbCanvasView.PREVIEW_SLOTS, 4 x 3),
 * never sized from the phone. Its water is sized for that grid, not for a drawing's atlas: at full resolution the water's
 * stores cost 108 B a px across every slot, as much again as the paint (86 -> 170 MB on the Z Fold 4, 12-10), and the
 * drawing's park could add 24 parked tiles (138 MB) on top.
 */
object MediaPreviewAtlas {
    /**
     * The preview's water on 2 x 2 px cells (COARSE_WATER_20261021): a quarter of the water's memory, 84 -> 31 MB for 4 x 3.
     * The paint, the paper and the look stay at full resolution. The drawing keeps MediaLayerEngine.coarseWaterDefault.
     */
    const val COARSE_WATER = true

    /**
     * The water park a preview may make: one chunk of 8 tiles (29.5 MB with coarse water), not the drawing's 24 (138 MB at full
     * resolution). The stage's test curve, wet along its length, holds about 18 tiles of water and its reach against 10 slots,
     * so its water runs block by block through the park (MediaAtlas "water out of core"); with the park off it could only dry
     * the curve's own wet pool or set tiles aside as walls (straight edges). A tile past the 8 leaves through its stores.
     */
    const val PARK_UNITS = 8

    /**
     * How long water keeps running with no brush input, in simulated seconds. A drawing keeps the engine's 240
     * (MediaLayerEngine.wetFrame). A preview settles after 10: queue 87 (Note 9, 12-10) showed thinner 1-3's whole wet curve
     * still simulating past 33 s, the GPU busy for minutes on a settings stage; the spread is visible well within 10.
     */
    fun maxWetSeconds(preview: Boolean): Double = if (preview) 10.0 else 240.0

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
