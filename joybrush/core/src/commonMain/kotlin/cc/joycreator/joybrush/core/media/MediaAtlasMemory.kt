package cc.joycreator.joybrush.core.media

/**
 * What a media engine's stores really cost, by their formats (ATLAS-SOLID, second review E3): the admission check before
 * the atlas or its water is made counts these, not the old 1024 window's fixed 132 / 240 MB. The same arithmetic as
 * MediaLayerEngine.init / ensureDry / ensureBake / ensureWet / the look, so a 256² slot with everything made comes to the
 * 235 B per px the Note 9 measured ([MediaAtlasPlacement.BYTES_PER_PX] is the older 227 before the input was doubled).
 */
object MediaAtlasMemory {
    /** What making the engine makes ([w] x [h] layer px): two paint states (p0, p1, paper; RGBA32F) and the ground (RGBA8). */
    fun dryBytes(w: Int, h: Int): Long = w.toLong() * h * (2 * 3 * 16 + 4)

    /** The dry delta (RGBA16F), made by the first dry stroke. */
    fun deltaBytes(w: Int, h: Int): Long = w.toLong() * h * 8

    /** The paper bakes: RGBA16F, the fluid bake (R8, RGBA8 with [fibres]) and the water bake (R16F, RG16F with [fibres]). */
    fun bakeBytes(w: Int, h: Int, fibres: Boolean): Long = w.toLong() * h * (8 + (if (fibres) 4 else 1) + (if (fibres) 4 else 2))

    /** The look (RGBA8). */
    fun lookBytes(w: Int, h: Int): Long = w.toLong() * h * 4

    /**
     * The water's own stores, cells [wf] px wide: two (w0, w1 RGBA32F, flux RGBA16F), the running water (RG16F), the bead
     * field twice at half size (RGBA16F), the input pairs (RGBA16F + RG16F, both RGBA16F with [capInput]) and, coarse, the
     * mid-step pair (RGBA32F) and the terrain (RGBA16F). The bakes are apart ([bakeBytes]): the water makes them if missing.
     */
    fun waterBytes(w: Int, h: Int, wf: Int, capInput: Boolean): Long {
        val cells = ((w + wf - 1) / wf).toLong() * ((h + wf - 1) / wf)
        val bead = 2L * ((w + 1) / 2) * ((h + 1) / 2) * 8
        val coarse = if (wf > 1) cells * (16 + 16 + 8) else 0L
        return cells * (2 * (16 + 16 + 8) + 4) + bead + cells * (2 * 8 + 2 * (if (capInput) 8 else 4)) + coarse
    }

    /** The water park at its most: [units] parked tiles (MediaWaterPark grows to that only while water runs). */
    fun parkBytes(units: Int, wf: Int): Long = units.coerceAtLeast(0).toLong() * WaterParkPlan.bytesPerTile(MediaAtlasDraw.SIDE, wf)

    /** The smallest atlas a stroke can be given ([MediaAtlasPlacement.MIN_SLOTS] slots): what a cold admission asks for. */
    fun minAtlasDryBytes(): Long = minAtlas { w, h -> dryBytes(w, h) }

    /** Its water and bakes ([coarse]: cells 2 px wide). */
    fun minAtlasWaterBytes(coarse: Boolean): Long = minAtlas { w, h -> waterBytes(w, h, if (coarse) 2 else 1, false) + bakeBytes(w, h, false) }

    private inline fun minAtlas(bytes: (Int, Int) -> Long): Long {
        val (c, r) = MediaAtlasPlacement.slotGrid(0L)
        return bytes(c * MediaAtlasDraw.SIDE, r * MediaAtlasDraw.SIDE)
    }
}
