package cc.joycreator.joybrush.core.input

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * JB-FINGERS: what a finger gesture can do. [word] is what the modes file says, so this list is APPEND-ONLY and a word is
 * never changed; [label] and [about] are for the screen.
 */
enum class FingerJob(val word: String, val label: String, val about: String) {
    NOTHING("nothing", "Nothing", "This gesture does nothing"),
    PAINT("paint", "Paint", "Paints with the brush in your hand"),
    MOVE_PAGE("move page", "Move page", "Slides the page along"),
    SELECT("select", "Select", "Draw round something, or touch it, to pick it up"),
    NUDGE("nudge", "Nudge", "Touch a line to pick it, then push it along"),
    PICK_COLOUR("pick colour", "Pick colour", "Takes the colour under your finger"),
    UNDO("undo", "Undo", "Takes back the last thing"),
    REDO("redo", "Redo", "Puts it back"),
    HIDE("hide buttons", "Hide buttons", "Clears the screen; the same again brings it back"),
    NEXT_MODE("next mode", "Next mode", "Goes to your next mode and says which"),
    LAST_COLOUR("last colour", "Last colour", "Swaps to the colour you had before"),
    BRUSH_SIZE("brush size", "Brush size", "Bigger one way, smaller the other"),
    HISTORY("history", "Travel in time", "Back through what you did, and forward again"),
    HARDNESS("hardness", "Hardness", "Soft edge one way, crisp the other"),
    LAYER_OPACITY("layer opacity", "Layer opacity", "Fades the layer you are on"),
    ERASE("erase", "Erase", "Rubs out with the brush in your hand"),
    LAST_TOOL("last tool", "Last tool", "Back to the brush or tool you used before; again to return"),
    WHOLE_PAGE("whole page", "Whole page", "Shows all of the page; the same again goes back to where you were"),
}

private val TAPS = listOf(FingerJob.NOTHING, FingerJob.UNDO, FingerJob.REDO, FingerJob.HIDE, FingerJob.LAST_TOOL, FingerJob.LAST_COLOUR, FingerJob.NEXT_MODE, FingerJob.WHOLE_PAGE)
private val DRAGS = listOf(FingerJob.MOVE_PAGE, FingerJob.NOTHING, FingerJob.BRUSH_SIZE, FingerJob.HISTORY, FingerJob.HARDNESS, FingerJob.LAYER_OPACITY)

/**
 * One finger gesture that can be given a job. The number of fingers and the kind name it, so no two can claim one move: more
 * fingers is another gesture, a tap is up again at once, a hold is still, and a drag chooses up/down or sideways in its first
 * few millimetres and keeps it. Two fingers dragging is not here: that is always the page's.
 */
enum class FingerMove(val fingers: Int, val kind: Kind, val key: String, val label: String, val options: List<FingerJob>) {
    ONE_DRAG(1, Kind.DRAG, "one finger drag", "One finger, drag",
        listOf(FingerJob.PAINT, FingerJob.SELECT, FingerJob.NUDGE, FingerJob.MOVE_PAGE, FingerJob.NOTHING)),
    ONE_TAP(1, Kind.TAP, "one finger tap", "One finger, tap", listOf(FingerJob.NOTHING, FingerJob.SELECT, FingerJob.PICK_COLOUR)),
    ONE_HOLD(1, Kind.HOLD, "one finger hold", "One finger, hold still", listOf(FingerJob.NOTHING, FingerJob.PICK_COLOUR, FingerJob.LAST_TOOL, FingerJob.SELECT)),
    TWO_TAP(2, Kind.TAP, "two finger tap", "Two fingers, tap", TAPS),
    TWO_HOLD(2, Kind.HOLD, "two finger hold", "Two fingers, hold still", TAPS),
    THREE_TAP(3, Kind.TAP, "three finger tap", "Three fingers, tap", TAPS),
    THREE_HOLD(3, Kind.HOLD, "three finger hold", "Three fingers, hold still", TAPS),
    THREE_UP_DOWN(3, Kind.UP_DOWN, "three fingers up and down", "Three fingers, up and down", DRAGS),
    THREE_SIDEWAYS(3, Kind.SIDEWAYS, "three fingers sideways", "Three fingers, sideways", DRAGS),
    FOUR_TAP(4, Kind.TAP, "four finger tap", "Four fingers, tap", TAPS),
    FOUR_HOLD(4, Kind.HOLD, "four finger hold", "Four fingers, hold still", TAPS),
    FOUR_UP_DOWN(4, Kind.UP_DOWN, "four fingers up and down", "Four fingers, up and down", DRAGS),
    FOUR_SIDEWAYS(4, Kind.SIDEWAYS, "four fingers sideways", "Four fingers, sideways", DRAGS);

