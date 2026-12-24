package cc.joycreator.joybrush.android.library

import android.util.Log
import com.fadcam.joyfolder.FileKind
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.PackShelf
import com.fadcam.joyfolder.Placement
import org.json.JSONArray
import org.json.JSONObject

/**
 * W1-P036 (PACK-1's palette socket): colour sets for JoyBrush's colour wheel. A palette is a small hand-editable file,
 * `<name>.palette.json`:
 *
 * ```
 * { "name": "Autumn", "colours": ["#B5442A", "#E0A040", "#5A3A22"] }
 * ```
 *
 * (`colors` is read too; a colour may also be `{ "hex": "#B5442A" }`; `#RGB`, `#RRGGBB` and `#AARRGGBB`.) The person's own
 * come from `Supplies/Palettes/`, then installed packs' (socket "palette"), each under its pack's name. Nothing is copied.
 * A file that cannot be read is skipped and logged. Folder thread only (JoyFolderHome.io()).
 */
object SuppliesPalettes {
    private const val TAG = "JoyBrushSupplies"
    /** More would not fit a row worth scanning; the rest of a huge file is left out. */
    const val MAX_COLOURS = com.fadcam.joyfolder.PaletteFile.MAX_COLOURS

    /** One colour set: its [name], the [from] line (the pack's name, or null for the person's own), opaque ARGB colours. */
    class Palette(val name: String, val from: String?, val colours: List<Int>, val rel: String)

    /** The person's own palettes in name order, then every installed pack's, in pack order. Never creates a folder. */
    fun load(jf: JoyFolder): List<Palette> {
        val out = ArrayList<Palette>()
        val dir = Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.PALETTE, jf.roles).dir
        if (dir.isNotEmpty() && jf.fs.stat(dir)?.dir == true) {
            for (e in jf.fs.list(dir).sortedBy { it.name.lowercase() }) {
                if (e.dir || !e.name.lowercase().endsWith(FileKind.PALETTE.ending())) continue
                val rel = Placement.join(dir, e.name)
                read(jf, rel, null)?.let { out += it }
            }
        }
        val packs = try { PackShelf.installed(jf.fs, "palette") } catch (t: Throwable) { emptyList() }
        for (f in packs) read(jf, f.rel, f.pack.name)?.let { out += it }
        return out
    }

    private fun read(jf: JoyFolder, rel: String, from: String?): Palette? = try {
        parse(jf.readAll(rel).decodeToString(), Placement.nameOf(rel).let { it.substring(0, it.length - if (it.lowercase().endsWith(FileKind.PALETTE.ending())) FileKind.PALETTE.ending().length else 0) })
            ?.let { (name, colours) -> Palette(name, from, colours, rel) }
    } catch (t: Throwable) {
        Log.w(TAG, "palette skipped $rel", t); null
    }

    /** The file's name and colours, or null when it holds no colour at all. [fallbackName] when it names none. */
    internal fun parse(text: String, fallbackName: String): Pair<String, List<Int>>? {
        val o = JSONObject(text)
        val arr: JSONArray = o.optJSONArray("colours") ?: o.optJSONArray("colors") ?: return null
        val colours = ArrayList<Int>()
        for (i in 0 until arr.length()) {
            if (colours.size >= MAX_COLOURS) break
            val v = arr.opt(i)
            val hex = when (v) { is String -> v; is JSONObject -> v.optString("hex", ""); else -> "" }
            colour(hex)?.let { colours += it }
        }
        if (colours.isEmpty()) return null
        val name = o.optString("name", "").trim().take(40).ifEmpty { fallbackName.trim().ifEmpty { "Palette" } }
        return name to colours
    }

    /** "#RGB", "#RRGGBB" or "#AARRGGBB" (the # optional) to an opaque colour; null for anything else. */
    internal fun colour(hex: String): Int? {
        val h = hex.trim().removePrefix("#")
        if (!h.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
        val rgb = when (h.length) {
            3 -> h.map { "$it$it" }.joinToString("").toLong(16)
            6 -> h.toLong(16)
            8 -> h.toLong(16) and 0xFFFFFFL
            else -> return null
        }
        return (0xFF000000L or rgb).toInt()
    }
}
