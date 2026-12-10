package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.BrushRecipeEdits
import cc.joycreator.joybrush.core.brush.BrushValidate
import cc.joycreator.joybrush.core.brush.ENGINE_PUSH
import cc.joycreator.joybrush.core.brush.ENGINE_SMUDGE
import cc.joycreator.joybrush.core.chrome.BrushKnobs
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * P064 "Joybot the brush maker": the pure half. Joybot tunes a brush the way the person does, through the same
 * advanced-settings sliders ([BrushKnobs]: every knob a 0..1 position), and tries every brush with an offscreen
 * trial stroke before handing it over ([score]). No Android here, so the rules are unit-tested.
 */
object JoybotBrushMaker {

    /** The brush's settings as Joybot reads them: one line per slider, "key: label = 40% (shows 12 px)". */
    fun knobLines(p: BrushPreset): List<String> = BrushKnobs.forBrush(p).map { k ->
        val pos = k.get(p).coerceIn(0f, 1f)
        val value = if (k.toggle) (if (pos >= 0.5f) "on" else "off") else "${(pos * 100).roundToInt()}%"
        "${k.key}: ${k.label} = $value (shows ${k.show(p)})" + if (!k.slider) " [curve handle]" else ""
    }

    /** Settings words turned into slider positions: [positions] by knob key, [said] what each line did. */
    class Settings(val positions: Map<String, Float>, val said: List<String>)

