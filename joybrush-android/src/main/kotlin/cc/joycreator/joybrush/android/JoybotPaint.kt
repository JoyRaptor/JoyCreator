package cc.joycreator.joybrush.android

import android.os.Looper
import cc.joycreator.joybrush.android.fill.BucketSettings
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.fill.PixelColour
import cc.joycreator.joybrush.core.select.ColourAdjust
import cc.joycreator.joybrush.core.select.PaintFocus
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Joybot's hands on PAINT: the bucket and the gradient, and paint picked up with Select (all of a layer's, or what lies in a box), then moved,
 * turned, sized, flipped, copied, deleted, filled or adjusted. The same calls the bucket and Select's own row use; coordinates are percent of
 * the page. Every line is its own turn on the screen's thread, because picking paint up is answered by the drawing's thread; the lines of one
 * request are still one Undo. Not for the main thread.
 */
object JoybotPaint {

    const val KNOWN = "layer <layer>, fill <x,y|page|selection> #RRGGBB, gradient <page|selection|x,y> #A #B [radial], all, box x,y w,h, none," +
        " move dx,dy, scale f[,f], rotate deg, flip [vertical], duplicate, delete, adjust <what> <amount>"

    /** Which lines take paint away for good looks (they are asked about first). */
    @JvmStatic
    fun deletes(lines: List<String>): Boolean = lines.any { Regex("(?i)^\\s*(delete|remove|erase)\\b").containsMatchIn(it) }

