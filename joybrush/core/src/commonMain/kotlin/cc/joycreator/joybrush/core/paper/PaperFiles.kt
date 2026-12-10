package cc.joycreator.joybrush.core.paper

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The format tag of a `.paper.json` (one paper in the person's folder or in a Joy pack). */
const val PAPER_FILE_FORMAT = "joy-paper"

/** A paper file's ending: `Supplies/Papers/Kraft.paper.json`, FileKind.PAPER. */
const val PAPER_FILE_ENDING = ".paper.json"

/**
 * P036 / PACK-b: one paper outside the app: in the person's `Supplies/Papers/` or in an installed Joy pack. It is the
 * same two halves a shipped paper has in `catalogue.json` (a [LookEntry] you see, a [SurfaceEntry] the brushes feel),
 * either or both, and its pictures sit beside it as plain files named by `file` / `fluid`:
 * ```
 * {"format": "joy-paper", "version": 1,
 *  "look": {"id": "kraft", "name": "Kraft", "base": "#B08A5E", "file": "kraft.jpg", "mean": "#A9845A"},
 *  "surface": {"id": "kraft", "name": "Kraft", "file": "kraft_height.png", "size": 512, "texelPx": 2,
 *              "slopeRange": 1, "hexTexels": 180, "rotatable": true, "packed": false}}
 * ```
 * Reading is lenient (a key a later Joy Brush adds is ignored), unlike the shipped catalogue, because a pack made for a
 * newer app must still install. Every number is then held to the shipped catalogue's own rules ([PaperCatalogues.problems]).
 */
@Serializable data class PaperFile(
    val format: String = PAPER_FILE_FORMAT,
    val version: Int = 1,
    val look: LookEntry? = null,
    val surface: SurfaceEntry? = null,
)

/**
 * Turns paper files into catalogue entries this build can add beside the shipped ones. Pure: the Android side reads the
 * files and the pictures; this decides ids, picture names and whether a paper is usable.
 */
object PaperFiles {
    private val JSON = Json { ignoreUnknownKeys = true }

    /** Throws on text that is not a paper file. */
    fun parse(text: String): PaperFile = JSON.decodeFromString(PaperFile.serializer(), text)

    /**
     * One paper made addable. Its ids and picture names are prefixed with a short stamp of [key] (the file's place in
     * the folder), so two packs' "kraft" never meet each other or a shipped id, and a drawing that used it finds it
     * again next time. [pictures] maps the catalogue picture name to the picture's name beside the paper file.
     */
    class Added(val look: LookEntry?, val surface: SurfaceEntry?, val pictures: Map<String, String>)

    /** The usable form of [file], or null with the reasons in [why] (a paper that would break the sheet is left out). */
    fun adopt(file: PaperFile, key: String, base: PaperCatalogue, why: MutableList<String> = ArrayList()): Added? {
        if (file.version > 1 || file.format != PAPER_FILE_FORMAT) { why += "not a paper this Joy Brush reads"; return null }
        if (file.look == null && file.surface == null) { why += "holds neither a look nor a surface"; return null }
        val stamp = stamp(key)
        val pictures = LinkedHashMap<String, String>()
        fun picture(name: String?): String? {
            if (name == null) return null
            if (name.isBlank() || '/' in name || '\\' in name || name.startsWith(".")) { why += "picture \"$name\" must sit beside the paper file"; return "" }
            val mapped = "x${stamp}_" + name.lowercase().replace(Regex("[^a-z0-9._-]"), "_")
            pictures[mapped] = name
            return mapped
        }
        val surface = file.surface?.let { s ->
            s.copy(id = id(stamp, s.id), file = picture(s.file) ?: "", fluid = picture(s.fluid))
        }
        val look = file.look?.let { l ->
            val d = l.defaultSurface
            l.copy(id = id(stamp, l.id), file = picture(l.file),
                defaultSurface = if (d != null && file.surface != null && d == file.surface.id) surface!!.id else d)
        }
        if (why.isNotEmpty()) return null
        // Held to the shipped catalogue's rules, against the shipped surfaces (a look may come with a shipped surface).
        val already = PaperCatalogues.problems(base).toSet()
        val fresh = PaperCatalogues.problems(PaperCatalogue(surfaces = base.surfaces + listOfNotNull(surface),
            looks = base.looks + listOfNotNull(look))).filter { it !in already }
        if (fresh.isNotEmpty()) { why += fresh; return null }
        return Added(look, surface, pictures)
    }

    /** The shipped catalogue with these added after it: a shipped paper always comes first in the sheet. */
    fun merged(base: PaperCatalogue, added: List<Added>): PaperCatalogue =
        if (added.isEmpty()) base
        else base.copy(surfaces = base.surfaces + added.mapNotNull { it.surface }, looks = base.looks + added.mapNotNull { it.look })

    /** True for an id or picture name that came from a paper file, never a shipped one. */
    fun isAdded(idOrFile: String): Boolean = ADDED.matches(idOrFile)

    private val ADDED = Regex("x[0-9a-f]{8}_.*")

    private fun id(stamp: String, own: String): String {
        val tail = own.lowercase().replace(Regex("[^a-z0-9_]"), "_").ifEmpty { "paper" }
        return ("x${stamp}_" + tail).take(40)
    }

    /** Eight hex digits from the key, the same on every run and every phone (FNV-1a, not String.hashCode's platform). */
    internal fun stamp(key: String): String {
        var h = 0x811c9dc5.toInt()
        for (ch in key) { h = h xor ch.code; h *= 0x01000193 }
        return (h.toLong() and 0xffffffffL).toString(16).padStart(8, '0')
    }
}
