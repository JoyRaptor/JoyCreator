package cc.joycreator.joybrush.android.library

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import cc.joycreator.joybrush.androidkit.BrushFileImport
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.FrozenBrushPngs
import cc.joycreator.joybrush.core.brush.imports.ImportNotes
import com.fadcam.joyfolder.android.JoyFolderHome

/**
 * BRUSH-IMPORT step 3: the JoyBrush screen's side of bringing brushes in. It asks for a file, converts it off the
 * screen thread ([BrushFileImport]), keeps the brushes in the person's folder ([SuppliesBrushes]) and hands the screen
 * the brushes to list ([brushes]) and the tip pictures to paint with ([pngs]). Everything the artist sees is one
 * plain sentence through [say]; the converters' own reasons only go to the log.
 */
class BrushImportFlow(
    private val activity: Activity,
    /** The folder's brushes changed (loaded, or a file was imported): the screen rebuilds its brush list. */
    private val changed: () -> Unit,
    private val say: (String) -> Unit,
    /** BIM-e: a sentence with one button (text, button, what it does). */
    private val offer: (String, String, () -> Unit) -> Unit = { text, _, _ -> say(text) },
    /** BRA-1: brushes from a file are in the list now; the screen shows them. */
    private val arrived: () -> Unit = {},
    /** BIM-h: brushes left the list; a drawer standing open shows it as it is now. */
    private val takenBack: () -> Unit = {},
) {
    /** The person's brushes from `Supplies/Brushes/`, empty until [load] finishes. UI thread. */
    var brushes: List<BrushPreset> = emptyList()
        private set
    private var images: Map<String, FrozenBrushPngs> = emptyMap()
    /** True once the first [load] has answered, with brushes or without (no folder, or it could not be read). */
    var loaded = false
        private set
    @Volatile private var destroyed = false
    /** BR-slow: one import and its Stop button. Each has its own, so asking for another file does not start a stopped one again. */
    private class Job { @Volatile var stopAsked = false }
    /** BIM-h: the file each of the person's own brushes stands in (by id), for taking a set out. */
    private var files: Map<String, String> = emptyMap()

    /** The tip pictures of a brush from the person's folder, or null (not one of ours, or it has none). */
    fun imagesFor(p: BrushPreset): FrozenBrushPngs? = images[p.id]?.takeIf { it.paths.isNotEmpty() }

    /** True for a brush that came from the person's folder. */
    fun owns(p: BrushPreset?): Boolean = p != null && p.id in images

    /** Reads the folder's brushes in the background; [changed] when they are in. */
    fun load() {
        JoyFolderHome.io().execute {
            val jf = JoyFolderHome.open(activity)
            val got = if (jf == null) SuppliesBrushes.Loaded(emptyList(), 0) else try { SuppliesBrushes.loadReport(jf) } catch (t: Throwable) {
                Log.w(TAG, "brushes not read", t); SuppliesBrushes.Loaded(emptyList(), 0)
            }
            ui {
                publish(got.brushes)
                SuppliesBrushes.skippedSentence(got.skipped)?.let(say)
            }
        }
    }

    fun ask() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { activity.startActivityForResult(intent, REQUEST) }
        catch (e: android.content.ActivityNotFoundException) { say("This device has nowhere to open files from") }
    }

    /** The picker's answer; true when it was ours. */
    fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?): Boolean {
        if (requestCode != REQUEST) return false
        val uri = data?.data
        if (resultCode == Activity.RESULT_OK && uri != null) bringIn(uri)
        return true
    }

    /** The picker's file brought in (also the debug door `jb_test_brush_import`, so a phone check needs no system picker). */
    fun bringIn(uri: Uri) {
        val job = Job()
        offer("Bringing the brushes in…", "Stop") { job.stopAsked = true }
        JoyFolderHome.io().execute {
            val (sentence, added) = try { importNow(uri, job) } catch (t: Throwable) {
                Log.w(TAG, "import failed", t); "Those brushes could not come in. Nothing was added." to null
            }
            ui {
                // One line per import, for phone checks: the sentence and the take-back button it offered.
                if (added != null) arrived()
                Log.i(TAG, "import said: $sentence" + if (added != null && added.written.isNotEmpty()) " [${SuppliesBrushes.takeBackLabel(added.written.size)}]" else "")
                if (added != null && added.written.isNotEmpty()) offer(sentence, SuppliesBrushes.takeBackLabel(added.written.size)) { takeBack(added) }
                else say(sentence)
            }
        }
    }

    /** BR-slow: hundreds of files take most of a minute to remove, so the wait says what it is doing. */
    private fun sayTakingBack(left: Int) {
        if (left % PROGRESS_EVERY == 0) ui { say("Taking the brushes back: $left to go") }
    }

    /** BIM-e: the import's button: its files leave the folder, the list is read again. */
    private fun takeBack(added: SuppliesBrushes.Added) {
        JoyFolderHome.io().execute {
            val sentence = try {
                val jf = JoyFolderHome.open(activity)
                if (jf == null) {
                    ui { say("Your Joy Creator folder can't be reached right now. Nothing was taken back.") }
                    return@execute
                }
                val back = SuppliesBrushes.takeBack(jf, added, ::sayTakingBack)
                val list = SuppliesBrushes.load(jf)
                ui { publish(list); takenBack() }
                SuppliesBrushes.takenBackSentence(back).also { Log.i(TAG, "take back said: $it") }
            } catch (t: Throwable) {
                Log.w(TAG, "take back failed", t); "Those brushes could not be taken back."
            }
            ui { say(sentence) }
        }
    }

    private fun importNow(uri: Uri, job: Job): Pair<String, SuppliesBrushes.Added?> {
        val r = activity.contentResolver
        var name: String? = null
        var size = -1L
        r.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                name = c.getString(0)
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        // The cap, the lying size and the missing stream are BrushFileImport.readCapped's, tested without a phone.
        val read = r.openInputStream(uri).use { BrushFileImport.readCapped(it, size) }
        val bytes = read.bytes ?: return (read.sentence ?: "That file could not be opened.") to null
        val outcome = BrushFileImport.run(name, bytes)
        outcome.reasons.forEach { Log.i(TAG, "left out: $it") }
        outcome.brushes.forEach { b -> b.warnings.forEach { Log.i(TAG, "${b.preset.name}: $it") } }
        if (outcome.brushes.isEmpty()) return outcome.sentence to null
        val jf = JoyFolderHome.open(activity)
            ?: return "JoyBrush keeps brushes in your Joy Creator folder. Choose the folder in Setup, then try again." to null
        if (job.stopAsked) return STOPPED to null
        // BR-slow: about a line a second or two, and Stop takes back what this import wrote.
        val now = System.currentTimeMillis()
        val brushes = outcome.brushes.mapIndexed { i, b ->
            BrushFileImport.Brush(ImportNotes.tagged(b.preset, outcome.set, i, now), b.images, b.warnings)
        }
        val added = SuppliesBrushes.addCounted(jf, brushes, ::noRoom) { done, total ->
            if (done > 0 && done % PROGRESS_EVERY == 0) ui { offer("Bringing in brushes: $done of $total", "Stop") { job.stopAsked = true } }
            !job.stopAsked
        }
        if (added.stopped) {
            val back = SuppliesBrushes.takeBack(jf, added, ::sayTakingBack)
            Log.i(TAG, "import stopped: ${added.written.size} written, ${back.removed} taken back")
            return (if (back.removed == added.written.size) STOPPED else "Stopped. " + SuppliesBrushes.takenBackSentence(back)) to null
        }
        val missed = SuppliesBrushes.missedSentence(added)
        if (added.written.isEmpty()) return when {
            added.missed == 0 -> ALL_THERE to added // Shown where they are; nothing to take back.
            added.full -> "Your phone is full, so nothing was added. Free some space, then import the file again." to null
            else -> "Those brushes could not be saved in your folder. Nothing was added." to null
        }
        val list = SuppliesBrushes.load(jf)
        ui { publish(list) }
        val came = added.came.map { outcome.brushes[it] }
        return (outcome.sentenceFor(came) + SuppliesBrushes.alreadySentence(added.alreadyHad) + missed) to added
    }

    /** Next to nothing left on the phone: some folders refuse a file without saying why. */
    private fun noRoom(): Boolean = try {
        android.os.StatFs(activity.filesDir.path).availableBytes < 2L * 1024 * 1024
    } catch (e: RuntimeException) { false }

    // ---- BIM-h: a whole set out of the brushes ----------------------------------------------------------------------

    /** The files of [set]'s brushes that stand in the person's own folder (an installed pack's are the pack's). */
    private fun ownFiles(set: List<BrushPreset>): List<String> = set.mapNotNull { files[it.id] }

    fun canRemove(set: List<BrushPreset>): Boolean = set.any { it.id in files }

    /** The set [name] to Trash, with an Undo; [shown] once the list is without it (or has it back). */
    fun removeSet(name: String, set: List<BrushPreset>, shown: () -> Unit) {
        val rels = ownFiles(set)
        if (rels.isEmpty()) return
        JoyFolderHome.io().execute {
            try {
                val jf = JoyFolderHome.open(activity)
                if (jf == null) { ui { say(OUT_OF_REACH) }; return@execute }
                val removed = SuppliesBrushes.removeSet(jf, rels, System.currentTimeMillis()) { left ->
                    if (rels.size > 50) ui { say("Moving \"$name\" to Trash: $left to go") }
                }
                val list = SuppliesBrushes.load(jf)
                val sentence = SuppliesBrushes.removedSentence(name, removed)
                Log.i(TAG, "set removed: $sentence")
                ui {
                    publish(list); shown()
                    if (removed.inTrash.isEmpty()) say(sentence) else offer(sentence, "Undo") { putBack(name, removed, shown) }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "set $name not removed", t)
                ui { say("\"$name\" could not be moved to Trash.") }
            }
        }
    }

    private fun putBack(name: String, removed: SuppliesBrushes.SetRemoved, shown: () -> Unit) {
        JoyFolderHome.io().execute {
            try {
                val jf = JoyFolderHome.open(activity)
                if (jf == null) { ui { say(OUT_OF_REACH) }; return@execute }
                val back = SuppliesBrushes.putBack(jf, removed)
                val list = SuppliesBrushes.load(jf)
                val sentence = SuppliesBrushes.putBackSentence(name, removed.inTrash.size, back)
                Log.i(TAG, "set put back: $sentence")
                ui { publish(list); shown(); say(sentence) }
            } catch (t: Throwable) {
                Log.w(TAG, "set $name not put back", t)
                ui { say(SuppliesBrushes.putBackSentence(name, removed.inTrash.size, 0)) }
            }
        }
    }

    /**
     * P064: a brush Joybot made, written into Supplies/Brushes exactly as an imported one is; the list is read again and
     * published. [done] answers on the UI thread: the brush as saved (its name and id from its file), or null and why.
     */
    fun save(p: BrushPreset, images: FrozenBrushPngs?, done: (BrushPreset?, String?) -> Unit) {
        JoyFolderHome.io().execute {
            try {
                val jf = JoyFolderHome.open(activity)
                if (jf == null) {
                    ui { done(null, "JoyBrush keeps brushes in your Joy Creator folder. Choose the folder in Setup, then try again.") }
                    return@execute
                }
                val written = SuppliesBrushes.add(jf, listOf(BrushFileImport.Brush(p, images ?: FrozenBrushPngs.empty(), emptyList())))
                if (written.isEmpty()) { ui { done(null, "The brush couldn't be saved in your folder.") }; return@execute }
                val saved = SuppliesBrushes.named(p, written.first().substringAfterLast('/'))
                val list = SuppliesBrushes.load(jf)
                ui { publish(list); done(saved, null) }
            } catch (t: Throwable) {
                Log.w(TAG, "brush not saved", t)
                ui { done(null, "The brush couldn't be saved in your folder.") }
            }
        }
    }

    private fun publish(list: List<SuppliesBrushes.Brush>) {
        brushes = list.map { it.preset }
        // One line per load, for phone checks: how many came in, and the pack ones by file.
        Log.i(TAG, "folder brushes: ${list.size}, from packs: ${list.filter { it.rel.startsWith("Supplies/Packs/") }.joinToString { it.rel }}")
        images = list.associate { it.preset.id to it.images }
        files = list.filter { !it.rel.startsWith("Supplies/Packs/") }.associate { it.preset.id to it.rel }
        loaded = true
        changed()
    }

    /**
     * The canvas's picture lookup with the folder's brushes in front of whatever lookup it had: wrap once per pick,
     * never inside an earlier wrapper (the Unibrush controller swaps its own lookup in and out).
     */
    fun pngs(inner: ((BrushPreset) -> FrozenBrushPngs?)?): (BrushPreset) -> FrozenBrushPngs? =
        Lookup(images, if (inner is Lookup) inner.inner else inner)

    private class Lookup(val mine: Map<String, FrozenBrushPngs>, val inner: ((BrushPreset) -> FrozenBrushPngs?)?) :
        (BrushPreset) -> FrozenBrushPngs? {
        override fun invoke(p: BrushPreset): FrozenBrushPngs? = mine[p.id] ?: inner?.invoke(p)
    }

    fun destroy() { destroyed = true }

    private fun ui(block: () -> Unit) = activity.runOnUiThread { if (!destroyed && !activity.isFinishing) block() }

    companion object {
        private const val PROGRESS_EVERY = 25
        private const val ALL_THERE = "Those brushes from the file are all in your brushes already. Nothing was added."
        private const val OUT_OF_REACH = "Your Joy Creator folder can't be reached right now. Nothing was changed."
        private const val STOPPED = "Stopped. No brushes were added."
        const val REQUEST = 4106
        private const val TAG = "JoyBrushImport"
    }
}
