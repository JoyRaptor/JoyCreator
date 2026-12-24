package cc.joycreator.joybrush.android.library

import com.fadcam.joyfolder.FileKind
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.Placement
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * CLR-a: making and changing the person's own colour sets (`Supplies/Palettes/<name>.palette.json`, read by
 * [SuppliesPalettes]). Every change returns its own way back, one press one Undo. A pack's set is never written: it is
 * copied into the person's folder under a name that is free. Folder thread only (JoyFolderHome.io()).
 */
object PaletteEdits {

    /** What a change did: the file it left ([rel], null once the set is gone) and how to take it back. */
    class Done(val rel: String?, val undo: () -> Unit)

    const val NEW_NAME = "My colours"

    /** A new set of [colours] called [name], or "[name] (2)" and so on when that is taken. */
    fun create(jf: JoyFolder, name: String, colours: List<Int>): Done {
        val dir = Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.PALETTE, jf.roles).dir
        jf.fs.mkdirs(dir)
        val ending = FileKind.PALETTE.ending()
        val base = safe(name)
        var called = base
        var n = 2
        while (jf.fs.stat(Placement.join(dir, called + ending)) != null) called = "$base (${n++})"
        val rel = Placement.join(dir, called + ending)
        val o = JSONObject().put("format", "joy-palette").put("version", 1).put("name", called)
            .put("colours", JSONArray().also { a -> colours.take(SuppliesPalettes.MAX_COLOURS).forEach { a.put(hex(it)) } })
        jf.writeAtomic(rel, o.toString(2).toByteArray())
        return Done(rel) { jf.trash(rel, System.currentTimeMillis()) }
    }

    /** [colour] at the end of the set at [rel]; null when it is already there or the set is full. */
    fun add(jf: JoyFolder, rel: String, colour: Int): Done? {
        val before = jf.readAll(rel)
        val o = JSONObject(before.decodeToString())
        val list = list(o)
        val there = readable(list).map { it.second }
        if (colour or OPAQUE in there || there.size >= SuppliesPalettes.MAX_COLOURS) return null
        list.put(hex(colour))
        jf.writeAtomic(rel, o.toString(2).toByteArray())
        return Done(rel) { jf.writeAtomic(rel, before) }
    }

    /** Takes out the [index]th colour shown. The last one takes the set with it (to Trash): a set of nothing cannot be shown. */
    fun remove(jf: JoyFolder, rel: String, index: Int): Done? {
        val before = jf.readAll(rel)
        val o = JSONObject(before.decodeToString())
        val list = list(o)
        val shown = readable(list)
        if (index !in shown.indices) return null
        if (shown.size == 1) return delete(jf, rel)
        list.remove(shown[index].first)
        jf.writeAtomic(rel, o.toString(2).toByteArray())
        return Done(rel) { jf.writeAtomic(rel, before) }
    }

    /** The set to Trash (kept there as anything else is); Undo puts it back. */
    fun delete(jf: JoyFolder, rel: String): Done {
        val inTrash = jf.trash(rel, System.currentTimeMillis())
        return Done(null) { jf.restore(inTrash) }
    }

    /** A new name for the set and its file; null for a blank name or one already the set's. */
    fun rename(jf: JoyFolder, rel: String, newName: String): Done? {
        if (newName.isBlank()) return null
        val name = safe(newName)
        val before = jf.readAll(rel)
        val o = JSONObject(before.decodeToString())
        val oldBase = base(rel)
        if (name == oldBase && o.optString("name") == name) return null
        val to = jf.renameFile(rel, name) ?: throw IOException("Could not rename $rel")
        // The file may have got a " (2)": the name inside follows it, so two sets never read alike.
        jf.writeAtomic(to, o.put("name", base(to)).toString(2).toByteArray())
        return Done(to) {
            val back = jf.renameFile(to, oldBase) ?: throw IOException("Could not rename $to back")
            jf.writeAtomic(back, before)
        }
    }

    private const val OPAQUE = -0x1000000

    private fun base(rel: String) = Placement.nameOf(rel).dropLast(FileKind.PALETTE.ending().length)

    /** A name a file can carry. */
    private fun safe(name: String): String =
        name.replace(Regex("[/\\\\:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().trimStart('.').take(40).trim().ifEmpty { NEW_NAME }

    private fun hex(c: Int) = "#%06X".format(c and 0xFFFFFF)

    private fun list(o: JSONObject): JSONArray =
        o.optJSONArray("colours") ?: o.optJSONArray("colors") ?: JSONArray().also { o.put("colours", it) }

    /** The entries [SuppliesPalettes] shows, each with its place in the file (an entry it cannot read stays where it is). */
    private fun readable(list: JSONArray): List<Pair<Int, Int>> = (0 until list.length()).mapNotNull { i ->
        val v = list.opt(i)
        val text = when (v) { is String -> v; is JSONObject -> v.optString("hex", ""); else -> "" }
        SuppliesPalettes.colour(text)?.let { i to it }
    }
}
