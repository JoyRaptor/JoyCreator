package cc.joycreator.joybrush.android.bench

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.guide.Guide
import cc.joycreator.joybrush.core.guide.SymmetryMath
import cc.joycreator.joybrush.core.symmetry.SymmetryLanes

/**
 * How many editable lines ONE stroke of the lineParity bench makes: one, or one per lane under a symmetry guide (the copies
 * the guide makes, capped as the canvas caps them for the brush's family, plus the original).
 *
 * SET-b (Note 9 queue 86): a run that passes no `jb_symmetry` keeps the screen's own saved guide, so the stroke can be
 * several lines in one step. The bench reads the guide at pen-down, as the canvas does, and judges against this count.
 */
internal object ParityLanes {
    fun expected(guide: Guide.Symmetry?, preset: BrushPreset): Int {
        val g = guide?.takeIf { it.count >= 2 } ?: return 1
        val family = SymmetryLanes.familyFor(preset.engine, preset.media?.medium, preset.blend == "erase")
        return 1 + minOf(SymmetryMath.copies(g).size, SymmetryLanes.copyCapFor(family))
    }
}