    enum class Kind { TAP, HOLD, DRAG, UP_DOWN, SIDEWAYS }

    companion object {
        /** The gesture of [fingers] fingers and [kind], or null when there is none to give a job. */
        fun of(fingers: Int, kind: Kind): FingerMove? = entries.firstOrNull { it.fingers == fingers && it.kind == kind }
    }
}

/** Everything about fingers and pen that a mode remembers. */
data class FingerSettings(
    val jobs: Map<FingerMove, FingerJob> = DRAW_JOBS,
    /** Pinching zooms, twisting turns. Off = locked; two fingers still move the page. */
    val zoom: Boolean = true,
    val turn: Boolean = true,
    /** A quick pinch shows the whole page, wherever it was zoomed to; off = it only zooms as far as the fingers went. */
    val quickPinch: Boolean = true,
    /** One finger paints until a pen has touched or hovered over the page, so anyone can draw without a pen. */
    val paintUntilPen: Boolean = true,
    /** Kids: every finger paints, several at once, one Undo for the lot. No other finger gesture exists then. */
    val everyFingerPaints: Boolean = false,
    val holdMs: Int = HOLD_MS,
    /** How long the pen (or a painting finger) is held still at a stroke's end for the stroke to become a clean shape; 0 = never. */
    val shapeHoldMs: Int = SHAPE_HOLD_MS,
    /** The pen's pressure range, 0..1: [pressLow] is felt as no pressure, [pressHigh] as full. */
    val pressLow: Float = 0f,
    val pressHigh: Float = 1f,
    /** The pen's side and remote buttons ([PenTricksSettings.encode]). */
    val penButtons: String = PenTricksSettings().encode(),
    /** One of [ERASER_JOBS]. */
    val eraserEnd: FingerJob = FingerJob.ERASE,
) {
    fun job(m: FingerMove): FingerJob = jobs[m]?.takeIf { it in m.options } ?: DRAW_JOBS.getValue(m)

    /** The same with [m] doing [job]; unchanged when that gesture cannot have that job. */
    fun with(m: FingerMove, job: FingerJob): FingerSettings = if (job in m.options) copy(jobs = jobs + (m to job)) else this

    /** The jobs [m] can have beside the others: a finger that paints keeps painting while it is held, so it can't also select. */
    fun choices(m: FingerMove): List<FingerJob> =
        if (m == FingerMove.ONE_HOLD && job(FingerMove.ONE_DRAG) == FingerJob.PAINT) m.options - FingerJob.SELECT else m.options

    /** [shapeHoldMs], and never while every finger paints: a small child's hand rests a lot. */
    val shapeHold: Int get() = if (everyFingerPaints) 0 else shapeHoldMs

    /** Whether one finger lays paint now. */
    fun oneFingerPaints(penSeen: Boolean): Boolean =
        everyFingerPaints || (paintUntilPen && !penSeen) || job(FingerMove.ONE_DRAG) == FingerJob.PAINT

    /** Paint, Select and Nudge already use a one-finger tap (a dot, a pick), so it has a job of its own only beside the others. */
    val oneTapIsFree: Boolean get() = job(FingerMove.ONE_DRAG).let { it == FingerJob.MOVE_PAGE || it == FingerJob.NOTHING }

    /** The pen's pressure through the range. */
    fun press(raw: Float): Float {
        if (pressLow <= 0f && pressHigh >= 1f) return raw
        return ((raw - pressLow) / (pressHigh - pressLow).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
    }

    companion object {
        const val HOLD_MS = 450
        const val HOLD_MIN_MS = 200
        const val HOLD_MAX_MS = 1200
        const val SHAPE_HOLD_MS = 800
        const val SHAPE_HOLD_MIN_MS = 300
        const val SHAPE_HOLD_MAX_MS = 2000
        const val PRESS_LOW_MAX = 0.4f
        const val PRESS_HIGH_MIN = 0.6f
        val ERASER_JOBS = listOf(FingerJob.ERASE, FingerJob.PAINT, FingerJob.NOTHING)
        val DRAW_JOBS: Map<FingerMove, FingerJob> = mapOf(
            FingerMove.ONE_DRAG to FingerJob.SELECT,
            FingerMove.ONE_TAP to FingerJob.NOTHING,
            FingerMove.ONE_HOLD to FingerJob.PICK_COLOUR,
            FingerMove.TWO_TAP to FingerJob.UNDO,
            FingerMove.TWO_HOLD to FingerJob.NOTHING,
            FingerMove.THREE_TAP to FingerJob.REDO,
            FingerMove.THREE_HOLD to FingerJob.NOTHING,
            FingerMove.THREE_UP_DOWN to FingerJob.MOVE_PAGE,
            FingerMove.THREE_SIDEWAYS to FingerJob.MOVE_PAGE,
            FingerMove.FOUR_TAP to FingerJob.HIDE,
            FingerMove.FOUR_HOLD to FingerJob.NOTHING,
            FingerMove.FOUR_UP_DOWN to FingerJob.BRUSH_SIZE,
            FingerMove.FOUR_SIDEWAYS to FingerJob.HISTORY,
        )
    }
}

/** A named set of finger and pen settings. */
data class FingerMode(val id: String, val name: String, val settings: FingerSettings) {
    /** One of ours: it can go back to how it came, and cannot be renamed or deleted. */
    val shipped: Boolean get() = FingerModes.shipped(id) != null
    val changed: Boolean get() = FingerModes.shipped(id)?.settings != settings
}

/**
 * The person's modes and the one they are in. Immutable: every change is a new value, so an Undo is the old one put back.
 * Changing a setting changes the mode they are in and no other; switching loses nothing.
 */
data class FingerModes(val modes: List<FingerMode> = SHIPPED, val currentId: String = DRAW, val changedAt: Long = 0L) {

    val current: FingerMode get() = modes.firstOrNull { it.id == currentId } ?: modes.first()
    val settings: FingerSettings get() = current.settings

    fun change(now: Long, f: (FingerSettings) -> FingerSettings): FingerModes =
        copy(modes = modes.map { if (it.id == current.id) it.copy(settings = f(it.settings)) else it }, changedAt = now)

    fun switchTo(id: String, now: Long): FingerModes = if (modes.any { it.id == id }) copy(currentId = id, changedAt = now) else this

    /** The next mode, round the list, never into [KIDS]: that one is chosen on purpose. */
    fun next(now: Long): FingerModes {
        val round = modes.filter { it.id != KIDS || it.id == current.id }
        return switchTo(round[(round.indexOfFirst { it.id == current.id } + 1) % round.size].id, now)
    }

    /** The settings in use, kept as a new mode called [name], which is then the one in use. */
    fun saveAs(name: String, id: String, now: Long): FingerModes =
        copy(modes = modes + FingerMode(id, freeName(cleanName(name), null), settings), currentId = id, changedAt = now)

    fun rename(id: String, name: String, now: Long): FingerModes {
        if (shipped(id) != null || name.isBlank()) return this
        return copy(modes = modes.map { if (it.id == id) it.copy(name = freeName(cleanName(name), id)) else it }, changedAt = now)
    }

    /** Ours cannot be deleted; deleting the one in use goes to [DRAW]. */
    fun delete(id: String, now: Long): FingerModes {
        if (shipped(id) != null || modes.none { it.id == id }) return this
        return copy(modes = modes.filter { it.id != id }, currentId = if (currentId == id) DRAW else currentId, changedAt = now)
    }

    /** One of ours back to how it came. */
    fun reset(id: String, now: Long): FingerModes {
        val s = shipped(id) ?: return this
        return copy(modes = modes.map { if (it.id == id) s else it }, changedAt = now)
    }

    private fun cleanName(name: String) = name.trim().replace(Regex("\\s+"), " ").take(NAME_MAX).ifEmpty { "My mode" }

    private fun freeName(name: String, self: String?): String {
        val taken = modes.filter { it.id != self }.map { it.name.lowercase() }
        if (name.lowercase() !in taken) return name
        return generateSequence(2) { it + 1 }.map { "$name $it" }.first { it.lowercase() !in taken }
    }

    /** The file: plain words, one gesture a line, so it can be read and edited by hand and used by another room. */
    fun toJson(): String = JSON.encodeToString(JsonElement.serializer(), buildJsonObject {
        put("format", FORMAT)
        put("version", 1)
        put("in use", current.id)
        put("changed", changedAt)
        put("modes", buildJsonArray {
            for (m in modes) add(buildJsonObject {
                val s = m.settings
                put("id", m.id)
                put("name", m.name)
                for (move in FingerMove.entries) put(move.key, s.job(move).word)
                put("pinch zooms", s.zoom)
                put("twist turns", s.turn)
                put("quick pinch shows the whole page", s.quickPinch)
                put("one finger paints until a pen is used", s.paintUntilPen)
                put("every finger paints", s.everyFingerPaints)
                put("hold ms", s.holdMs)
                put("hold to tidy a shape ms", s.shapeHoldMs)
                put("pen press from", s.pressLow)
                put("pen press to", s.pressHigh)
                put("pen buttons", s.penButtons)
                put("pen eraser end", s.eraserEnd.word)
            })
        })
    })

    companion object {
        const val DRAW = "draw"
        const val PRESENT = "present"
        const val KIDS = "kids"
        const val NAME_MAX = 24
        const val FORMAT = "joycreator.finger-modes"

        val SHIPPED: List<FingerMode> = listOf(
            FingerMode(DRAW, "Draw", FingerSettings()),
            FingerMode(PRESENT, "Present", FingerSettings(zoom = false, turn = false, paintUntilPen = false)
                .with(FingerMove.ONE_DRAG, FingerJob.MOVE_PAGE).with(FingerMove.ONE_HOLD, FingerJob.NOTHING)),
            FingerMode(KIDS, "Kids", FingerSettings(zoom = false, turn = false, everyFingerPaints = true)
                .with(FingerMove.ONE_DRAG, FingerJob.PAINT).with(FingerMove.ONE_HOLD, FingerJob.NOTHING)),
        )

        fun shipped(id: String): FingerMode? = SHIPPED.firstOrNull { it.id == id }

        /**
         * The file back. A word this build does not know reads as that gesture's usual job; a mode of ours missing from the
         * file is put back; null only when the text is not this file at all (the caller keeps what it has).
         */
        fun fromJson(text: String?): FingerModes? {
            if (text.isNullOrBlank()) return null
            val root = try { JSON.parseToJsonElement(text) as? JsonObject } catch (e: Exception) { null } ?: return null
            if (root.word("format") != FORMAT) return null
            val read = (root["modes"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let(::mode) }.distinctBy { it.id }
            val all = SHIPPED.map { s -> read.firstOrNull { it.id == s.id }?.copy(name = s.name) ?: s } + read.filter { shipped(it.id) == null }
            val used = root.word("in use")?.takeIf { id -> all.any { it.id == id } } ?: DRAW
            return FingerModes(all, used, (root["changed"] as? JsonPrimitive)?.longOrNull ?: 0L)
        }

        private fun JsonObject.word(k: String): String? = (this[k] as? JsonPrimitive)?.contentOrNull
        private fun JsonObject.yes(k: String, d: Boolean): Boolean = (this[k] as? JsonPrimitive)?.booleanOrNull ?: d
        private fun JsonObject.num(k: String, d: Float): Float = (this[k] as? JsonPrimitive)?.floatOrNull?.takeIf { it.isFinite() } ?: d
        private fun job(word: String?): FingerJob? = FingerJob.entries.firstOrNull { it.word == word?.trim()?.lowercase() }

        private fun mode(o: JsonObject): FingerMode? {
            val id = o.word("id")?.takeIf { it.isNotBlank() } ?: return null
            val d = shipped(id)?.settings ?: FingerSettings()
            var s = d
            for (m in FingerMove.entries) job(o.word(m.key))?.let { s = s.with(m, it) }
            return FingerMode(id, o.word("name")?.takeIf { it.isNotBlank() }?.take(NAME_MAX) ?: "My mode", s.copy(
                zoom = o.yes("pinch zooms", d.zoom),
                turn = o.yes("twist turns", d.turn),
                quickPinch = o.yes("quick pinch shows the whole page", d.quickPinch),
                paintUntilPen = o.yes("one finger paints until a pen is used", d.paintUntilPen),
                everyFingerPaints = o.yes("every finger paints", d.everyFingerPaints),
                holdMs = ((o["hold ms"] as? JsonPrimitive)?.intOrNull ?: d.holdMs).coerceIn(FingerSettings.HOLD_MIN_MS, FingerSettings.HOLD_MAX_MS),
                shapeHoldMs = ((o["hold to tidy a shape ms"] as? JsonPrimitive)?.intOrNull ?: d.shapeHoldMs)
                    .let { if (it <= 0) 0 else it.coerceIn(FingerSettings.SHAPE_HOLD_MIN_MS, FingerSettings.SHAPE_HOLD_MAX_MS) },
                pressLow = o.num("pen press from", d.pressLow).coerceIn(0f, FingerSettings.PRESS_LOW_MAX),
                pressHigh = o.num("pen press to", d.pressHigh).coerceIn(FingerSettings.PRESS_HIGH_MIN, 1f),
                penButtons = PenTricksSettings.decode(o.word("pen buttons") ?: d.penButtons).encode(),
                eraserEnd = job(o.word("pen eraser end"))?.takeIf { it in FingerSettings.ERASER_JOBS } ?: d.eraserEnd,
            ))
        }

        private val JSON = Json { prettyPrint = true }
    }
}
