package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.anim.FrameTweenToggle
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardDocumentOps
import cc.joycreator.joybrush.core.doc.BoardEnd
import cc.joycreator.joybrush.core.doc.Frame
import cc.joycreator.joybrush.core.doc.RegionChange
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import java.util.Locale

/** Joybot's frame commands beyond adding and deleting: speed, holds, the end of the clip, tweens, order, playing and onion skin, as the board's own bar does them. */
internal object JoybotFrames {

    const val KNOWN = "speed <fps>, hold [n] <ticks>, end loop|pingpong|hold|blank, tween [n] on|off, move <n> to <m>, play, stop, onion on|off, touch to play on|off"

    /** What [line] did to [b], or null when it is none of these. Main thread, inside [JoybotHands.onUi]. */
    fun line(e: JoybotEnv, c: JbCanvasView, b: Board, line: String): String? {
        val low = line.lowercase(Locale.US).trim()
        val verb = low.substringBefore(' ')
        val rest = low.substringAfter(' ', "").trim()
        val n = JoybotAsk.numbers(rest)
        when (verb) {
            "speed", "fps" -> {
                val fps = n.firstOrNull() ?: throw HandsException("Say it as: speed <frames a second>, 1 to 60.")
                if (fps !in 1f..60f) throw HandsException("The speed is 1 to 60 frames a second.")
                c.editBoards { d -> RegionChange(d.copy(boards = d.boards.map { if (it.id == b.id) it.copy(fps = fps) else it })) }
                return "“${b.name}” plays at ${JoybotAsk.pct(fps)} frames a second."
            }
            "hold" -> {
                val (f, ticks) = when (n.size) {
                    0 -> throw HandsException("Say it as: hold <frame> <ticks>, for example “hold 2 4”.")
                    1 -> current(b) to n[0].toInt()
                    else -> frame(b, n[0]) to n[1].toInt()
                }
                if (ticks !in 1..999) throw HandsException("A frame is held for 1 to 999 ticks.")
                c.editBoards { RegionChange(RegionDocumentOps.setHold(it, b.id, f.id, ticks)) }
                return "Frame ${b.frames.indexOf(f) + 1} of “${b.name}” is held for $ticks tick${if (ticks == 1) "" else "s"}."
            }
            "end" -> {
                val end = when (rest.replace(Regex("[\\s_-]"), "")) {
                    "loop", "again", "repeat" -> BoardEnd.LOOP
                    "pingpong", "backandforth", "bounce" -> BoardEnd.PING_PONG
                    "hold", "stay", "stop", "once" -> BoardEnd.HOLD
                    "blank", "disappear", "gone" -> BoardEnd.BLANK
                    else -> throw HandsException("At its end a clip can: loop, pingpong (back and forth), hold (stay on the last frame) or blank (disappear).")
                }
                c.editBoards { RegionChange(BoardDocumentOps.setEnd(it, b.id, end)) }
                return "At its end “${b.name}” " + when (end) {
                    BoardEnd.LOOP -> "starts over."
                    BoardEnd.PING_PONG -> "plays back again."
                    BoardEnd.HOLD -> "stays on the last frame."
                    else -> "disappears."
                }
            }
            "tween" -> {
                val f = n.firstOrNull()?.let { frame(b, it) } ?: current(b)
                val on = JoybotAsk.onOff(rest.replace(Regex("[\\d.]+"), "")) ?: throw HandsException("Say it as: tween <frame> on, or tween <frame> off.")
                val at = b.frames.indexOf(f) + 1
                if (f.tween == on) return "Frame $at ${if (on) "slides into the next one already" else "doesn't slide into the next one"}."
                c.editBoards { RegionChange(FrameTweenToggle.toggle(it, b.id, f.id).doc) }
                return if (on) "Frame $at of “${b.name}” now slides into the next one" + (if (f.holdFrames < 2) " (held for 2 ticks, so it has room)." else ".")
                    else "Frame $at of “${b.name}” doesn't slide any more."
            }
            "move" -> {
                val to = Regex("^(?:frame\\s+)?(\\d+)\\s+to\\s+(\\d+|start|end|first|last)$").find(rest) ?: throw HandsException("Say it as: move <frame> to <place>, for example “move 3 to 1”.")
                val f = frame(b, to.groupValues[1].toFloat())
                val place = when (val w = to.groupValues[2]) {
                    "start", "first" -> 1; "end", "last" -> b.frames.size
                    else -> w.toInt().coerceIn(1, b.frames.size)
                }
                val order = b.frames.map { it.id }.toMutableList().also { it.remove(f.id); it.add(place - 1, f.id) }
                c.editBoards { RegionChange(RegionDocumentOps.reorderFrames(it, b.id, order)) }
                return "Frame ${to.groupValues[1]} of “${b.name}” is frame $place now."
            }
            "play" -> {
                val boards = boards(e)
                boards.select(b.id)
                if (!boards.playing) boards.togglePlaySelected()
                return if (boards.playing) "Playing “${b.name}”." else throw HandsException("“${b.name}” can't play just now (are the boards hidden?).")
            }
            "stop", "pause" -> {
                val boards = boards(e)
                if (!boards.playing) return "Nothing is playing."
                boards.togglePlaySelected()
                return "Stopped."
            }
            "onion" -> {
                val on = JoybotAsk.onOff(rest.removePrefix("skin")) ?: throw HandsException("Say it as: onion on, or onion off.")
                val boards = boards(e)
                boards.select(b.id)
                if (boards.onionShown != on) boards.toggleOnionSelected()
                if (boards.onionShown != on) throw HandsException("Onion skin can't be changed just now (are the boards hidden?).")
                return if (on) "Onion skin is on: the frames beside this one show through." else "Onion skin is off."
            }
            "touch" -> {
                val on = JoybotAsk.onOff(rest.replace(Regex("^to\\s+play"), "")) ?: throw HandsException("Say it as: touch to play on, or touch to play off.")
                c.editBoards { RegionChange(BoardDocumentOps.setHoldToPlay(it, b.id, on)) }
                return if (on) "With the tools hidden, “${b.name}” plays only while a finger holds it." else "With the tools hidden, a tap starts and stops “${b.name}”."
            }
        }
        return null
    }

    private fun boards(e: JoybotEnv) = JoybotAsk.more(e).boards ?: throw HandsException("The boards aren't ready yet; try again in a moment.")

    private fun frame(b: Board, n: Float): Frame = b.frames.getOrNull(n.toInt() - 1) ?: throw HandsException("“${b.name}” has ${b.frames.size} frames.")

    private fun current(b: Board): Frame = b.frames.firstOrNull { it.id == b.currentFrameId } ?: throw HandsException("No frame is selected in “${b.name}”.")
}
