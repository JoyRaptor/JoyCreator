package cc.joycreator.joybrush.core.symmetry

import cc.joycreator.joybrush.core.paint.Dab

/**
 * Do two copies of one symmetry stroke share a pixel?
 *
 * Live, every lane's dabs go into ONE engine stroke (`JbCanvasView.paintLanes`): where the copies cross, their paint
 * merges in the stroke's one buffer and goes on the layer once. Kept as editable lines, each copy is its own line, and a
 * line edit redraws each line as its own unit and lays them one over the other (`GlPaintEngine.prepareRecordedLine`,
 * then the tile's composition): where the copies cross, the paint goes on twice. So copies that cross cannot be kept as
 * separate lines without the first edit changing their pixels (SET-b mirror, Note 9 queue 98: the Sponge's mirrored C
 * crossed itself on the axis). The fill pen keeps overlapping copies as pixels for the same reason (`FillLine.overlap`).
 *
 * Fed lane by lane with the dabs each lane lays, in any batches. Placeholder until the check is written: never crossed.
 */
class LaneCrossing {
    /** True once two different lanes' dabs have reached the same pixel. */
    var crossed: Boolean = false
        private set

    /** [dabs] laid by lane [lane]. */
    fun add(lane: Int, dabs: List<Dab>) {}
}
