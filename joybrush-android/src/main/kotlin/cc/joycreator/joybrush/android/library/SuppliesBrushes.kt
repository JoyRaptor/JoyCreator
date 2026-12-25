package cc.joycreator.joybrush.android.library

import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushFileImport
import cc.joycreator.joybrush.androidkit.brush.BrushFile
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.brush.imports.ImportNotes
import com.fadcam.joyfolder.FileKind
import com.fadcam.joyfolder.Fingerprint
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.JoyFs
import com.fadcam.joyfolder.PackShelf
import com.fadcam.joyfolder.Placement
import com.fadcam.joyfolder.ReadableNames
import com.fadcam.joyfolder.SpaceErrors
import java.util.Locale

/**
 * BRUSH-IMPORT step 2: the person's own brushes, one [BrushFile] each in `Supplies/Brushes/` of their Joy Creator folder
 * (FileKind.BRUSH). Imported brushes are written here; the drawer reads them back on its Imported shelf. A brush's name
 * and id come from its FILE name, so renaming or copying a file in the folder is all it takes to rename or duplicate a
 * brush, and two files can never fight over one id. A file that cannot be read is skipped and logged, never fatal.
 * Folder thread only (JoyFolderHome.io()): SAF calls block.
 */
object SuppliesBrushes {
    private const val TAG = "JoyBrushSupplies"
    /** Ids of brushes from the folder: never the same as a built-in's. */
    const val ID_PREFIX = "supplies."

    class Brush(val preset: BrushPreset, val images: FrozenBrushPngs, val rel: String)

    private fun dir(jf: JoyFolder): String = jf.prepareDir(Placement.What.SUPPLY, null, null, FileKind.BRUSH)

    /** Every readable brush in `Supplies/Brushes/`, in name order. Reading never creates a folder. */
    fun load(jf: JoyFolder): List<Brush> = loadReport(jf).brushes

    /** The brushes that read, and how many brush files did not (damaged, or not a brush at all). */
    class Loaded(val brushes: List<Brush>, val skipped: Int)

    /** BIM-f: the one sentence for [Loaded.skipped] brushes the shelf lost, or null when none were. */
    fun skippedSentence(skipped: Int): String? = when {
        skipped <= 0 -> null
        skipped == 1 -> "1 brush in your folder could not be read, so it is not on the shelf."
        else -> "$skipped brushes in your folder could not be read, so they are not on the shelf."
    }

