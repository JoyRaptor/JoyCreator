package cc.joycreator.joybrush.android.library

import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushFileImport
import cc.joycreator.joybrush.androidkit.brush.BrushFile
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import com.fadcam.joyfolder.FileKind
import com.fadcam.joyfolder.Fingerprint
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.PackShelf
import com.fadcam.joyfolder.Placement
import com.fadcam.joyfolder.ReadableNames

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

    /**
     * What the drawer's Imported shelf lists: the installed packs' brushes first (PACK-1, JBX-48), then the person's own.
     * Pack brushes are only read, never copied out; a pack that is removed takes its brushes off the shelf.
     */
    fun load(jf: JoyFolder): List<Brush> = loadPacks(jf) + loadOwn(jf)

    /**
     * Every readable `brush` entry of the installed Joy packs, in pack-folder then manifest order. The name reads
     * "Soft pencil · Film pack" (as Studio's pack fonts do); the id carries the pack's id so two packs, or a pack and the
     * person's own file, with the same brush name never share one. Reading never writes; one that cannot be read is
     * skipped and logged.
     */
    fun loadPacks(jf: JoyFolder): List<Brush> {
        val out = ArrayList<Brush>()
        for (f in PackShelf.installed(jf.fs, "brush")) {
            if (!f.rel.lowercase().endsWith(BrushFile.ENDING)) continue
            try {
                val read = BrushFile.read(PackShelf.readAll(jf.fs, f.rel).decodeToString())
                out += Brush(packNamed(read.preset, f.label(), f.pack.id, f.pack.name), read.images, f.rel)
            } catch (t: Throwable) {
                Log.w(TAG, "skipped pack brush ${f.rel}", t)
            }
        }
        return out
    }

    /** Every readable brush in `Supplies/Brushes/`, in name order. Reading never creates a folder. */
    fun loadOwn(jf: JoyFolder): List<Brush> {
        val dir = Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.BRUSH, jf.roles).dir
        if (dir.isEmpty() || jf.fs.stat(dir)?.dir != true) return emptyList()
        val out = ArrayList<Brush>()
        for (e in jf.fs.list(dir).sortedBy { it.name.lowercase() }) {
            if (e.dir || !e.name.lowercase().endsWith(BrushFile.ENDING)) continue
            val rel = Placement.join(dir, e.name)
            try {
                val read = BrushFile.read(jf.readAll(rel).decodeToString())
                out += Brush(named(read.preset, e.name), read.images, rel)
            } catch (t: Throwable) {
                Log.w(TAG, "skipped $rel", t)
            }
        }
        return out
    }

    /** Writes each imported brush as its own file; returns the files written. A brush that will not write is logged. */
    fun add(jf: JoyFolder, brushes: List<BrushFileImport.Brush>): List<String> {
        val dir = dir(jf)
        val written = ArrayList<String>()
        for (b in brushes) {
            try {
                val name = jf.freeName(dir, ReadableNames.sanitize(b.preset.name).trim().ifEmpty { "Brush" } + BrushFile.ENDING)
                val rel = Placement.join(dir, name)
                jf.writeAtomic(rel, BrushFile.write(named(b.preset, name), b.images).encodeToByteArray())
                jf.fs.stat(rel)?.let { st -> jf.index.put(rel, st.size, st.modified, Fingerprint.of(jf.fs, rel), null) }
                written += rel
            } catch (t: Throwable) {
                Log.w(TAG, "brush ${b.preset.name} not written", t)
            }
        }
        if (written.isNotEmpty()) jf.saveIndex()
        return written
    }

    /** The brush as its file names it: "Kyle Ink 2.brush.json" is "Kyle Ink 2", id "supplies.kyle-ink-2". */
    internal fun named(p: BrushPreset, fileName: String): BrushPreset {
        val name = fileName.removeSuffix(BrushFile.ENDING).removeSuffix(BrushFile.ENDING.uppercase()).trim()
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "brush" }
        return p.copy(id = ID_PREFIX + slug + "-" + Integer.toHexString(name.hashCode()), name = name)
    }

    /** A pack's brush: id "supplies.pack.<pack id>.<name>-hash" (still under [ID_PREFIX], so a tool holding it is restored). */
    internal fun packNamed(p: BrushPreset, label: String, packId: String, packName: String): BrushPreset {
        fun slug(s: String) = s.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "x" }
        val key = "$packId/$label"
        return p.copy(id = ID_PREFIX + "pack." + slug(packId) + "." + slug(label) + "-" + Integer.toHexString(key.hashCode()),
            name = "$label · $packName")
    }
}