    @JvmStatic @Throws(HandsException::class)
    fun run(lines: List<String>, token: String?): String {
        check(Looper.myLooper() != Looper.getMainLooper()) { "not on the main thread" }
        val done = ArrayList<String>()
        var holding = false
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val verb = line.lowercase(Locale.US).substringBefore(' ')
            done.add(try { one(line, verb, token) } catch (x: HandsException) {
                throw if (done.isEmpty()) x else HandsException("${x.message} (Done before that: ${done.joinToString(" ")})")
            })
            holding = verb in setOf("all", "box", "inside")
        }
        if (done.isEmpty()) throw HandsException("Say what to do: $KNOWN.")
        // paint picked up in the last line stays in hand for the next request; anything else is put down
        if (!holding) JoybotHands.onUi(null, group = false) { e -> JoybotAsk.more(e).settle() }
        return done.joinToString("\n")
    }

    private fun one(line: String, verb: String, token: String?): String {
        val rest = line.substring(verb.length).trim()
        return when (verb) {
            "layer", "on" -> JoybotHands.onUi(null, group = false) { e ->
                JoybotAsk.more(e).settle()
                val l = JoybotHands.resolve(e.canvas, rest)
                e.canvas.selectLayer(l.id)
                "On “${l.name}”:"
            }
            "all" -> pickAll()
            "box", "inside" -> pickBox(rest)
            "none", "deselect" -> JoybotHands.onUi(null, group = false) { e -> JoybotAsk.more(e).settle(); "Put the paint down." }
            "fill", "bucket" -> fill(rest, token)
            "gradient" -> gradient(rest, token)
            "adjust" -> adjust(rest, token)
            "move", "scale", "resize", "rotate", "turn", "flip", "mirror", "duplicate", "copy", "delete", "remove", "erase" -> {
                val said = if (verb == "erase") "delete" else line
                changing(token) { e ->
                    val tool = held(e)
                    JoybotSelect.run(tool, listOf(said), e.canvas.pageWidth, e.canvas.pageHeight, e.brushes(), e::newLineId)
                        .replace("Deleted the selected lines.", "Deleted the picked paint.").replace("Moved by", "Moved the paint by")
                }
            }
            else -> throw HandsException("I don't know “$line”. Paint commands: $KNOWN.")
        }
    }

    // ------------------------------------------------------------------ picking paint up

    private fun held(e: JoybotEnv): cc.joycreator.joybrush.androidkit.select.SelectTool {
        val tool = e.selectTool() ?: throw HandsException("The Select tool isn't ready yet; try again in a moment.")
        if (!tool.canFill) throw HandsException("Pick the paint up first: “all” (everything on the layer) or “box x,y w,h”.")
        return tool
    }

    private fun pickAll(): String {
        var name = ""
        val box = JoybotAsk.answer<RectPx> { e, done ->
            JoybotAsk.more(e).settle()
            val c = e.canvas
            name = c.layers.active.name
            c.unseenSentence(c.activeLayerId, "paint")?.let { throw HandsException(it) }
            c.paintBox(c.activeLayerId, done)
        } ?: throw HandsException("There is no paint on “$name”.")
        pick(box)
        return "Picked up all the paint on “$name”."
    }

    private fun pickBox(rest: String): String {
        val n = JoybotAsk.numbers(rest)
        if (n.size < 4 || n[2] <= 0f || n[3] <= 0f) throw HandsException("Say it as: box x,y width,height (percent of the page).")
        val box = JoybotHands.onUi(null, group = false) { e ->
            JoybotAsk.more(e).settle()
            val (x0, y0) = at(e.canvas, n[0], n[1]); val (x1, y1) = at(e.canvas, n[0] + n[2], n[1] + n[3])
            RectPx(x0.roundToInt(), y0.roundToInt(), maxOf(1, (x1 - x0).roundToInt()), maxOf(1, (y1 - y0).roundToInt()))
        }
        pick(box)
        return "Picked up the paint in that box."
    }

    private fun pick(r: RectPx) {
        JoybotHands.onUi(null, group = false) { e ->
            val tool = e.selectTool() ?: throw HandsException("The Select tool isn't ready yet; try again in a moment.")
            tool.updateView(e.canvas.view)
            tool.selectAllPaint(r.x.toDouble(), r.y.toDouble(), (r.x + r.w).toDouble(), (r.y + r.h).toDouble())
        }
        // the drawing's thread has answered by now: paint that could not be picked up is no selection any more
        JoybotHands.onUi(null, group = false) { e ->
            if (e.selectTool()?.canFill != true) throw HandsException("That paint can't be picked up (no paint there, a locked layer, or editable lines: joybrush_select works on lines).")
        }
    }

    // ------------------------------------------------------------------ filling

    private fun colour(rest: String): Int? = JoybotAsk.colours(rest).firstOrNull()

    private fun even(argb: Int): (RectPx) -> PixelColour = { PixelColour { _, _ -> argb } }

    private fun fill(rest: String, token: String?): String {
        val argb = colour(rest)
        val low = rest.lowercase(Locale.US)
        val n = JoybotAsk.numbers(JoybotAsk.plain(rest))
        return changing(token) { e ->
            val c = e.canvas
            val ink = argb ?: c.strokeColor
            when {
                low.startsWith("selection") || low.startsWith("it") || low.startsWith("paint") -> {
                    if (!held(e).fill(ink)) throw HandsException("Nothing to fill there.")
                    "Filled the picked area with ${hex(ink)}."
                }
                low.startsWith("page") || low.startsWith("layer") -> { settle(e); c.fillPage(even(ink)); "Filled the page of “${c.layers.active.name}” with ${hex(ink)}." }
                n.size >= 2 -> {
                    settle(e)
                    val (x, y) = at(c, n[0], n[1])
                    c.tapFill(x, y, even(ink))
                    "Filled the shape at ${JoybotAsk.pct(n[0])},${JoybotAsk.pct(n[1])} with ${hex(ink)} on “${c.layers.active.name}”."
                }
                else -> throw HandsException("Say it as: fill x,y #RRGGBB (percent of the page), fill page #RRGGBB, or fill selection #RRGGBB.")
            }
        }
    }

    private fun gradient(rest: String, token: String?): String {
        val colours = JoybotAsk.colours(rest)
        if (colours.size < 2) throw HandsException("A gradient needs two to ${BucketSettings.MAX_COLOURS} colours, for example: gradient page #FFB347 #3A1C71.")
        if (colours.size > BucketSettings.MAX_COLOURS) throw HandsException("A gradient holds at most ${BucketSettings.MAX_COLOURS} colours.")
        val low = rest.lowercase(Locale.US)
        val s = BucketSettings(if (low.contains("radial") || low.contains("round")) BucketSettings.Kind.RADIAL else BucketSettings.Kind.LINEAR,
            extras = colours.drop(1))
        val from = Regex("from\\s+(-?[\\d.]+)\\s*,\\s*(-?[\\d.]+)\\s+to\\s+(-?[\\d.]+)\\s*,\\s*(-?[\\d.]+)").find(low)
        val line = from?.groupValues?.drop(1)?.map { it.toFloatOrNull() ?: throw HandsException("“${from.value}” isn't two points.") }
        val n = JoybotAsk.numbers(JoybotAsk.plain(low.replace(from?.value ?: "\u0000", " ")))
        val said = "a ${if (s.kind == BucketSettings.Kind.RADIAL) "round" else "straight"} gradient (${colours.joinToString { hex(it) }})"
        return changing(token) { e ->
            val c = e.canvas
            val shade: (RectPx) -> PixelColour = { b ->
                if (line == null) s.shadeOver(colours[0], b)
                else { val (x0, y0) = at(c, line[0], line[1]); val (x1, y1) = at(c, line[2], line[3]); s.shadeAlong(colours[0], x0, y0, x1, y1) }
            }
            when {
                Regex("\\b(selection|picked)\\b").containsMatchIn(low) -> {
                    val tool = held(e)
                    val q = tool.boxDoc ?: throw HandsException("Nothing is picked up.")
                    val xs = listOf(q[0], q[2], q[4], q[6]); val ys = listOf(q[1], q[3], q[5], q[7])
                    val b = RectPx(xs.min().toInt(), ys.min().toInt(), maxOf(1, (xs.max() - xs.min()).toInt()), maxOf(1, (ys.max() - ys.min()).toInt()))
                    if (!tool.fill(colours[0], shade(b))) throw HandsException("Nothing to fill there.")
                    "Filled the picked area with $said."
                }
                n.size >= 2 -> {
                    settle(e)
                    val (x, y) = at(c, n[0], n[1])
                    c.tapFill(x, y, shade)
                    "Filled the shape at ${JoybotAsk.pct(n[0])},${JoybotAsk.pct(n[1])} with $said."
                }
                else -> { settle(e); c.fillPage(shade); "Filled the page of “${c.layers.active.name}” with $said." }
            }
        }
    }

    // ------------------------------------------------------------------ adjusting

    /** "brightness 20 contrast -10 warmth 15": each -100..100 from where the paint is (hue in degrees), as Select's Adjust colour sliders go. */
    internal fun adjustment(rest: String): ColourAdjust {
        var a = ColourAdjust.NEUTRAL
        val pairs = Regex("([a-zA-Z][a-zA-Z ]*?)\\s*[:=]?\\s*([+-]?\\d+(?:\\.\\d+)?)\\s*%?").findAll(rest).toList()
        if (pairs.isEmpty()) throw HandsException("Say what and how much, for example: adjust brightness 20 contrast -10. $ADJUSTS")
        for (m in pairs) {
            val name = m.groupValues[1].trim().lowercase(Locale.US).removePrefix("and ").trim()
            val v = m.groupValues[2].toFloat()
            val p = v.coerceIn(-100f, 100f)
            val up = p.coerceAtLeast(0f)
            a = when (name) {
                "hue" -> a.copy(hueDegrees = v.coerceIn(-180f, 180f))
                "saturation" -> a.copy(saturation = 1f + p / 100f)
                "brightness" -> a.copy(brightness = 1f + p / 100f)
                "contrast" -> a.copy(contrast = 1f + p / 100f)
                "shadows" -> a.copy(black = up / 200f)
                "midtones" -> a.copy(gamma = 3.0.pow(p / 100.0).toFloat())
                "highlights" -> a.copy(white = 1f - (if (p < 0) -p else 0f) / 200f)
                "warmth", "temperature" -> a.copy(temperature = p / 100f)
                "tint" -> a.copy(tint = p / 100f)
                "blur" -> a.copy(blur = reach(up))
                "sharpen", "sharpness" -> a.copy(sharpen = up / 50f)
                "soft edge", "feather" -> a.copy(softEdge = reach(up))
                else -> throw HandsException("“$name” isn't one of the sliders. $ADJUSTS")
            }
        }
        if (a.isNeutral) throw HandsException("That changes nothing. $ADJUSTS")
        return a
    }

    private const val ADJUSTS = "Sliders, -100 to 100: hue (degrees, -180 to 180), saturation, brightness, contrast, midtones, warmth, tint;" +
        " shadows, blur, sharpen, soft edge (0 to 100); highlights (-100 to 0)."

    /** Select's own slider curve: fine steps first, the longest at 100. */
    private fun reach(p: Float): Int = if (p <= 0f) 0 else 1 + (p * p / 10_000f * (PaintFocus.MOST - 1)).roundToInt()

    private fun adjust(rest: String, token: String?): String {
        val a = adjustment(rest)
        return changing(token) { e -> held(e); JoybotAsk.more(e).adjustSelection(a); "Adjusted the picked paint: ${rest.trim()}." }
    }

    // ------------------------------------------------------------------ helpers

    private fun settle(e: JoybotEnv) = JoybotAsk.more(e).settle()

    /** Percent of the page as document pixels; a cropped page does not start at 0,0. */
    internal fun at(c: JbCanvasView, x: Float, y: Float): Pair<Float, Float> {
        val p = c.pageRect
        return p.x + x / 100f * p.w to p.y + y / 100f * p.h
    }

    /** One change; the drawing must really have changed when its own thread is done (paint says no in a note on the screen, not here). */
    private fun changing(token: String?, block: (JoybotEnv) -> String): String {
        var before = 0L
        val said = JoybotHands.onUi(token) { e -> before = e.canvas.boardContentRevision; block(e) }
        val after = JoybotHands.onUi(null, group = false) { e -> e.canvas.boardContentRevision }
        if (after == before) throw HandsException("Nothing changed: JoyBrush couldn't do that there (it says why on the screen).")
        return said
    }

    private fun hex(argb: Int) = String.format(Locale.US, "#%06X", 0xFFFFFF and argb)
}
