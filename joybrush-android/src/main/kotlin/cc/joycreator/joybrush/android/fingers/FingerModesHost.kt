package cc.joycreator.joybrush.android.fingers

import android.content.SharedPreferences
import cc.joycreator.joybrush.androidkit.CanvasGestures
import cc.joycreator.joybrush.core.input.FingerJob
import cc.joycreator.joybrush.core.input.FingerModes
import cc.joycreator.joybrush.core.input.FingerMove
import cc.joycreator.joybrush.core.input.FingerSettings
import cc.joycreator.joybrush.core.input.FingerWords
import cc.joycreator.joybrush.core.input.PenTricksSettings
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.pow

/**
 * The finger and pen modes of the open drawing screen (JB-FINGERS): which one is on, every change to it, its file, and the
 * drag jobs. Everything that changes a mode comes through here (the menu, Joybot, a gesture, Select's own finger setting),
 * so there is one Undo and one saved copy. Main thread.
 */
class FingerModesHost(
    private val prefs: SharedPreferences,
    private val screen: Screen,
    /** The folder's copy and the thread it is read on; null: the app's own copy only (benches, tests). */
    private val file: FingerModesFile? = null,
    private val io: Executor = Executor { it.run() },
    private val ui: (Runnable) -> Unit = { it.run() },
    /** Select's "one finger selects" as the person set it before there were modes; null when they never did. */
    selectedBefore: Boolean? = null,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** What the jobs need of the screen. */
    interface Screen {
        /** Screen px per dp. */
        val density: Float
        /** The settings changed: the canvas, Select and the pen's buttons follow. */
        fun apply(modes: FingerModes)
        fun say(words: String, action: String? = null, onAction: (() -> Unit)? = null)
        fun undo()
        fun redo()
        fun canUndo(): Boolean
        fun canRedo(): Boolean
        fun lastColour()
        /** The brush or tool used before the one in the hand. */
        fun lastTool()
        /** All of the page on the screen, or back to where it was when it is there already. */
        fun wholePage() {}
        /** The brush's size, doc px, or null with no brush; [sizeTo] shows it and keeps it at [done]. */
        fun size(): Float?
        fun sizeTo(px: Float, done: Boolean)
        /** The brush's hardness 0..1, or null when it has none. */
        fun hardness(): Float?
        fun hardnessTo(v: Float, done: Boolean)
        /** The active layer's opacity, or null when it can't change; one Undo step at [done]. */
        fun layerOpacity(): Float?
        fun layerOpacityTo(v: Float, done: Boolean)
        /** The number or words in the middle of the screen while a drag runs; null takes them away. */
        fun hint(words: String?)
    }

    var modes: FingerModes = FingerModes.fromJson(prefs.getString(PREF, null)) ?: started(selectedBefore)
        private set
    /** The modes before the last change, for the note's Undo and for Joybot's. */
    private var before: FingerModes? = null
    /** Told after every change, to redraw what shows the settings. */
    var onChanged: (() -> Unit)? = null

    val settings: FingerSettings get() = modes.settings
    val inKids: Boolean get() = modes.settings.everyFingerPaints

    /** What the person had set before there were modes: the pen's buttons, and whether a finger selects or moves the page. */
    private fun started(selected: Boolean?): FingerModes {
        val pen = prefs.getString(PREF_PEN_BEFORE, null)?.let { PenTricksSettings.decode(it).encode() }
        return FingerModes(FingerModes.SHIPPED.map { m ->
            var s = m.settings
            if (pen != null) s = s.copy(penButtons = pen)
            if (selected == false && m.id == FingerModes.DRAW) s = s.with(FingerMove.ONE_DRAG, FingerJob.MOVE_PAGE)
            m.copy(settings = s)
        })
    }

    /** Puts the mode on, then reads the folder's copy (after a reinstall it is the only one). */
    fun start() {
        screen.apply(modes)
        val f = file ?: return
        io.execute {
            val theirs = f.read()
            ui(Runnable {
                if (theirs != null && theirs.changedAt > modes.changedAt) { modes = theirs; before = null; keep(); applied() }
                else if (modes.changedAt > (theirs?.changedAt ?: 0L)) { val m = modes; io.execute { f.write(m) } }
            })
        }
    }

    private fun keep() = prefs.edit().putString(PREF, modes.toJson()).apply()
    private fun applied() { screen.apply(modes); onChanged?.invoke() }

    /** Every change: applied, kept, and one step back. */
    fun set(next: FingerModes) {
        if (next.copy(changedAt = modes.changedAt) == modes) return
        before = modes
        modes = next
        keep()
        applied()
        file?.let { f -> io.execute { f.write(next) } }
    }

    fun change(f: (FingerSettings) -> FingerSettings) = set(modes.change(stamp(), f))

    /** Newer than any copy already written, even when the phone's clock went back. */
    fun stamp(): Long = maxOf(now(), modes.changedAt + 1)

    /** The newest change, for a card that stays on the screen: [undoChange] with it undoes that one and no other. 0: none. */
    val changeId: Long get() = if (before == null) 0L else modes.changedAt

    /** Puts the last change back; false when there is none, or it is not [id]'s (an older card, a newer choice by hand). */
    fun undoChange(id: Long = changeId): Boolean {
        val b = before ?: return false
        if (id != changeId) return false
        set(b.copy(changedAt = stamp()))
        before = null
        return true
    }

    fun switchTo(id: String) {
        if (id == modes.currentId) return
        set(modes.switchTo(id, stamp()))
        sayMode()
    }

    private fun sayMode() {
        lockSaid = false
        screen.say("${modes.current.name} is on.", "Undo") { undoChange() }
    }

    /**
     * Settings asked for in words: done, and what to answer; null when they are about something else. With [only] nothing is
     * done: what it would answer. Opening the settings is left to the asker (its own window is in front).
     */
    fun hear(words: String, only: Boolean = false): FingerAnswer? {
        val heard = FingerWords.read(words, modes, stamp()) ?: return null
        val changes = heard.modes.copy(changedAt = modes.changedAt) != modes
        if (changes && !only) { set(heard.modes); lockSaid = false }
        return FingerAnswer(heard.said, changes, if (changes && !only) changeId else 0L, heard.opens, heard.choices.map { FingerAnswer.Choice(it.label, it.words) })
    }

    // ── jobs ──

    /** A tap's or a hold's job. */
    fun run(job: FingerJob) {
        when (job) {
            FingerJob.NEXT_MODE -> { set(modes.next(stamp())); sayMode() }
            FingerJob.LAST_COLOUR -> screen.lastColour()
            FingerJob.LAST_TOOL -> screen.lastTool()
            FingerJob.WHOLE_PAGE -> screen.wholePage()
            else -> {}
        }
    }

    private var lockSaid = false

    /** Someone turned or pinched a page this mode keeps still: said once, with the way out in one tap. */
    fun lockedPage(turning: Boolean) {
        if (lockSaid) return
        lockSaid = true
        screen.say("${modes.current.name} keeps the page from ${if (turning) "turning" else "zooming"}.",
            if (turning) "Let it turn" else "Let it zoom") {
            change { if (turning) it.copy(turn = true) else it.copy(zoom = true) }
        }
    }

    /**
     * One finger went round nothing beside a brush: whoever did that may have meant to draw. The first [DRAW_TOLD_TIMES] times it is
     * said that the pen draws, with the way to let a finger; true when it was said now. Never again once that way was taken.
     */
    fun fingerFoundNothing(): Boolean {
        val told = prefs.getInt(PREF_DRAW_TOLD, 0)
        if (told >= DRAW_TOLD_TIMES) return false
        prefs.edit().putInt(PREF_DRAW_TOLD, told + 1).apply()
        screen.say("The pen draws. One finger selects, two move the page.", "Let a finger draw") {
            prefs.edit().putInt(PREF_DRAW_TOLD, DRAW_TOLD_TIMES).apply()
            change { it.with(FingerMove.ONE_DRAG, FingerJob.PAINT) }
            screen.say("One finger draws now. To change it back, tap Joybot, then Fingers and pen.")
        }
        return true
    }

    private var from = 0f
    private var value: Float? = null
    private var steps = 0

    /** A drag job: [travel] is screen px since it began, up or right counting as more. */
    fun drag(job: FingerJob, phase: CanvasGestures.Phase, travel: Float) {
        val dp = travel / screen.density
        if (phase == CanvasGestures.Phase.START) {
            steps = 0
            value = when (job) {
                FingerJob.BRUSH_SIZE -> screen.size()
                FingerJob.HARDNESS -> screen.hardness()
                FingerJob.LAYER_OPACITY -> screen.layerOpacity()
                else -> 0f
            }
            from = value ?: 0f
            if (value == null) screen.say(when (job) {
                FingerJob.HARDNESS -> "This brush has no hardness to change."
                FingerJob.LAYER_OPACITY -> "This layer is locked."
                else -> "Pick a brush first."
            })
            if (job == FingerJob.HISTORY) screen.hint(HISTORY_HINT)
            return
        }
        if (value == null) return
        val put = phase == CanvasGestures.Phase.CANCEL   // it was a tap: back to where it was
        val end = put || phase == CanvasGestures.Phase.END
        if (put) value = from
        when (job) {
            FingerJob.HISTORY -> { if (put) history(0f); if (end) screen.hint(null) else history(dp) }
            FingerJob.BRUSH_SIZE -> {
                if (!end) value = from * 2f.pow(dp / SIZE_DOUBLES_DP)
                screen.sizeTo(value ?: from, end)
            }
            FingerJob.HARDNESS, FingerJob.LAYER_OPACITY -> {
                if (!end) value = (from + dp / FULL_RANGE_DP).coerceIn(0f, 1f)
                val v = value ?: from
                if (job == FingerJob.HARDNESS) screen.hardnessTo(v, end) else screen.layerOpacityTo(v, end)
                screen.hint(if (end) null else "${job.label} ${Math.round(v * 100)}%")
            }
            else -> {}
        }
    }

    /** One step of history every [STEP_DP]: back to the left or down, forward to the right or up. */
    private fun history(dp: Float) {
        val want = (dp / STEP_DP).toInt()
        while (steps != want) {
            val forward = want > steps
            if (if (forward) !screen.canRedo() else !screen.canUndo()) {
                screen.hint(if (forward) "Nothing newer" else "This is the start")
                return
            }
            if (forward) screen.redo() else screen.undo()
            steps += if (forward) 1 else -1
            screen.hint(when {
                steps == 0 -> "Where you were"
                steps < 0 -> "${abs(steps)} back"
                else -> "$steps forward"
            })
        }
    }

    companion object {
        const val PREF = "finger_modes"
        /** Where the pen's buttons were kept before they joined the modes. */
        const val PREF_PEN_BEFORE = "pen_tricks"
        /** How often it was said that the pen draws ([fingerFoundNothing]). */
        const val PREF_DRAW_TOLD = "finger_draw_told"
        const val DRAW_TOLD_TIMES = 3
        const val HISTORY_HINT = "Travel in time"
        const val STEP_DP = 26f
        const val SIZE_DOUBLES_DP = 90f
        const val FULL_RANGE_DP = 260f
    }
}
