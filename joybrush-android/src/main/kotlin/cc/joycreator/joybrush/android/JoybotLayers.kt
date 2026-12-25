package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.doc.BlendMode
import cc.joycreator.joybrush.core.layers.BlendNames
import cc.joycreator.joybrush.core.layers.LayerState
import java.util.Locale

/** Joybot's layer commands beyond the list itself: blending, merging, clipping, masks, clearing and flattening, as a layer's own menu does them. */
internal object JoybotLayers {

    const val KNOWN = "blend, merge, clip, unclip, mask, unmask, clear, flatten"

    /** What [line] did, or null when it is none of these. Main thread, inside [JoybotHands.onUi]. */
    fun line(e: JoybotEnv, c: JbCanvasView, line: String): String? {
        val low = line.lowercase(Locale.US)
        val verb = low.substringBefore(' ')
        val anyway = Regex("(?i)\\s+anyway$").containsMatchIn(line)
        val rest = line.substring(verb.length).replace(Regex("(?i)\\s+anyway$"), "").trim()
        when (verb) {
            "blend" -> {
                val m = Regex("(?i)^(.+?)\\s+(?:to|as)\\s+(.+)$").find(rest)
                val (who, how) = if (m != null) m.groupValues[1] to m.groupValues[2] else twoWords(rest)
                val l = JoybotHands.resolve(c, who)
                val mode = mode(how)
                if (l.blend == mode) return "“${l.name}” blends as ${words(mode)} already."
                c.setLayerBlend(l.id, mode)
                return "“${l.name}” now blends as ${words(mode)}."
            }
            "clip" -> {
                val l = JoybotHands.resolve(c, rest)
                if (l.clip) return "“${l.name}” is clipped already."
                c.setClip(l.id, true)
                return "“${l.name}” shows only where the layer below it has paint."
            }
            "unclip" -> {
                val l = JoybotHands.resolve(c, rest)
                if (!l.clip) return "“${l.name}” isn't clipped."
                c.setClip(l.id, false)
                return "“${l.name}” isn't clipped any more."
            }
            "mask" -> {
                val l = JoybotHands.resolve(c, rest)
                c.addMask(l.id)
                // the button leaves the brush on the mask; a request goes on painting the picture
                c.setEditingMask(false)
                return "“${l.name}” has a mask now. Tap the mask in the layer list to paint on it: what is painted there hides the layer."
            }
            "unmask" -> {
                val l = JoybotHands.resolve(c, rest)
                if (!l.hasMask) throw HandsException("“${l.name}” has no mask.")
                c.deleteMask(l.id)
                return "Threw away the mask of “${l.name}”. Undo brings it back."
            }
            "clear", "empty" -> {
                JoybotAsk.more(e).settle()
                if (rest.lowercase(Locale.US) in setOf("all", "everything", "the drawing", "drawing", "every layer")) {
                    c.clearDrawing()
                    return "Emptied every layer that isn't locked. Undo brings it all back."
                }
                val l = if (rest.isEmpty()) c.layers.active else JoybotHands.resolve(c, rest)
                val was = c.activeLayerId
                if (l.id != was) c.selectLayer(l.id)
                c.clearCanvas()
                if (l.id != was) c.selectLayer(was)
                return "Emptied “${l.name}”. Undo brings it back."
            }
            "merge" -> {
                val l = JoybotHands.resolve(c, rest.replace(Regex("(?i)\\s+down$"), ""))
                val at = c.layers.indexOf(l.id)
                if (at == 0) throw HandsException("“${l.name}” is the bottom layer; there is nothing below it to merge into.")
                val lower = c.layers.layers[at - 1].name
                JoybotAsk.more(e).settle()
                asking(c) { c.mergeDown(l.id, e.selectedBoardId(), anyway) }
                return "Merged “${l.name}” into “$lower”. Undo parts them again."
            }
            "flatten" -> {
                JoybotAsk.more(e).settle()
                val r = rest.lowercase(Locale.US)
                val below = Regex("(?i)^(?:from\\s+)?(.+?)\\s+(?:and\\s+(?:everything\\s+)?|)(?:below|down)$").find(rest)
                if (below != null) {
                    val l = JoybotHands.resolve(c, below.groupValues[1])
                    asking(c) { c.flattenLower(l.id, anyway) }
                    return "Flattened “${l.name}” and the layers below it into one. Undo brings them back."
                }
                val drop = Regex("\\b(drop|discard|delete)\\b").containsMatchIn(r)
                if (c.hasHiddenLayers && !drop && !r.contains("keep"))
                    throw HandsException("Some layers are hidden. Ask which: “flatten keep hidden” leaves them as they are, “flatten drop hidden” throws them away.")
                asking(c) { c.flatten(drop, anyway) }
                return "Flattened what shows into one layer" + (if (drop && c.hasHiddenLayers) "; the hidden layers are gone" else "") + ". Undo brings the layers back."
            }
        }
        return null
    }

    /** ", blended as multiply, clipped, words “Hello”" for the drawing read in words; empty for a plain layer. */
    fun inWords(l: LayerState): String = buildString {
        if (l.blend != BlendMode.NORMAL) append(", blends as ").append(words(l.blend))
        if (l.clip) append(", clipped to the layer below")
        l.text?.let { append(", words “").append(it.words.replace(Regex("\\s+"), " ").take(60)).append("”") }
    }

    /** A merge or flatten that would change the picture is not asked about in a pop-up here: it is refused with the reason, and the person says. */
    private fun asking(c: JbCanvasView, go: () -> Unit) {
        val asks = c.onMergeWouldChange
        c.onMergeWouldChange = { why, _, _ ->
            c.onRefused?.invoke("$why Nothing was changed. If the person wants it all the same, say the line again ending in “anyway”.")
        }
        go()
        c.ensureBoardDocument { c.onMergeWouldChange = asks }   // after the drawing's thread has answered
    }

    private fun words(m: BlendMode) = BlendNames.name(m).lowercase(Locale.US)

    private fun mode(how: String): BlendMode {
        val q = how.trim().lowercase(Locale.US).replace(Regex("[\\s_-]+"), " ").replace(Regex("\\bcolor\\b"), "colour")
        return BlendNames.ORDER.firstOrNull { words(it) == q }
            ?: throw HandsException("“${how.trim()}” isn't a way to blend. Ways: ${BlendNames.ORDER.joinToString { words(it) }}.")
    }

    /** "2 color dodge" / "Sky multiply": the layer, then the way, which may be two words. */
    private fun twoWords(rest: String): Pair<String, String> {
        val w = rest.split(Regex("\\s+"))
        for (n in 2 downTo 1) if (w.size > n) {
            val how = w.takeLast(n).joinToString(" ")
            if (try { mode(how); true } catch (_: HandsException) { false }) return w.dropLast(n).joinToString(" ") to how
        }
        if (w.size < 2) throw HandsException("Say it as: blend <layer> to <way>, for example “blend 2 to multiply”.")
        return w.dropLast(1).joinToString(" ") to w.last()
    }
}
