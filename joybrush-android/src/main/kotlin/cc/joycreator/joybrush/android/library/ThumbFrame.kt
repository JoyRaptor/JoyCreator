package cc.joycreator.joybrush.android.library

import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.view.ViewTransform

/** Failing-first stub: always the whole board. */
object ThumbFrame {
    const val MIN_SIDE = 64

    fun pick(board: RectPx, view: RectPx?, ink: (RectPx) -> Float): RectPx = board

    fun shownRect(view: ViewTransform, w: Int, h: Int): RectPx? = null
}