    fun loadReport(jf: JoyFolder): Loaded {
        var skipped = 0
        val out = ArrayList<Brush>()
        val dir = Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.BRUSH, jf.roles).dir
        if (dir.isNotEmpty() && jf.fs.stat(dir)?.dir == true) {
            for (e in jf.fs.list(dir).sortedBy { it.name.lowercase() }) {
                if (e.dir || !e.name.lowercase().endsWith(BrushFile.ENDING)) continue
                val rel = Placement.join(dir, e.name)
                try {
                    val read = BrushFile.read(jf.readAll(rel).decodeToString())
                    out += Brush(named(read.preset, e.name), read.images, rel)
                } catch (t: Throwable) {
                    skipped++
                    Log.w(TAG, "skipped $rel", t)
                }
            }
        }
        val packs = fromPacks(jf)
        out += packs.brushes
        return Loaded(out, skipped + packs.skipped)
    }

    /**
     * PACK-1: the brushes of installed Joy packs (`Supplies/Packs/<pack>/`, socket "brush"), in pack order. They join the
     * same Imported shelf; the id carries the pack's folder so two packs can hold a brush of the same name. Nothing is
     * copied into the person's own brushes. An unreadable one is skipped and logged.
     */
    private fun fromPacks(jf: JoyFolder): Loaded {
        val out = ArrayList<Brush>()
        var skipped = 0
        val found = try { PackShelf.installed(jf.fs, "brush") } catch (t: Throwable) { return Loaded(out, 0) }
        for (f in found) {
            if (!f.rel.lowercase().endsWith(BrushFile.ENDING)) continue
            try {
                val read = BrushFile.read(jf.readAll(f.rel).decodeToString())
                val name = Placement.nameOf(f.rel)
                val p = named(read.preset, name)
                val slug = f.packDir.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
                out += Brush(p.copy(id = p.id + "-pack-" + slug + "-" + Integer.toHexString(f.packDir.hashCode())), read.images, f.rel)
            } catch (t: Throwable) {
                skipped++
                Log.w(TAG, "pack brush skipped ${f.rel}", t)
            }
        }
        return Loaded(out, skipped)
    }

    /**
     * What [addCounted] did: the files written, and how many brushes were already in the folder exactly as they are.
     * [stamps]: each written file's size and time as written, so [takeBack] can tell a file changed since.
     */
    class Added(val written: List<String>, val alreadyHad: Int, val stamps: Map<String, Pair<Long, Long>> = emptyMap(), val stopped: Boolean = false,
                /** BIM-h: which of the brushes asked for were written (their places), how many were not, and whether the phone is full. */
                val came: List<Int> = emptyList(), val missed: Int = 0, val full: Boolean = false)

    /** BIM-h: what the person reads for the [Added.missed] brushes that could not be written, or "". */
    fun missedSentence(a: Added): String {
        if (a.missed <= 0) return ""
        // Short: the banner cuts a sentence of more than four lines, and this one ends in what to do.
        return if (a.full) " Your phone is full: ${a.missed} did not fit. Free some space, then import it again."
            else " ${a.missed} could not be saved in your folder."
    }

    // ---- BIM-h: a whole set out of the brushes, and back ------------------------------------------------------------

    /** What [removeSet] did: the names in Trash, to put back, and how many stayed. */
    class SetRemoved(val inTrash: List<String>, val stayed: Int)

    /**
     * Moves the brush files [rels] to the folder's Trash, from where they can be put back for as long as Trash keeps them.
     * [left] is told how many are still to go, about every hundred.
     */
    fun removeSet(jf: JoyFolder, rels: List<String>, now: Long, left: (Int) -> Unit = {}): SetRemoved {
        val done = ArrayList<String>()
        var gone = 0
        try {
            for (part in rels.chunked(TRASH_AT_ONCE)) {
                left(rels.size - done.size - gone)
                val m = jf.trashMany(part, now)
                done += m.done.values
                gone += m.gone.size
                m.failed.forEach { (rel, why) -> Log.w(TAG, "brush $rel not moved to Trash", why) }
            }
        } catch (t: Exception) {
            Log.w(TAG, "a set stopped on its way to Trash", t)
        }
        if (done.isNotEmpty()) keepList(jf)
        return SetRemoved(done, rels.size - done.size - gone)
    }

    /** The set back from Trash where it was; how many came. */
    fun putBack(jf: JoyFolder, removed: SetRemoved): Int {
        val n = jf.restoreMany(removed.inTrash).also { m ->
            m.failed.forEach { (name, why) -> Log.w(TAG, "brush $name not put back", why) }
        }.done.size
        if (n > 0) keepList(jf)
        return n
    }

    fun removedSentence(set: String, r: SetRemoved): String {
        val n = r.inTrash.size
        val head = when (n) {
            0 -> return "\"$set\" could not be moved to Trash. Its brushes are still here."
            1 -> "\"$set\" is out of your brushes. Its brush is in Trash."
            else -> "\"$set\" is out of your brushes. Its $n brushes are in Trash."
        }
        return head + when (r.stayed) { 0 -> ""; 1 -> " 1 could not be moved."; else -> " ${r.stayed} could not be moved." }
    }

    fun putBackSentence(set: String, wanted: Int, back: Int): String = when {
        back <= 0 -> "\"$set\" could not be put back. Look for it in Trash."
        back < wanted -> "$back of the $wanted brushes of \"$set\" are back. The rest are in Trash."
        else -> "\"$set\" is back in your brushes."
    }

    private const val TRASH_AT_ONCE = 100

    /** The folder's own list of files: read again from the folder when it could not be saved (a full phone). */
    private fun keepList(jf: JoyFolder) {
        try { jf.saveIndex() } catch (t: Exception) { Log.w(TAG, "the folder's list was not saved", t) }
    }

    /** What [takeBack] did: files removed, and files left because they changed after the import. */
    class TakenBack(val removed: Int, val keptChanged: Int)

    /**
     * BIM-e (one press, one step): takes back exactly the files an import wrote ([added]), e.g. the up to 2048 brushes of
     * one .abr. A file changed since (another size or time) stays; one already gone is nothing to do. These are fresh copies
     * of the file just imported, so they are deleted, not sent to Trash (2048 Trash moves would each rewrite its log).
     */
    fun takeBack(jf: JoyFolder, added: Added, left: (Int) -> Unit = {}): TakenBack {
        var removed = 0
        var kept = 0
        // BR-slow: each folder listed once, not once a file (a picked folder answers a look-up by listing all of it).
        val listed = HashMap<String, Map<String, JoyFs.Entry>>()
        for ((i, rel) in added.written.withIndex()) {
            left(added.written.size - i) // BR-slow: each file takes about a tenth of a second on a phone
            try {
                val st = listed.getOrPut(Placement.parentOf(rel)) { jf.fs.list(Placement.parentOf(rel)).associateBy { it.name } }[Placement.nameOf(rel)] ?: continue
                val was = added.stamps[rel]
                if (was == null || st.size != was.first || st.modified != was.second) { kept++; continue }
                if (jf.fs.delete(rel)) { jf.index.remove(rel); removed++ }
            } catch (t: Throwable) {
                Log.w(TAG, "brush $rel not taken back", t)
            }
        }
        if (removed > 0) keepList(jf)
        return TakenBack(removed, kept)
    }

    /** The button on the import's sentence. */
    fun takeBackLabel(written: Int): String = if (written == 1) "Remove it" else "Remove these $written"

    /** What the person reads after [takeBack]. */
    fun takenBackSentence(t: TakenBack): String {
        val head = when (t.removed) {
            0 -> "Nothing was taken back."
            1 -> "Took back the brush that just came in."
            else -> "Took back the ${t.removed} brushes that just came in."
        }
        val tail = when (t.keptChanged) {
            0 -> ""
            1 -> " 1 you changed since is still there."
            else -> " ${t.keptChanged} you changed since are still there."
        }
        return head + tail
    }

    /** BIM-d: the sentence to add when [alreadyHad] of an import's brushes were already in the folder, or "". */
    fun alreadySentence(alreadyHad: Int): String = when {
        alreadyHad <= 0 -> ""
        alreadyHad == 1 -> " 1 was already in your brushes."
        else -> " $alreadyHad were already in your brushes."
    }

    /** Writes each imported brush as its own file; returns the files written. A brush that will not write is logged. */
    fun add(jf: JoyFolder, brushes: List<BrushFileImport.Brush>): List<String> = addCounted(jf, brushes).written

    /**
     * Like [add], but a brush that is already in the folder just as it is (the same set imported twice) is not written
     * again. Only files that were there BEFORE this call count, so two like-named brushes in one file still both come.
     *
     * <p>BR-slow (12-22): the folder is listed once and names are kept in memory. Asking the folder about each name cost
     * Android a listing of the whole folder every time (363 look-ups for 60 brushes; minutes for 500).</p>
     *
     * BIM-h: a full phone ends it at once with what came ([Added.full]); [noRoom] is asked when a refusal does not say why.
     *
     * [progress] is told how many brushes are dealt with, before each one; answering false stops there ([Added.stopped]).
     */
    fun addCounted(jf: JoyFolder, brushes: List<BrushFileImport.Brush>, noRoom: () -> Boolean = { false },
                   progress: (done: Int, total: Int) -> Boolean = { _, _ -> true }): Added {
        val dir = dir(jf)
        val taken = HashSet<String>()
        val there = ArrayList<String>()
        for (e in jf.fs.list(dir)) {
            if (e.name.lowercase(Locale.ROOT).endsWith(BrushFile.ENDING + UNFINISHED)) {
                // The app was stopped in the middle of writing it: it never became a brush.
                try { jf.fs.delete(Placement.join(dir, e.name)) } catch (t: Exception) { Log.w(TAG, "unfinished ${e.name} stays", t) }
                continue
            }
            taken += e.name.lowercase(Locale.ROOT)
            if (!e.dir) there += e.name
        }
        val had = Had(jf, dir, there)
        val written = ArrayList<String>()
        val came = ArrayList<Int>()
        val stamps = HashMap<String, Pair<Long, Long>>()
        var already = 0
        var missed = 0
        var full = false
        var stopped = false
        for ((i, b) in brushes.withIndex()) {
            if (!progress(i, brushes.size)) { stopped = true; break }
            try {
                val wanted = ReadableNames.unique(emptySet(), (b.preset.name.trim().ifEmpty { "Brush" }) + BrushFile.ENDING)
                if (had.holds(wanted, b)) { already++; continue }
                val name = ReadableNames.unique(taken, wanted)
                val rel = Placement.join(dir, name)
                val data = BrushFile.write(named(b.preset, name), b.images).encodeToByteArray()
                val st = jf.writeNew(rel, data)
                taken += name.lowercase(Locale.ROOT)
                stamps[rel] = st.size to st.modified
                written += rel
                came += i
                jf.index.put(rel, st.size, st.modified, Fingerprint.of(data.inputStream(), data.size.toLong()), null)
            } catch (t: Throwable) {
                Log.w(TAG, "brush ${b.preset.name} not written", t)
                missed++
                // A full phone, or a folder out of reach, refuses the next hundreds as well: no use asking for each.
                full = SpaceErrors.isOutOfSpace(t) || noRoom()
                if (full || SpaceErrors.isRefusedRead(t)) { missed += brushes.size - i - 1; break }
            }
        }
        if (written.isNotEmpty()) keepList(jf)
        return Added(written, already, stamps, stopped, came, missed, full)
    }

    private const val UNFINISHED = ".joytmp"

    /**
     * The brushes that were in the folder before an import, asked "do you hold exactly this one already?". Only files of the
     * same name, or that name with a number, are read, and each once: free sets are full of brushes all called the same.
     */
    private class Had(private val jf: JoyFolder, private val dir: String, names: List<String>) {
        private val brushes = names.filter { it.lowercase(Locale.ROOT).endsWith(BrushFile.ENDING) }
        private val exact = brushes.groupBy { base(it) }
        private val numbered = brushes.groupBy { base(it).replace(NUMBER, "") }
        private val read = HashMap<String, String>()
        private val held = HashMap<String, Set<String>>()

        fun holds(wanted: String, b: BrushFileImport.Brush): Boolean {
            val key = base(wanted)
            val files = exact[key].orEmpty() + numbered[key].orEmpty()
            if (files.isEmpty()) return false
            val likes = held.getOrPut(key) {
                files.mapTo(HashSet()) { name ->
                    read.getOrPut(name) {
                        try { BrushFile.read(jf.readAll(Placement.join(dir, name)).decodeToString()).let { likeness(it.preset, it.images) } }
                        catch (t: Exception) { "" }
                    }
                }
            }
            return likeness(b.preset, b.images) in likes
        }

        private fun base(name: String) = name.dropLast(BrushFile.ENDING.length).lowercase(Locale.ROOT)

        /** BRA-1: its number, when it came in and under which set's name do not make it another brush ("Inks.abr", "Inks (1).abr"). */
        private fun likeness(p: BrushPreset, images: FrozenBrushPngs): String {
            val text = BrushFile.write(ImportNotes.bare(p.copy(id = "x", name = "x")), images).encodeToByteArray()
            return java.security.MessageDigest.getInstance("SHA-256").digest(text).joinToString("") { "%02x".format(it) }
        }

        private companion object { val NUMBER = Regex(" \\d+$") }
    }

    /** The brush as its file names it: "Kyle Ink 2.brush.json" is "Kyle Ink 2", id "supplies.kyle-ink-2". */
    internal fun named(p: BrushPreset, fileName: String): BrushPreset {
        val name = fileName.removeSuffix(BrushFile.ENDING).removeSuffix(BrushFile.ENDING.uppercase()).trim()
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "brush" }
        return p.copy(id = ID_PREFIX + slug + "-" + Integer.toHexString(name.hashCode()), name = name)
    }
}
