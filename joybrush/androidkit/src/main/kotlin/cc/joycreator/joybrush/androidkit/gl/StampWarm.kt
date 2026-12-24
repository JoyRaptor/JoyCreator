package cc.joycreator.joybrush.androidkit.gl

import cc.joycreator.joybrush.core.brush.BrushDabber
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.grain.GrainMath
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.TipShape
import cc.joycreator.joybrush.core.paint.tipShape

/**
 * L6-c: what a stamp brush's first stroke has to make (its grain pictures, the graphics driver's own first use of the stamp
 * program) is made when the brush is picked, by painting a few of its dabs on a spare tile nobody sees. On the Note 9 the
 * first stroke after opening paid for it in its second frame, and the pen reports that piled up meanwhile made the next
 * frame slow too (Chalk 120 px: 58 then 81 ms, later strokes under 50; queue 1440, 2026-12-24).
 *
 * This class only says what to paint and when; [GlPaintEngine.warmStamp] paints it. Main thread.
 */
internal class StampWarm {
    class Job(val tip: TipShape, val grain: GrainMath.StrokeGrain, val dabs: List<Dab>)

    private val done = HashSet<List<Any?>>()
    private var doneIn = -1

    /**
     * The job for [p] in graphics context [epoch], or null: not a stamp brush, one that needs pictures or colours only a
     * stroke has (it is made ready at its first stroke, as before), or one already ready (a size slider sets the brush in
     * hand again and again).
     */
    fun next(p: BrushPreset?, epoch: Int): Job? {
        if (p == null || p.engine != "stamp" || p.tip.source != "procedural" || p.tip.sampled != null || p.tip.dual != null) return null
        if (p.color.dynamics?.isActive == true) return null
        if (epoch != doneIn) { done.clear(); doneIn = epoch }
        if (!done.add(listOf(p.id, p.tip, p.tipTexture, p.paperGrain, p.paper))) return null
        val dabber = BrushDabber(p, 1L)
        val dabs = dabber.placer().add(List(3) { PenSample(100f + 20f * it, 100f, 8.0 * it, pressure = .5f, tilt = .5f, azimuth = .5f) })
        val first = dabs.firstOrNull() ?: return null
        return Job(tipOf(p, dabber, first), dabber.strokeGrain, dabs.take(MOST))
    }

    companion object {
        private const val MOST = 8

        /** The tip a file brush's stroke is begun with, its values taken at the [first] dab. */
        fun tipOf(p: BrushPreset, d: BrushDabber?, first: Dab?): TipShape = TipShape(
            aspect = p.tip.aspect,
            corner = p.tip.corner,
            taper = p.tip.taper,
            hardness = d?.strokeHardness ?: p.tip.hardness.base,
            minPx = p.tip.minPx,
            sampled = first?.sampled,
            dual = first?.dual,
        ).let { base -> first?.tipShape(base) ?: base }
    }
}
