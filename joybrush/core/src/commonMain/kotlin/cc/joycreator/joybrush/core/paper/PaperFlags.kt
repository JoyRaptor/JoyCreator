package cc.joycreator.joybrush.core.paper

/** STUB (failing-first commit): the real flag store lands in the next commit. */
enum class PaperFlag(val word: String, val plain: String) {
    KEEP("keep", "Keep"), PACK("maybe pack", "Maybe a pack"), CUT("don't like", "Don't like");
    companion object { fun after(flag: PaperFlag?): PaperFlag? = null }
}

data class PaperFlagEntry(val id: String, val name: String, val flag: String, val date: String = "")

class PaperFlags(val entries: List<PaperFlagEntry>) {
    fun flagOf(id: String): PaperFlag? = null
    fun set(id: String, name: String, flag: PaperFlag?, date: String): PaperFlags = this
    fun toJson(): String = "{}"
    fun shareText(today: String): String = ""
    companion object {
        val EMPTY = PaperFlags(emptyList())
        fun parseOrNull(text: String): PaperFlags? = EMPTY
    }
}
