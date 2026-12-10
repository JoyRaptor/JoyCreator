package cc.joycreator.joybrush.android.library

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.util.Log
import cc.joycreator.joybrush.androidkit.io.PaperExtras
import cc.joycreator.joybrush.androidkit.io.PaperResources
import cc.joycreator.joybrush.core.doc.Paper
import cc.joycreator.joybrush.core.paper.PAPER_FILE_ENDING
import cc.joycreator.joybrush.core.paper.PaperCatalogue
import cc.joycreator.joybrush.core.paper.PaperFiles
import com.fadcam.joyfolder.FileKind
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.PackShelf
import com.fadcam.joyfolder.Placement
import com.fadcam.joyfolder.android.JoyFolderHome

/**
 * P036 / PACK-b: papers from outside the app, in the Paper sheet after the shipped ones. The person's own
 * (`Supplies/Papers/<Name>.paper.json`, pictures beside it) come first, then those of installed Joy packs (socket
 * `paper`), each a [cc.joycreator.joybrush.core.paper.PaperFile]. Nothing is copied out of a pack, and no shipped
 * paper moves. A paper file that will not read, or breaks a rule the shipped catalogue keeps, is left out and logged.
 * Pictures are read through the folder ([JoyFolder.readAll], a SAF tree), never by a file path.
 */
object SuppliesPapers {
    private const val TAG = "JoyBrushSupplies"

    /** One paper file found: where it is, and the pack it came in (null for the person's own). */
    class Found(val rel: String, val pack: String?)

    /** Every paper file, own first in name order, then packs'. Reading never creates a folder. Folder thread only. */
    fun find(jf: JoyFolder): List<Found> {
        val out = ArrayList<Found>()
        val dir = Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.PAPER, jf.roles).dir
        if (dir.isNotEmpty() && jf.fs.stat(dir)?.dir == true) {
            for (e in jf.fs.list(dir).sortedBy { it.name.lowercase() }) {
                if (!e.dir && e.name.lowercase().endsWith(PAPER_FILE_ENDING)) out += Found(Placement.join(dir, e.name), null)
            }
        }
        val packs = try { PackShelf.installed(jf.fs, "paper") } catch (t: Throwable) { emptyList() }
        for (f in packs) if (f.rel.lowercase().endsWith(PAPER_FILE_ENDING)) out += Found(f.rel, f.pack.name)
        return out
    }

    /**
     * Reads every paper file into addable entries (checked against [shipped]) and the map from each picture's
     * catalogue name to its file in the folder. Folder thread only.
     */
    fun load(jf: JoyFolder, shipped: PaperCatalogue): Pair<List<PaperFiles.Added>, Map<String, String>> {
        val added = ArrayList<PaperFiles.Added>()
        val pictures = HashMap<String, String>()
        for (f in find(jf)) {
            try {
                val why = ArrayList<String>()
                val a = PaperFiles.adopt(PaperFiles.parse(jf.readAll(f.rel).decodeToString()), f.rel, shipped, why)
                if (a == null) { Log.w(TAG, "paper ${f.rel} left out: ${why.joinToString("; ")}"); continue }
                val dir = Placement.parentOf(f.rel)
                for ((name, beside) in a.pictures) pictures[name] = if (dir.isNullOrEmpty()) beside else Placement.join(dir, beside)
                added += a
            } catch (t: Throwable) {
                Log.w(TAG, "paper ${f.rel} skipped", t)
            }
        }
        return added to pictures
    }

    /**
     * Reads the folder's papers in the background and adds them to the paper list. [opened] is the drawing's paper
     * now: if it names an added paper (opened before the folder was read), it is applied again once that paper is in,
     * so the drawing shows it. UI thread in, UI thread out.
     */
    fun install(activity: Activity, opened: () -> Paper?, reapply: (Paper) -> Unit) {
        val app = activity.applicationContext
        JoyFolderHome.io().execute {
            val jf = JoyFolderHome.open(app) ?: return@execute
            val (added, pictures) = try { load(jf, PaperResources.shipped) } catch (t: Throwable) {
                Log.w(TAG, "papers not read", t); return@execute
            }
            // One line a device check can read: how many papers came in, and their names.
            Log.i(TAG, "papers: ${added.size} added: " + added.joinToString { (it.look?.name ?: it.surface?.name).orEmpty() })
            if (added.isEmpty()) return@execute
            PaperExtras.set(added) { name -> pictures[name]?.let { rel -> JoyFolderHome.open(app)?.readAll(rel) } }
            Handler(Looper.getMainLooper()).post {
                if (activity.isDestroyed) return@post
                val p = opened() ?: return@post
                if (listOfNotNull(p.lookId, p.textureId).any { PaperFiles.isAdded(it) }) reapply(p)
            }
        }
    }
}
