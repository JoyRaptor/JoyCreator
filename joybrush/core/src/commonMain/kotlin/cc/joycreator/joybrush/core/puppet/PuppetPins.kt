package cc.joycreator.joybrush.core.puppet

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.put

/**
 * W1-P026: the puppet pins a drawing hands to the Avatar room. One pin per role, at most; x and y are 0..1 of the
 * picture handed over (y down). The roles are the Avatar room's own (`WholeDrawing.STEPS` in the app), in its order.
 *
 * Pure and platform-neutral: the overlay, the sidecar file and the hand-off all go through here, so a bad float from a
 * gesture or a hand-edited file can never put a pin off the picture or crash the room.
 */
data class PuppetPin(val role: String, val x: Float, val y: Float)

/** The pins of one drawing, in placement order. Never holds two pins of one role, an unknown role or a non-finite x/y. */
data class PuppetPins(val pins: List<PuppetPin> = emptyList()) {
    fun of(role: String): PuppetPin? = pins.firstOrNull { it.role == role }
    val isEmpty: Boolean get() = pins.isEmpty()
}

object PuppetRoles {
    /** The Avatar room's roles, in the order it asks for them. Append only; never rename (saved files hold them). */
    val ALL: List<String> = listOf("head", "handL", "handR", "hips", "footL", "footR", "tail")

    fun isRole(role: String?): Boolean = role != null && role in ALL
}

object PuppetPinMath {
    /**
     * Put [role]'s pin at (x, y): moves it if the role is already pinned, else adds it. x and y are clamped to 0..1.
     * An unknown role or a non-finite x or y leaves the set unchanged.
     */
    fun place(set: PuppetPins, role: String, x: Float, y: Float): PuppetPins {
        if (!PuppetRoles.isRole(role) || !x.isFinite() || !y.isFinite()) return set
        val pin = PuppetPin(role, x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
        val at = set.pins.indexOfFirst { it.role == role }
        return if (at < 0) PuppetPins(set.pins + pin) else PuppetPins(set.pins.toMutableList().also { it[at] = pin })
    }

    /** Move [role]'s pin to (x, y), clamped. A role not pinned, or a non-finite x or y, leaves the set unchanged. */
    fun move(set: PuppetPins, role: String, x: Float, y: Float): PuppetPins =
        if (set.of(role) == null) set else place(set, role, x, y)

    /** Take [role]'s pin away; a role not pinned leaves the set unchanged. */
    fun remove(set: PuppetPins, role: String): PuppetPins =
        if (set.of(role) == null) set else PuppetPins(set.pins.filter { it.role != role })

    /**
     * The pin nearest (x, y) within [slop], or null. Distances are measured after scaling x by [w] and y by [h], so a
     * caller can pass the picture's size (or its size on screen) and the slop in the same units; a non-square picture
     * then picks by what the eye sees. Non-finite input picks nothing.
     */
    fun pick(set: PuppetPins, x: Float, y: Float, slop: Float, w: Float = 1f, h: Float = 1f): PuppetPin? {
        if (!x.isFinite() || !y.isFinite() || !slop.isFinite() || slop < 0f || !w.isFinite() || !h.isFinite()) return null
        var best: PuppetPin? = null
        var bestD = slop * slop
        for (p in set.pins) {
            val dx = (p.x - x) * w
            val dy = (p.y - y) * h
            val d = dx * dx + dy * dy
            if (d <= bestD) { best = p; bestD = d }
        }
        return best
    }
}

/**
 * The `joybrush.puppet/1` JSON of the hand-off contract. The same shape is the drawing's pin sidecar (without the
 * name and size). Reading never throws: anything it cannot use is skipped.
 */
object PuppetJson {
    const val FORMAT = "joybrush.puppet/1"

    /**
     * The stage's puppet.json: [w] x [h] is art.png's size in px. [drawings] (the character board's extra pictures, each
     * art.png's size) add a `"drawings"` list, written only when there are some; a reader that knows only the pins skips it.
     */
    fun encodeStage(name: String, w: Int, h: Int, set: PuppetPins, drawings: List<StagedDrawing> = emptyList()): String = buildJsonObject {
        put("format", FORMAT)
        put("name", name)
        put("w", w)
        put("h", h)
        put("pins", pinsJson(set))
        if (drawings.isNotEmpty()) put("drawings", buildJsonArray {
            for (d in drawings) add(buildJsonObject {
                put("slot", d.slot)
                d.name?.let { put("name", it) }
                put("file", d.file)
            })
        })
    }.toString()

    /** The drawing's sidecar: the pins, and the boards given a part (`"boards"`, written only when there are some). */
    fun encodeSidecar(set: PuppetPins, boards: PuppetBoards = PuppetBoards()): String = buildJsonObject {
        put("format", FORMAT)
        put("pins", pinsJson(set))
        if (!boards.isEmpty) put("boards", buildJsonArray {
            for (b in boards.list) add(buildJsonObject {
                put("board", b.boardId)
                put("slot", b.slot)
            })
        })
    }.toString()

    /**
     * The boards of a sidecar. Not this format, not JSON, null or no `"boards"`: none. Bad entries are skipped; the first
     * part a board was given, and the first board a sound was given to, win.
     */
    fun decodeBoards(text: String?): PuppetBoards {
        val root = formatRoot(text) ?: return PuppetBoards()
        val list = root["boards"] as? JsonArray ?: return PuppetBoards()
        var out = PuppetBoards()
        for (e in list) {
            val o = e as? JsonObject ?: continue
            val board = (o["board"] as? JsonPrimitive)?.contentOrNull ?: continue
            val slot = (o["slot"] as? JsonPrimitive)?.contentOrNull ?: continue
            if (out.of(board) != null || (PuppetSlots.isSound(slot) && out.list.any { it.slot == slot })) continue
            out = PuppetBoardMath.assign(out, board, slot)
        }
        return out
    }

    /** Pins from either shape. Not this format, not JSON, or null: no pins. Bad entries are skipped, the first of a role wins. */
    fun decode(text: String?): PuppetPins {
        val root = formatRoot(text) ?: return PuppetPins()
        val list = root["pins"] as? JsonArray ?: return PuppetPins()
        var out = PuppetPins()
        for (e in list) {
            val o = e as? JsonObject ?: continue
            val role = (o["role"] as? JsonPrimitive)?.contentOrNull ?: continue
            val x = (o["x"] as? JsonPrimitive)?.floatOrNull ?: continue
            val y = (o["y"] as? JsonPrimitive)?.floatOrNull ?: continue
            if (out.of(role) == null) out = PuppetPinMath.place(out, role, x, y)
        }
        return out
    }

    /** The JSON object of [text] when it is this format, else null. */
    private fun formatRoot(text: String?): JsonObject? {
        if (text.isNullOrBlank()) return null
        val root = try { Json.parseToJsonElement(text) as? JsonObject } catch (_: Exception) { null } ?: return null
        return if ((root["format"] as? JsonPrimitive)?.contentOrNull == FORMAT) root else null
    }

    private fun pinsJson(set: PuppetPins): JsonArray = buildJsonArray {
        for (p in set.pins) add(buildJsonObject {
            put("role", p.role)
            put("x", p.x)
            put("y", p.y)
        })
    }
}
