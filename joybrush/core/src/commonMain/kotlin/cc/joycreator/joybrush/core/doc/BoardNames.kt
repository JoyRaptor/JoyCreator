package cc.joycreator.joybrush.core.doc

/** Board names a person can tell apart: every new image board was called "Image", so a list of boards read Image, Image, Image. */
object BoardNames {
    /** [base], or "[base] 2", "[base] 3"... when a board is called that already (capitals and outer spaces make no difference). */
    fun free(base: String, taken: Collection<String>): String {
        val used = taken.mapTo(HashSet()) { it.trim().lowercase() }
        var name = base
        var n = 2
        while (name.trim().lowercase() in used) name = "$base ${n++}"
        return name
    }

    /** What to call each of [boards] (id to name, in order) in a list: its own name, numbered where an earlier one has it. */
    fun distinct(boards: List<Pair<String, String>>): Map<String, String> {
        val all = boards.map { it.second }
        val out = LinkedHashMap<String, String>()
        for ((id, name) in boards) {
            // A number already used by a later board's own name is skipped, so no board loses the name it was given.
            val first = out.values.none { it.trim().equals(name.trim(), ignoreCase = true) }
            out[id] = if (name.isBlank() || first) name else free(name, all + out.values)
        }
        return out
    }
}
