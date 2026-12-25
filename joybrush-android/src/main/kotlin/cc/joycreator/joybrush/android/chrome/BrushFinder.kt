package cc.joycreator.joybrush.android.chrome

import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.imports.ImportNotes
import cc.joycreator.joybrush.core.chrome.BrushShelf
import java.text.Normalizer
import java.util.Locale

/**
 * BRA-1: finding a brush in the drawer. [find] answers its Find field; [sets] puts the brushes a person brought in back
 * under the sets they came with. Pure, so both are tested without a screen.
 */
object BrushFinder {

    /** Brushes of one set, in the set's own order. [name] is "" for the ones that came with none. */
    class BrushSet(val name: String, val brushes: List<BrushPreset>)

    private val MARKS = Regex("\\p{Mn}+")

    /** Case, accents and width aside, in any alphabet: "Crayón" is found by "crayon". */
    internal fun fold(s: String): String =
        MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFKD), "").lowercase(Locale.ROOT)

    /** [Index.find] for one question. */
    fun find(all: List<BrushPreset>, query: String): List<BrushPreset> = Index(all).find(query)

    private val PARTS = charArrayOf(' ', '-', '_', '.')
    private val SPACES = Regex("\\s+")

    /** The brushes with their words folded once: a letter typed asks hundreds of brushes again. */
    class Index(private val all: List<BrushPreset>) {
        private class Entry(val preset: BrushPreset, val name: String, val parts: List<String>, val rest: String)

        private val entries = all.map { p ->
            val name = fold(p.name)
            Entry(p, name, name.split(*PARTS), fold(BrushDrawerView.nameOf(BrushShelf.kindOf(p)) + "\n" + ImportNotes.setOf(p) + "\n" + ImportNotes.appOf(p)))
        }

        /**
         * Every brush that holds all the words of [query] in its name, its shelf's name, its set's name or the app it came
         * from. A name that starts with what was typed comes first, then a word in the name that does, then the rest.
         */
        fun find(query: String): List<BrushPreset> {
            val q = fold(query).trim()
            val words = q.split(SPACES).filter { it.isNotEmpty() }
            if (words.isEmpty()) return all
            return entries.mapNotNull { e ->
                if (!words.all { it in e.name || it in e.rest }) null
                else e.preset to when {
                    e.name.startsWith(q) -> 0
                    e.parts.any { it.startsWith(words[0]) } -> 1
                    words.all { it in e.name } -> 2
                    else -> 3
                }
            }.sortedBy { it.second }.map { it.first }
        }
    }

    /** The newest set first, brushes that came with none last. */
    fun sets(list: List<BrushPreset>): List<BrushSet> = list.groupBy { ImportNotes.setOf(it) }
        .map { (name, own) -> BrushSet(name, if (name.isEmpty()) own else own.sortedBy { ImportNotes.placeOf(it) }) }
        .sortedWith(compareBy<BrushSet> { it.name.isEmpty() }.thenByDescending { s -> s.brushes.maxOf { ImportNotes.whenOf(it) } })
}
