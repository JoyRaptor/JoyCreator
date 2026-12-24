package cc.joycreator.joybrush.core.brush.imports

import cc.joycreator.joybrush.core.brush.BrushPreset

/**
 * BRA-1: what a brush remembers about the file it came from, for the person: its set, its place in it, when it came in
 * and what could not come along. Kept in the brush's own `extensions`, so it travels with the brush file. Nothing here
 * changes how a brush paints.
 */
object ImportNotes {
    const val SET = "import.set"
    const val AT = "import.at"
    const val WHEN = "import.when"
    /** Plain words, one loss each, joined with [SEP]: "wet edges; its second tip". */
    const val LOST = "import.lost"
    private const val SEP = "; "
    private const val PREFIX = "import."
    private const val MOST = 3

    /** [p] as number [i] of the set [set], brought in at [now]. A set that names itself keeps its own name. */
    fun tagged(p: BrushPreset, set: String, i: Int, now: Long): BrushPreset {
        val own = p.extensions[SET]?.takeIf { it.isNotBlank() }
        // The converter writes "Set · Brush"; the shelf says the set once, above its brushes.
        val name = if (own == null) p.name else p.name.removePrefix("$own · ").ifBlank { p.name }
        return p.copy(name = name, extensions = p.extensions + mapOf(SET to (own ?: set), AT to i.toString(), WHEN to now.toString()))
    }

    /** [p] without these notes: the same brush from "Inks.abr" and "Inks (1).abr" is one brush. */
    fun bare(p: BrushPreset): BrushPreset = p.copy(extensions = p.extensions.filterKeys { !it.startsWith(PREFIX) })

    fun setOf(p: BrushPreset): String = p.extensions[SET].orEmpty()
    fun placeOf(p: BrushPreset): Int = p.extensions[AT]?.toIntOrNull() ?: 0
    fun whenOf(p: BrushPreset): Long = p.extensions[WHEN]?.toLongOrNull() ?: 0L

    /** The program a brush was made in, or nothing for one of ours. */
    fun appOf(p: BrushPreset): String = when (p.sourceFormat) {
        "abr" -> "Photoshop"
        "procreate" -> "Procreate"
        "kpp" -> "Krita"
        "myb" -> "MyPaint"
        else -> ""
    }

    /** What could not come along, in plain words; empty when all of it did (or the brush came in before this was kept). */
    fun lostOf(p: BrushPreset): List<String> = p.extensions[LOST]?.split(SEP)?.filter { it.isNotBlank() }.orEmpty()

    internal fun join(losses: Collection<String>): String = losses.joinToString(SEP)

    /** For the import's sentence: how many of [brushes] paint a little differently, and what most of them lost. Empty when none. */
    fun summary(brushes: List<BrushPreset>): String {
        val changed = brushes.count { lostOf(it).isNotEmpty() }
        if (changed == 0) return ""
        val most = brushes.flatMap { lostOf(it) }.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.take(MOST).map { it.key }
        val who = when {
            brushes.size == 1 -> "It"
            changed == brushes.size -> "They"
            else -> "$changed of them"
        }
        return " $who will paint a little differently: ${most.joinToString(", ") { short(it) }}."
    }

    /** "its second tip" as the sentence counts it: "no second tip"; "how strongly it smudges" stays as it is. */
    private fun short(lost: String): String {
        val words = lost.substringBefore(" (")
        if (listOf("how ", "what ", "the way ").any { words.startsWith(it) }) return words
        return "no " + words.removePrefix("its own ").removePrefix("its ").removePrefix("the ").removePrefix("a ")
    }

    /** For a brush's own settings: "From Photoshop, Inks. Not carried over: wet edges, its second tip." Empty for ours. */
    fun line(p: BrushPreset): String {
        val app = appOf(p)
        if (app.isEmpty()) return ""
        val from = "From $app" + setOf(p).let { if (it.isEmpty()) "" else ", $it" } + "."
        val lost = lostOf(p)
        return if (lost.isEmpty()) from else "$from Not carried over: ${lost.joinToString(", ")}."
    }
}
