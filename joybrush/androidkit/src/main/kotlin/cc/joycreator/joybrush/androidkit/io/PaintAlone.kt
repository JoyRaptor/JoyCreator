package cc.joycreator.joybrush.androidkit.io

import cc.joycreator.joybrush.core.doc.LayerKind
import cc.joycreator.joybrush.core.render.LayerMask
import java.util.zip.CRC32

/**
 * STU-w-paintframe: what was painted over a Studio frame, without the frame. The frame is a still of a film that moves: sent
 * back with the paint it stood over the film and hid it. So the drawing remembers which layer the frame is and what it looked
 * like, and only while both still hold is it left out. A frame that was itself painted on, rubbed out, moved or merged is
 * the person's picture now, and goes along.
 */
object PaintAlone {
    /** The drawing's frame: its layer, and [markOf] its pixels as they came. */
    data class Frame(val layerId: String, val mark: Long)

    /** [made] (a [PictureDrawing]) with its picture locked, and that picture's [Frame]. */
    fun lockFrame(made: JbContents): Pair<JbContents, Frame> {
        val id = made.doc.layers.first().id
        val locked = made.copy(doc = made.doc.copy(layers = made.doc.layers.map { if (it.id == id) it.copy(locked = true) else it }))
        return locked to Frame(id, markOf(made, id))
    }

    /** Names the pixels of a layer. A clear tile counts as none: one drawing may keep it and another not. */
    fun markOf(c: JbContents, layerId: String): Long {
        val crc = CRC32()
        for ((at, tile) in c.tiles.filterKeys { it.first == layerId }.toList().sortedBy { it.first.third }) {
            if (tile.all { it.toInt() == 0 }) continue
            crc.update(at.third.toByteArray(Charsets.UTF_8))
            crc.update(tile)
        }
        return crc.value
    }

    /**
     * [shown] ([ExportPicture.asShown]) without its frame, or null when the frame is no longer the one that came. Paint
     * clipped to the frame stays: with its base gone it would go too.
     */
    fun of(shown: JbContents, frame: Frame): JbContents? {
        val layers = shown.doc.layers
        val at = layers.indexOfFirst { it.id == frame.layerId }
        if (at < 0 || markOf(shown, frame.layerId) != frame.mark) return null
        return shown.copy(doc = shown.doc.copy(layers = layers.mapIndexed { i, l ->
            if (i == at) l.copy(visible = false)
            else if (l.clip && LayerMask.clipBaseOf(i, layers) == at) l.copy(clip = false)
            else l
        }))
    }

    /** Nothing that can be seen was painted. Ink has no pixels to ask, so its strokes count. */
    fun isEmpty(alone: JbContents): Boolean =
        alone.doc.layers.none { it.visible && it.kind == LayerKind.INK && it.cels.any { cel -> !alone.strokes[it.id to cel.id].isNullOrEmpty() } } &&
            ExportPicture.paintedBounds(alone) == null
}
