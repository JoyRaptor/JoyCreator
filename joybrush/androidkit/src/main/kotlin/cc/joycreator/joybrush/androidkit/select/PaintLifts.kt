package cc.joycreator.joybrush.androidkit.select

import cc.joycreator.joybrush.core.fill.MaskPaintMode
import cc.joycreator.joybrush.core.fill.PixelColour
import cc.joycreator.joybrush.core.select.ColourAdjust
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.select.PaintFloat
import cc.joycreator.joybrush.core.select.PaintStack
import cc.joycreator.joybrush.core.select.SelectionMask
import cc.joycreator.joybrush.core.shape.Pt

/**
 * DAY-8: the paint inside one selection on several layers, moved, turned, sized, bent, recoloured, duplicated and deleted
 * together. Each layer has a [PaintLift] of its own and its paint stays on it; they see the canvas through a [Part], which
 * gathers what they ask for so that it happens in one go on the GL thread: one lift on the screen, ONE undo step.
 *
 * A layer with no paint in the selection is left out. When any other layer refuses, all are put down and [refused] hears why.
 * Fill is one layer's business ([cc.joycreator.joybrush.core.select.SelectionState.paintOnOneLayer]).
 */
class PaintLifts private constructor(
    private val gl: PaintLiftGl,
    override val layerId: String,
    private val refused: (String) -> Unit,
) : HeldPaint {
    // UI thread
    private val held = ArrayList<PaintLift>()
    private var queued = ArrayList<() -> Unit>()
    private var dead = false
    private var said = false
    // GL thread
    private var top: Any? = null
    private var started = false
    /** Something else changed the drawing since our last step: every part hears it and lets go. */
    private var foreign = false
    private var steps = 0
    private val begun = ArrayList<Begun>()
    private var lit = false
    private var matrix: DoubleArray? = null
    private var bends: HashMap<Long, FloatArray>? = null
    /** The last go wrote something (read on the UI thread when a layer refused). */
    @Volatile private var wrote = false

    private class Begun(val layerId: String, val instead: Map<Long, ByteArray?>, val floating: Map<Long, ByteArray>, val items: PaintMoveItems?)

    private inner class Part : PaintLiftGl by gl {
        override fun onGl(block: () -> Unit) { queued.add(block) }
        override fun historyTop(): Any? = if (foreign) gl.historyTop() else this@PaintLifts
        override fun historyChanged() {}
        override fun beginLift(layerId: String, shownInstead: Map<Long, ByteArray?>, floating: Map<Long, ByteArray>, items: PaintMoveItems?) {
            begun.add(Begun(layerId, shownInstead, floating, items))
        }
        override fun endLift() { if (lit) { lit = false; gl.endLift() } }
        override fun setLiftTransform(rowMajor: DoubleArray?) { matrix = rowMajor; if (lit) gl.setLiftTransform(rowMajor) }
        /** The parts' tiles lie on one grid and bend through one map, so a tile two layers share has one mesh. */
        override fun setLiftMesh(mesh: Map<Long, FloatArray>?) {
            if (mesh == null) gl.setLiftMesh(null) else bends = (bends ?: HashMap()).apply { putAll(mesh) }
        }
        override fun writeMove(layerId: String, changes: Map<Long, ByteArray?>, items: PaintMoveItems?): Int =
            counted { gl.writeMove(layerId, changes, items) }
        override fun writeFill(layerId: String, mask: SelectionMask, argb: Int, mode: MaskPaintMode): Boolean =
            counted { gl.writeFill(layerId, mask, argb, mode) }
        override fun writeShadedFill(layerId: String, mask: SelectionMask, argb: Int, mode: MaskPaintMode, shade: PixelColour): Boolean =
            counted { gl.writeShadedFill(layerId, mask, argb, mode, shade) }
    }

    private fun <R> counted(write: () -> R): R {
        val was = gl.historyTop()
        val r = write()
        if (gl.historyTop() !== was) steps++
        return r
    }

    /** What the parts asked for, done in one go. UI thread. */
    private fun flush() {
        if (queued.isEmpty()) return
        val blocks = queued
        queued = ArrayList()
        gl.onGl {
            foreign = started && gl.historyTop() !== top
            steps = 0
            bends = null
            for (b in blocks) b()
            wrote = steps > 0
            if (steps > 1) gl.mergeNewest(steps)
            if (!foreign) { top = gl.historyTop(); started = true }
            if (wrote) gl.historyChanged()
            bends?.let { gl.setLiftMesh(it) }
            bends = null
            show()
        }
    }

    private fun show() {
        if (begun.isEmpty()) return
        try {
            begun.forEachIndexed { i, b ->
                if (i == 0) gl.beginLift(b.layerId, b.instead, b.floating, b.items) else gl.beginLiftToo(b.layerId, b.instead, b.floating, b.items)
                lit = true
            }
            gl.setLiftTransform(matrix)
        } catch (e: OutOfMemoryError) {
            unseen(PaintFloat.MEMORY)
        } catch (e: Exception) {
            unseen(e.message ?: "That paint can't be moved.")
        } finally {
            begun.clear()
        }
    }

    private fun unseen(why: String) {
        gl.endLift()
        lit = false
        gl.post { refuse(why) }
    }

    private fun all(work: (PaintLift) -> Boolean): Boolean {
        if (dead) return false
        var any = false
        for (p in held.toList()) if (work(p)) any = true
        flush()
        return any
    }

    /** [part] let go: it has no paint here, or something is in the way. UI thread. */
    private fun heard(part: PaintLift?, why: String) {
        if (part != null) held.remove(part)
        if (why == PaintFloat.NO_PAINT && held.isNotEmpty()) return
        refuse(why)
    }

    private fun refuse(why: String) {
        if (said) return
        said = true
        if (!dead) letGo()
        refused(if (wrote) "$why Undo puts back what moved." else why)
    }

    private fun letGo() {
        dead = true
        held.toList().forEach { it.release() }
        flush()
    }

    override fun setTransform(h: Homography) { all { it.setTransform(h); true } }
    override fun commit(): Boolean = all { it.commit() }
    override fun previewBend(map: ((Double, Double) -> Pt?)?) { all { it.previewBend(map); true } }
    override fun bend(map: (Double, Double) -> Pt?): Boolean = all { it.bend(map) }
    override fun previewAdjust(adj: ColourAdjust, on: Boolean) { all { it.previewAdjust(adj, on); true } }
    override fun adjust(adj: ColourAdjust): Boolean = all { it.adjust(adj) }
    override fun clear(): Boolean {
        val gone = all { it.clear() }
        dead = true
        return gone
    }
    override fun fill(argb: Int): Boolean = false
    override fun replaceWith(clip: PaintClip): HeldPaint? = null

    /** All of it in one picture, as it lies: what is above covers what is below. */
    override fun copy(done: (PaintClip?) -> Unit) {
        val parts = held.toList()
        if (dead || parts.isEmpty()) { done(null); return }
        val clips = arrayOfNulls<PaintClip>(parts.size)
        var left = parts.size
        parts.forEachIndexed { i, p ->
            p.copy { c ->
                clips[i] = c
                left--
                if (left == 0) gl.onGl {
                    val one = try { together(clips.filterNotNull()) } catch (_: OutOfMemoryError) { null } catch (_: Exception) { null }
                    gl.post { done(one) }
                }
            }
        }
        flush()
    }

    private fun together(clips: List<PaintClip>): PaintClip? = when (clips.size) {
        0 -> null
        1 -> clips[0]
        else -> PaintClip(PaintStack.over(clips.map { it.tiles }), clips.map { it.cover }.reduce { a, b -> a.add(b) })
    }

    override fun release() { if (!dead) letGo() }

    companion object {
        /** [mask]'s paint on each of [layers] (bottom to top), kept in place too with [keepSource]; [inHand] is the active one. */
        fun lift(gl: PaintLiftGl, layers: List<String>, inHand: String, mask: SelectionMask, keepSource: Boolean, refused: (String) -> Unit): PaintLifts {
            require(layers.isNotEmpty())
            val all = PaintLifts(gl, inHand, refused)
            for (id in layers) {
                var part: PaintLift? = null
                val made = PaintLift.lift(all.Part(), id, mask, keepSource) { why -> all.heard(part, why) }
                part = made
                all.held.add(made)
            }
            all.flush()
            return all
        }
    }
}
