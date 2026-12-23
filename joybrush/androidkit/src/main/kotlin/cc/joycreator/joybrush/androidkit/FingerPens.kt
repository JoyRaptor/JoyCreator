package cc.joycreator.joybrush.androidkit

import cc.joycreator.joybrush.androidkit.symmetry.SymmetryTuft
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.guide.GuideSnapper
import cc.joycreator.joybrush.core.input.PenSample
import cc.joycreator.joybrush.core.input.StrokeStabilizer
import cc.joycreator.joybrush.core.paint.Dab
import cc.joycreator.joybrush.core.paint.TuftStamp
import cc.joycreator.joybrush.core.symmetry.SymmetryLane

/**
 * JB-FINGERS, Kids mode: one more finger painting beside the first. The first finger's stroke is the canvas's ordinary
 * stroke; each further finger holds a pen of its own (its own smoothing, spacing and randomness), and all of them paint into
 * that ONE stroke, so one Undo takes the lot. Samples come in DOCUMENT px. UI thread.
 */
internal abstract class FingerPen(private val snap: GuideSnapper?) {

    /** Lays what the finger drew since the last call. */
    fun move(samples: List<PenSample>) = paint(if (snap == null) samples else samples.map { snap.map(it) })

    protected abstract fun paint(samples: List<PenSample>)

    /** The finger is up: the smoothing's catch-up and the stroke's own end. */
    abstract fun lift()

    /**
     * What the finger drew, in SCREEN px, for a brush that can only paint one stroke at a time (fill, smudge, liquify, and
     * realistic paint past what the phone keeps up with): laid once every finger is up, in the same Undo. Null: painted live.
     */
    open val after: MutableList<PenSample>? get() = null

    /** Known once the GL thread has answered; false while [after] still has to be laid. */
    @Volatile var painted = false
}

/** Brushes that lay dabs: the same lanes a symmetry copy is, one per copy when a symmetry line is on. */
internal class DabFingerPen(private val lanes: List<SymmetryLane>, snap: GuideSnapper?, private val lay: (List<Dab>) -> Unit) : FingerPen(snap) {
    override fun paint(samples: List<PenSample>) = lay(lanes.flatMap { lane -> lane.dabs(samples.flatMap { lane.feed(it) }) })
    override fun lift() = lay(lanes.flatMap { it.finish() })
}

/** The sable and other tufts: footprints, with a dwell while the finger presses without moving. */
internal class TuftFingerPen(private val brush: BrushPreset, private val smoother: StrokeStabilizer, private val tuft: SymmetryTuft,
                             snap: GuideSnapper?, private val lay: (List<TuftStamp>) -> Unit) : FingerPen(snap) {
    override fun paint(samples: List<PenSample>) {
        val out = ArrayList<TuftStamp>()
        for (raw in samples) {
            val s = brush.response.apply(raw)
            val released = smoother.add(s)
            if (released.isNotEmpty()) out += tuft.add(released) else if (!s.predicted) out += tuft.dwell(s)
        }
        lay(out)
    }
    override fun lift() = lay(tuft.add(smoother.finish()) + tuft.finish())
}

/** Pencil, watercolour and oil: a lane of its own in the media stroke, kept as [after] too in case there is no room for it. */
internal class MediaFingerPen(private val brush: BrushPreset, snap: GuideSnapper?, private val begin: (MediaFingerPen, PenSample) -> Unit,
                              private val add: (List<PenSample>) -> Unit, private val end: () -> Unit) : FingerPen(snap) {
    override val after = ArrayList<PenSample>()
    private var begun = false
    override fun paint(samples: List<PenSample>) {
        val out = samples.filter { !it.predicted }.map { brush.response.apply(it) }
        if (out.isEmpty()) return
        if (!begun) { begun = true; begin(this, out[0]) }
        add(out)
    }
    override fun lift() { if (begun) end() }
}

/** A brush that paints one stroke at a time: kept, and laid when every finger is up. */
internal class LaterFingerPen : FingerPen(null) {
    override val after = ArrayList<PenSample>()
    override fun paint(samples: List<PenSample>) {}
    override fun lift() {}
}
