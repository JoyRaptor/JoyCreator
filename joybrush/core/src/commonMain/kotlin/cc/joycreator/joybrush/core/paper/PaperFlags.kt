package cc.joycreator.joybrush.core.paper

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/**
 * The owner's verdict on one paper (12-05): he paints on every paper, then decides what ships, what becomes a paid pack
 * later, and what is cut. [word] is what the file says; [plain] is what the app says.
 */
enum class PaperFlag(val word: String, val plain: String) {
    KEEP("keep", "Keep"),
    PACK("maybe pack", "Maybe a pack"),
    CUT("don't like", "Don't like");

    companion object {
        /** One tap on a paper's flag: none, Keep, Maybe a pack, Don't like, then none again. */
        fun after(flag: PaperFlag?): PaperFlag? = when (flag) {
            null -> KEEP
            KEEP -> PACK
            PACK -> CUT
            CUT -> null
        }

        /** The words a person may type by hand, any case, with or without the apostrophe. Null: a word we don't know. */
        fun fromWord(word: String): PaperFlag? {
            val w = word.trim().lowercase().replace("’", "'").replace("'", "").replace(Regex("\\s+"), " ")
            return when (w) {
                "keep", "kept", "yes", "ship" -> KEEP
                "maybe pack", "maybe a pack", "pack", "maybe" -> PACK
                "dont like", "do not like", "cut", "no", "remove" -> CUT
                else -> null
            }
        }
    }
}

/** One line of the file. [flag] stays the person's own word, so a word the app doesn't know is kept, never lost. */
@Serializable data class PaperFlagEntry(
    val id: String,
    val name: String = "",
    val flag: String = "",
    val date: String = "",
)

@Serializable private data class PaperFlagsFile(
    @SerialName("about") val about: String = ABOUT,
    val papers: List<PaperFlagEntry> = emptyList(),
)

private const val ABOUT = "Your paper picks from JoyBrush's Paper sheet. flag is keep, maybe pack or don't like. " +
    "You may edit this file by hand; delete a paper's lines to clear its flag."

/**
 * The paper picks: a flag per paper id, saved as `Supplies/Papers/Paper picks.json` in the Joy Creator folder (the
 * Android side reads and writes it). Immutable: [set] returns the new picks. Lines are kept grouped keep, maybe pack,
 * don't like (then any word the app doesn't know), and by name inside a group, so the file reads as a list of decisions.
 */
class PaperFlags private constructor(val entries: List<PaperFlagEntry>) {
    private val byId = entries.associateBy { it.id }

    fun flagOf(id: String): PaperFlag? = byId[id]?.let { PaperFlag.fromWord(it.flag) }

    /** Sets, replaces or (with null) clears [id]'s flag. [date] is today's ISO date, from the caller's clock. */
    fun set(id: String, name: String, flag: PaperFlag?, date: String): PaperFlags {
        val rest = entries.filter { it.id != id }
        return of(if (flag == null) rest else rest + PaperFlagEntry(id, name, flag.word, date))
    }

    fun toJson(): String = PRETTY.encodeToString(PaperFlagsFile.serializer(), PaperFlagsFile(papers = entries)) + "\n"

    /** What "Share my paper picks" sends: a short list per group, each paper as "Name (id)". */
    fun shareText(today: String): String {
        val out = StringBuilder("My paper picks (JoyBrush, $today)\n")
        if (entries.isEmpty()) return out.append("\nNo papers flagged yet.\n").toString()
        for (flag in PaperFlag.values()) {
            val group = entries.filter { PaperFlag.fromWord(it.flag) == flag }
            if (group.isEmpty()) continue
            out.append("\n${flag.plain} (${group.size}):\n")
            for (e in group) out.append("- ${label(e)}\n")
        }
        val other = entries.filter { PaperFlag.fromWord(it.flag) == null }
        if (other.isNotEmpty()) {
            out.append("\nOther (${other.size}):\n")
            for (e in other) out.append("- ${label(e)}: ${e.flag}\n")
        }
        return out.toString()
    }

    private fun label(e: PaperFlagEntry) = if (e.name.isBlank()) e.id else "${e.name} (${e.id})"

    companion object {
        val EMPTY = PaperFlags(emptyList())
        private val PRETTY = Json { prettyPrint = true; encodeDefaults = true }
        private val LENIENT = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

        private fun of(list: List<PaperFlagEntry>): PaperFlags {
            val rank = { e: PaperFlagEntry -> PaperFlag.fromWord(e.flag)?.ordinal ?: PaperFlag.values().size }
            return PaperFlags(list.distinctBy { it.id }.sortedWith(compareBy(rank, { it.name.lowercase() }, { it.id })))
        }

        /** Null when the text is not a picks file: the caller keeps the unreadable file aside, never overwrites it blind. */
        fun parseOrNull(text: String): PaperFlags? = try {
            if (LENIENT.parseToJsonElement(text) !is JsonObject) null
            else of(LENIENT.decodeFromString(PaperFlagsFile.serializer(), text).papers.filter { it.id.isNotBlank() })
        } catch (e: Exception) {
            null
        }
    }
}