    /**
     * Lines like "Hardness 80", "stamp.spacing = 25%", "Grain off", "flow +10" (a nudge from where it is now). A number is
     * percent of the slider, 0-100. A knob is named by its key, its label, or a part of its label that only it has.
     * Refuses with the brush's own knob names when a line names nothing.
     */
    @Throws(HandsException::class)
    fun settings(p: BrushPreset, lines: List<String>): Settings {
        val knobs = BrushKnobs.forBrush(p)
        val out = LinkedHashMap<String, Float>()
        val said = ArrayList<String>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val m = LINE.matchEntire(line)
                ?: throw HandsException("“$line” isn't a setting. Write the slider's name and a value 0-100, like “Hardness 80” or “Grain off”.")
            val name = m.groupValues[1].trim().trimEnd('=', ':').trim()
            val value = m.groupValues[2].trim().lowercase(Locale.US)
            val k = find(knobs, name)
                ?: throw HandsException("“${p.name}” has no setting called “$name”. Its settings: ${knobs.map { it.label }.distinct().joinToString()}.")
            val now = (out[k.key] ?: k.get(p)).coerceIn(0f, 1f)
            val pos = when {
                value in ON -> 1f
                value in OFF -> 0f
                k.toggle -> throw HandsException("${k.label} is on or off.")
                else -> {
                    val n = NUMBER.find(value)?.value?.toFloatOrNull()
                        ?: throw HandsException("“$line”: give ${k.label} a number 0-100.")
                    val nudge = value.startsWith("+") || value.startsWith("-")
                    ((if (nudge) now * 100 + n else n) / 100f)
                }
            }.coerceIn(0f, 1f)
            out[k.key] = pos
            said += "${k.label} ${if (k.toggle) (if (pos >= 0.5f) "on" else "off") else "${(pos * 100).roundToInt()}%"}"
        }
        if (out.isEmpty()) throw HandsException("No settings given. Read them first with joybrush_brush_knobs.")
        return Settings(out, said)
    }

    /** [p] with the slider [positions] laid on, in the screen's own knob order. */
    fun apply(p: BrushPreset, positions: Map<String, Float>): BrushPreset {
        var out = p
        for (k in BrushKnobs.forBrush(p)) positions[k.key]?.let { out = k.set(out, it.coerceIn(0f, 1f)) }
        return out
    }

    /**
     * A new brush from [base]: the sliders, a name, and the version its words need; refused when the recipe isn't sound
     * ([BrushValidate]), so a saved brush always opens again.
     */
    @Throws(HandsException::class)
    fun make(base: BrushPreset, positions: Map<String, Float>, name: String): BrushPreset {
        val clean = name.trim().replace(Regex("\\s+"), " ").take(40)
        if (clean.isEmpty()) throw HandsException("Give the new brush a name.")
        val made = BrushRecipeEdits.withRequiredVersion(apply(base, positions).copy(name = clean, author = "Joybot",
            sourceFormat = "native", license = base.license))
        val problems = BrushValidate.validate(made)
        if (problems.isNotEmpty()) throw HandsException("That brush wouldn't be sound: ${problems.first()}")
        return made
    }

    // ------------------------------------------------------------------ the trial stroke

    /**
     * What a trial stroke showed. [marked] = fraction of the picture the stroke changed; [gaps] = fraction of the stroke's
     * length with nothing on it; [thin]/[thick] = the stroke's narrow and wide widths (px, 10th and 90th percentile).
     */
    class Trial(val marked: Float, val gaps: Float, val thin: Int, val thick: Int) {
        val drew: Boolean get() = marked >= MIN_MARKED
        fun words(): String = if (!drew) "it drew nothing" else
            "it marked ${pct(marked)} of the test strip, ${if (thick > thin) "from $thin to $thick px wide" else "$thick px wide"}" +
                if (gaps >= GAP_NOTE) ", with gaps along ${pct(gaps)} of the stroke" else ", unbroken"
    }

    /**
     * Scores a trial picture (ARGB, row by row). The strip behind the stroke may be tinted or underpainted, so a pixel
     * counts as marked when it differs clearly from its column's usual colour (the median), not by its alpha alone: a wet
     * brush on underpaint and an eraser through it both count.
     */
    fun score(argb: IntArray, w: Int, h: Int): Trial {
        if (w <= 0 || h <= 0 || argb.size < w * h) return Trial(0f, 1f, 0, 0)
        val widths = IntArray(w)
        val column = IntArray(h)
        var total = 0
        for (x in 0 until w) {
            for (y in 0 until h) column[y] = argb[y * w + x]
            val usual = median(column)
            var n = 0
            for (y in 0 until h) if (differs(column[y], usual)) n++
            widths[x] = n; total += n
        }
        val first = widths.indexOfFirst { it > 0 }
        if (first < 0) return Trial(0f, 1f, 0, 0)
        val last = widths.indexOfLast { it > 0 }
        val span = last - first + 1
        val empty = (first..last).count { widths[it] == 0 }
        val inked = (first..last).map { widths[it] }.filter { it > 0 }.sorted()
        val thin = inked[(inked.size * 0.1f).toInt().coerceAtMost(inked.size - 1)]
        val thick = inked[(inked.size * 0.9f).toInt().coerceAtMost(inked.size - 1)]
        return Trial(total.toFloat() / (w * h), empty.toFloat() / span, thin, thick)
    }

    /**
     * Whether a trial stroke of [p] can be judged by [score]. The preview lays a smudge or push brush over a checkerboard
     * (to drag) and an eraser over a strip (to cut), and those grounds read as marks; such brushes are handed over with
     * their trial picture to judge by eye.
     */
    fun judged(p: BrushPreset): Boolean = p.engine != ENGINE_SMUDGE && p.engine != ENGINE_PUSH && p.blend != "erase"

    /** What Joybot says of a trial it could not judge ([judged] false). */
    const val UNJUDGED = "it works on paint already there, so the trial picture shows what it does"

    /**
     * Whether [made] may be handed over, against the brush it came from ([before]). Refused when it draws nothing, or when
     * it breaks into gaps the old brush did not have (a dotted brush that was always dotted is fine). Null = hand it over.
     */
    fun refusal(made: Trial, before: Trial?): String? {
        if (!made.drew) return "I tried it and it drew nothing on the test strip, so I didn't hand it over. Try more opacity, flow or size."
        val was = before?.gaps ?: 0f
        if (made.gaps - was > GAP_BREAK) return "I tried it and the stroke broke apart (gaps along ${pct(made.gaps)} of it" +
            (if (before != null) " where the old brush had ${pct(was)}" else "") + "), so I didn't hand it over. Try less spacing."
        return null
    }

    // ------------------------------------------------------------------ helpers

    private fun find(knobs: List<BrushKnobs.Knob>, name: String): BrushKnobs.Knob? {
        val n = name.lowercase(Locale.US)
        knobs.firstOrNull { it.key.lowercase(Locale.US) == n || it.label.lowercase(Locale.US) == n }?.let { return it }
        val part = knobs.filter { it.label.lowercase(Locale.US).contains(n) || it.key.lowercase(Locale.US).endsWith(".$n") }
        return part.singleOrNull()
    }

    private fun median(c: IntArray): Int = c.sortedBy { luma(it) }[c.size / 2]

    /** Premultiplied brightness 0..255 with alpha, so see-through counts as dark. */
    private fun luma(c: Int): Int {
        val a = c ushr 24; val r = (c shr 16) and 255; val g = (c shr 8) and 255; val b = c and 255
        return ((r * 54 + g * 183 + b * 19) shr 8) * a / 255
    }

    private fun differs(c: Int, usual: Int): Boolean {
        val da = abs((c ushr 24) - (usual ushr 24))
        val dr = abs(((c shr 16) and 255) - ((usual shr 16) and 255))
        val dg = abs(((c shr 8) and 255) - ((usual shr 8) and 255))
        val db = abs((c and 255) - (usual and 255))
        return maxOf(da, dr, dg, db) > DIFF
    }

    private fun pct(f: Float) = "${(f * 100).roundToInt()}%"

    private val LINE = Regex("(.+?)\\s*[=:]?\\s*([+-]?\\d+(?:\\.\\d+)?\\s*%?|on|off|yes|no|true|false)\\s*$", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("[+-]?\\d+(?:\\.\\d+)?")   // signed: "-10" nudges down
    private val ON = setOf("on", "yes", "true")
    private val OFF = setOf("off", "no", "false")
    private const val DIFF = 28
    const val MIN_MARKED = 0.002f
    const val GAP_NOTE = 0.05f
    const val GAP_BREAK = 0.15f
}
