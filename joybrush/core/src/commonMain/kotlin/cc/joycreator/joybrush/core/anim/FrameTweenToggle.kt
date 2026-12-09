package cc.joycreator.joybrush.core.anim

import cc.joycreator.joybrush.core.doc.DocException
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.doc.RegionDocumentOps

/**
 * The frame menu's "Tween to next frame" (JB-5.40 T1, TWEEN-LIVE): one document change, so one undo step.
 *
 * Turning it on for a frame held only one tick also holds it for [MIN_TWEEN_HOLD] ticks in the same change: a tween
 * needs room for an in-between, and asking the owner to set a hold first would be a dead end for a one-handed tap.
 */
object FrameTweenToggle {
    const val MIN_TWEEN_HOLD = 2

    data class Result(val doc: JbDocument, val turnedOn: Boolean, val heldLonger: Boolean, val sayLastFrame: Boolean)

    fun toggle(doc: JbDocument, boardId: String, frameId: String): Result {
        val board = doc.boards.firstOrNull { it.id == boardId } ?: throw DocException("That clip no longer exists")
        val index = board.frames.indexOfFirst { it.id == frameId }
        if (index < 0) throw DocException("That frame no longer exists")
        val frame = board.frames[index]
        if (frame.tween) return Result(RegionDocumentOps.setTween(doc, boardId, frameId, false), false, false, false)
        val longer = frame.holdFrames < MIN_TWEEN_HOLD
        val held = if (longer) RegionDocumentOps.setHold(doc, boardId, frameId, MIN_TWEEN_HOLD) else doc
        val on = RegionDocumentOps.setTween(held, boardId, frameId, true)
        val last = index == board.frames.lastIndex && cc.joycreator.joybrush.core.doc.BoardEnd.of(board.end) != cc.joycreator.joybrush.core.doc.BoardEnd.LOOP
        return Result(on, true, longer, last)
    }

    /** The frame menu's tick box: its words (the tick shows on or off) and its hover label. */
    const val CAPTION = "Tween to next frame"
    const val HOVER = "Tween to next frame: this frame's lines slide into the next frame while the clip plays and in exports"

    /** The sentence after turning one on, or null when nothing needs saying. */
    fun notice(result: Result): String? = when {
        !result.turnedOn -> null
        result.sayLastFrame -> "The last frame slides into the first only when the clip loops."
        result.heldLonger -> "Held for 2 ticks so it has room to slide. Drag the frame's right edge for a slower slide."
        else -> null
    }
}
