package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.select.SelectTool
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.SelectionState
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

/**
 * BOT4-b: Joybot's words for the Select tool, on the editable LINES of the layer being painted on. Every command is one of the
 * Select row's own actions ([SelectTool.recolour], [SelectTool.flip], the box's move), so what Joybot does is what the person's
 * fingers could do, with the same refusals; [JoybotHands.select] wraps the request in one Undo press.
 * Coordinates and moves are PERCENT of the page, like joybrush_draw. Paint (pixel) selections stay a finger job for now.
 */
object JoybotSelect {

    @Throws(HandsException::class)
    fun run(tool: SelectTool, lines: List<String>, page: RectPx, brushes: List<BrushPreset>, newId: () -> String): String {
        val said = ArrayList<String>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            said += one(tool, line, page, brushes, newId)
        }
        if (said.isEmpty()) throw HandsException("Give select lines like “all” then “recolour #FF0000”.")
        val n = count(tool)
        return said.joinToString("\n") + "\n" + if (n == 0) "Nothing is selected now." else "$n line${if (n == 1) "" else "s"} selected now."
    }

    fun count(tool: SelectTool): Int = (tool.selection as? SelectionState.Lines)?.ids?.size ?: 0

    private fun need(tool: SelectTool, what: String) {
        if (count(tool) == 0) throw HandsException("Select some lines first (\"all\", \"last 3\", \"inside x,y w,h\"), then $what.")
    }

    private fun numbers(s: String): List<Float> = Regex("-?\\d+(?:\\.\\d+)?").findAll(s).map { it.value.toFloat() }.toList()

    private fun one(tool: SelectTool, line: String, page: RectPx, brushes: List<BrushPreset>, newId: () -> String): String {
        val w = page.w.toFloat(); val h = page.h.toFloat()
        val low = line.lowercase(Locale.US)
        val verb = low.substringBefore(' ')
        val rest = line.substring(verb.length).trim()
        val n = numbers(rest)
        fun refused(what: String): Nothing = throw HandsException("JoyBrush wouldn't $what (are the lines locked, or on another layer?).")
        when (verb) {
            "all" -> { if (!tool.selectAllLines()) throw HandsException("This layer has no editable lines to select (paint isn't lines)."); return "Selected every line on this layer." }
            "none", "clear", "deselect" -> { tool.end(); return "Selection cleared." }
            "invert" -> { tool.invertSelection(); return "Inverted the selection." }
            "same", "alike" -> {
                need(tool, "pick lines like them")
                val by = if (low.contains("brush")) SelectTool.Alike.BRUSH else SelectTool.Alike.COLOUR
                if (!tool.selectAlike(by)) refused("find matching lines")
                return "Added every line of the same ${if (by == SelectTool.Alike.BRUSH) "brush" else "colour"}."
            }
            "last", "newest" -> {
                val k = n.firstOrNull()?.toInt() ?: 1
                val all = tool.benchActiveLines()
                if (all.isEmpty()) throw HandsException("This layer has no editable lines to select.")
                tool.selectAddresses(all.takeLast(k.coerceAtLeast(1)).map { it.address })
                return "Selected the newest ${minOf(k, all.size)} line${if (k == 1) "" else "s"}."
            }
            "inside", "within", "box" -> {
                if (n.size < 4) throw HandsException("Say it as: inside x,y width,height (percent of the page).")
                val x0 = page.x + n[0] / 100f * w; val y0 = page.y + n[1] / 100f * h; val x1 = x0 + n[2] / 100f * w; val y1 = y0 + n[3] / 100f * h
                val hit = tool.benchActiveLines().filter { l ->
                    val g = l.geometry
                    g.xs.indices.all { i -> g.xs[i] in x0..x1 && g.ys[i] in y0..y1 }
                }
                if (hit.isEmpty()) throw HandsException("No whole line lies inside that box.")
                tool.selectAddresses(hit.map { it.address })
                return "Selected ${hit.size} line${if (hit.size == 1) "" else "s"} inside the box."
            }
            "recolour", "recolor", "colour", "color" -> {
                need(tool, "recolour them")
                val m = Regex("#?([0-9a-fA-F]{6})").find(rest) ?: throw HandsException("A colour is #RRGGBB.")
                val argb = (0xFF shl 24) or m.groupValues[1].toInt(16)
                if (!tool.recolour(argb)) refused("recolour them")
                return "Recoloured to #${m.groupValues[1].uppercase(Locale.US)}."
            }
            "brush", "rebrush" -> {
                need(tool, "change their brush")
                val r = rest.lowercase(Locale.US)
                val b = brushes.firstOrNull { it.id.lowercase(Locale.US) == r || it.name.lowercase(Locale.US) == r }
                    ?: brushes.filter { it.name.lowercase(Locale.US).contains(r) }.singleOrNull()
                    ?: throw HandsException("No single brush is called “$rest”.")
                if (!tool.rebrush(b.id)) throw HandsException("“${b.name}” can't draw lines (only line brushes can).")
                return "Lines now drawn with ${b.name}."
            }
            "flip", "mirror" -> {
                need(tool, "flip them")
                val vertical = low.contains("vert") || low.contains("up")
                if (!tool.flip(!vertical)) refused("flip them")
                return "Flipped ${if (vertical) "upside down" else "left to right"}."
            }
            "duplicate", "copy" -> { need(tool, "duplicate them"); if (!tool.duplicate(newId)) refused("duplicate them"); return "Duplicated; the copy is selected." }
            "delete", "remove" -> { need(tool, "delete them"); if (!tool.deleteSelection()) refused("delete them"); return "Deleted the selected lines." }
            "lock" -> { need(tool, "lock them"); if (!tool.lockSelection(true)) refused("lock them"); return "Locked them." }
            "unlock" -> { need(tool, "unlock them"); if (!tool.lockSelection(false)) refused("unlock them"); return "Unlocked them." }
            "group" -> { need(tool, "group them"); if (!tool.groupSelection(newId())) refused("group them"); return "Grouped them." }
            "smooth", "straighten" -> {
                need(tool, "smooth them")
                val by = n.firstOrNull() ?: if (verb == "straighten") 100f else 50f
                if (by !in 0f..100f) throw HandsException("Smooth is a percent: 0 as drawn, 50 bumps out, 100 straight.")
                if (!tool.smooth(by / 100f, done = true)) refused("smooth them")
                return if (by >= 100f) "Made them straight." else "Smoothed them ${fmt(by)}%."
            }
            "layer" -> {
                need(tool, "move them to another layer")
                val to = tool.layersForSelection()
                val id = to.firstOrNull { it.second.equals(rest, ignoreCase = true) }?.first
                    ?: throw HandsException("Say it as: layer <name>. They can go to: ${to.joinToString { it.second }.ifEmpty { "no other layer now" }}.")
                if (!tool.moveToLayer(id)) refused("move them there")
                return "Moved them to $rest."
            }
            "join" -> { need(tool, "join them"); if (!tool.joinSelection()) refused("join them"); return "Joined them into one line." }
            "ungroup" -> { need(tool, "ungroup them"); if (!tool.groupSelection(null)) refused("ungroup them"); return "Ungrouped them." }
            "thicker", "thinner", "weight" -> {
                need(tool, "change their weight")
                var f = n.firstOrNull() ?: if (verb == "thinner") 0.75f else 1.33f
                if (verb == "thinner" && f > 1f) f = 1f / f
                if (f !in 0.1f..10f) throw HandsException("Weight is a factor from 0.1 to 10.")
                if (!tool.reweight(f, done = true)) refused("change their weight")
                return "Line weight ×${"%.2f".format(Locale.US, f)}."
            }
            "move" -> {
                need(tool, "move them")
                if (n.size < 2) throw HandsException("Say it as: move dx,dy (percent of the page; + is right and down).")
                val dx = n[0] / 100f * w; val dy = n[1] / 100f * h
                box(tool) { q -> FloatArray(8) { i -> q[i] + if (i % 2 == 0) dx else dy } } ?: refused("move them")
                return "Moved by ${fmt(n[0])}%, ${fmt(n[1])}% of the page."
            }
            "scale", "resize" -> {
                need(tool, "scale them")
                val sx = n.getOrNull(0) ?: throw HandsException("Say it as: scale <factor> (or scale fx,fy).")
                val sy = n.getOrNull(1) ?: sx
                if (sx !in 0.05f..20f || sy !in 0.05f..20f) throw HandsException("Scale is a factor from 0.05 to 20.")
                box(tool) { q -> about(q) { x, y -> x * sx to y * sy } } ?: refused("scale them")
                return "Scaled ×${fmt(sx)}${if (sy != sx) " × ${fmt(sy)}" else ""} about their middle."
            }
            "rotate", "turn" -> {
                need(tool, "turn them")
                val deg = n.firstOrNull() ?: throw HandsException("Say it as: rotate <degrees> (+ is clockwise).")
                val r = Math.toRadians(deg.toDouble()); val c = cos(r).toFloat(); val s = sin(r).toFloat()
                box(tool) { q -> about(q) { x, y -> (x * c - y * s) to (x * s + y * c) } } ?: refused("turn them")
                return "Turned ${fmt(deg)}° about their middle."
            }
            else -> throw HandsException("Select lines I know: all, none, invert, same colour|brush, last <n>, inside x,y w,h, recolour #RRGGBB,"
                + " brush <name>, flip [vertical], duplicate, delete, lock, unlock, group, ungroup, join, smooth <percent>, straighten, layer <name>, thicker|thinner [factor],"
                + " move dx,dy, scale f[,f], rotate deg. Not “$line”.")
        }
    }

    private fun fmt(f: Float) = if (f == f.toInt().toFloat()) f.toInt().toString() else "%.2f".format(Locale.US, f)

    /** Moves the selection's box corners through [to] as one box gesture (the box's own begin, move, commit: ONE step). */
    private fun box(tool: SelectTool, to: (FloatArray) -> FloatArray): Unit? {
        val q = tool.boxDoc ?: return null
        tool.beginBox()
        if (!tool.boxTo(to(q.copyOf()))) { tool.cancelBox(); return null }
        return if (tool.commitBox()) Unit else null
    }

    /** [q]'s corners mapped by [f] about the box's centre. */
    private fun about(q: FloatArray, f: (Float, Float) -> Pair<Float, Float>): FloatArray {
        val cx = (q[0] + q[2] + q[4] + q[6]) / 4f
        val cy = (q[1] + q[3] + q[5] + q[7]) / 4f
        val out = FloatArray(8)
        for (i in 0 until 4) {
            val (x, y) = f(q[2 * i] - cx, q[2 * i + 1] - cy)
            out[2 * i] = cx + x; out[2 * i + 1] = cy + y
        }
        return out
    }
}
