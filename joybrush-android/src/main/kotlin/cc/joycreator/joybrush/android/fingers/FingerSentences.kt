package cc.joycreator.joybrush.android.fingers

import cc.joycreator.joybrush.core.input.FingerJob
import cc.joycreator.joybrush.core.input.FingerMode
import cc.joycreator.joybrush.core.input.FingerMove
import cc.joycreator.joybrush.core.input.FingerSettings

/** What a finger mode does, in a line read from its real settings, so it is never out of date (JB-FINGERS). */
object FingerSentences {

    fun about(m: FingerMode): String = about(m.settings)

    fun about(s: FingerSettings): String {
        if (s.everyFingerPaints) return "Every finger paints, several at once. One Undo takes back the lot."
        val one = when (s.job(FingerMove.ONE_DRAG)) {
            FingerJob.PAINT -> "One finger paints"
            FingerJob.SELECT -> "One finger selects"
            FingerJob.NUDGE -> "One finger nudges lines"
            FingerJob.MOVE_PAGE -> "One finger moves the page"
            else -> "One finger does nothing"
        }
        val two = when {
            s.zoom && s.turn -> "two move, zoom and turn it"
            s.zoom -> "two move and zoom it; turning is locked"
            s.turn -> "two move and turn it; zooming is locked"
            else -> "turning and zooming are locked"
        }
        val page = if (s.job(FingerMove.ONE_DRAG) == FingerJob.MOVE_PAGE) "$one, $two." else "$one, ${two.replace(" it", " the page")}."
        return if (s.paintUntilPen && s.job(FingerMove.ONE_DRAG) != FingerJob.PAINT) "$page Until you use a pen, one finger paints." else page
    }
}
