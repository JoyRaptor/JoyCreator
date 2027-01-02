package cc.joycreator.joybrush.android.library

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbContents
import cc.joycreator.joybrush.core.doc.DocOps
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.hasPixels
import cc.joycreator.joybrush.core.render.RegionRenderer
import cc.joycreator.foldergone.Shelf
import com.fadcam.joyfolder.FileKind
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.Placement
import com.fadcam.joyfolder.ReadableNames
import com.fadcam.joyfolder.SharedCopy
import com.fadcam.joyfolder.SharedCopy.Seen
import com.fadcam.joyfolder.Versions
import com.fadcam.joyfolder.android.JoyFolderHome
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Many drawings, each with a picture of itself, each kept in the Joy Creator folder.
 *
 * The owner, 2026-10-14: the lobby "doesn't show any previews of your most recent work, or the ability to organize or
 * navigate files or even create new ones." Before this, JoyBrush had exactly one drawing (`current.joybrush`) and "New
 * drawing" reopened it.
 *
 * HOW IT FITS WITHOUT TOUCHING THE ENGINE. The drawing screen still has one working file per run; the library only
 * decides WHICH file that is ([fileToOpen], from the lobby's intent) and hears about each successful save ([onSaved]).
 * Saving, recovery, backups and history are the drawing screen's own and are unchanged.
 *
 * WHERE THINGS LIVE.
 *  - The app's working copies: `<external files>/joybrush/` (`current.joybrush` is the first drawing; new ones are
 *    `drawing-<time>.joybrush`). Fast, private, and gone on uninstall, exactly like Studio's.
 *  - The person's copy: `<Joy Creator folder>/<Name>.joybrush`, written a moment after each save (the Studio mirror's
 *    design). Moved or renamed by the person? Found again by the drawing's id inside the file.
 *  - Names, ids and where each one went: `library.json` beside the working copies. Thumbnails: `thumbs/<file>.png`.
 *
 * Deleting goes to the one Trash (the folder's), and a drawing put back from Trash, or found in the folder after a
 * reinstall, comes back into the list on the next [syncFromFolder].
 */
object DrawingLibrary {

    private const val TAG = "DrawingLibrary"
    const val EXTRA_DRAWING = "joybrush_drawing_file"
    private const val LEGACY_FILE = "current.joybrush"
    private const val INDEX = "library.json"
    private const val THUMBS = "thumbs"
    private const val THUMB_SIDE = 768
    /** A thumbnail is redrawn at most this often; a save in between keeps the old picture. */
    private const val THUMB_EVERY_MS = 45_000L

    class Drawing(
        /** The working copy's file name, the key of everything here. */
        @JvmField val file: String,
        @JvmField val name: String,
        @JvmField val modified: Long,
        /** Absolute path of its thumbnail, or null when it has none yet. */
        @JvmField val thumbPath: String?,
        /** The last view the drawing was left at (L4 §3b), or null when none was noted yet. */
        @JvmField val view: RectPx? = null,
    )

    private val lock = Any()

    /**
     * Told when a drawing's picture or list entry changed (a save lands a moment after the lobby has
     * already come back). Called on a background thread; the listener posts to its own UI.
     */
    @JvmStatic
    @Volatile
    var onChange: Runnable? = null

    @JvmStatic
    fun dir(context: Context): File? = context.getExternalFilesDir("joybrush")?.also { if (!it.isDirectory) it.mkdirs() }

    // ── list / create / rename / delete (any thread; delete and rename touch the folder: not the main thread) ──

    /** One as [list] gave it out before, from what the lobby noted of it (its last view is not known). */
    @JvmStatic
    fun noted(file: String, name: String, modified: Long, thumbPath: String?): Drawing = Drawing(file, name, modified, thumbPath, null)

    /** Every drawing, most recently changed first. */
    @JvmStatic
    fun list(context: Context): List<Drawing> {
        val dir = dir(context) ?: return emptyList()
        synchronized(lock) {
            val index = readIndex(dir)
            if (!swept) { swept = true; sweepUntouched(dir, index) }
            val entries = index.optJSONObject("drawings") ?: JSONObject()
            // The original drawing is part of the library from the start, named after itself.
            val legacy = File(dir, LEGACY_FILE)
            if (legacy.isFile && !entries.has(LEGACY_FILE)) {
                entries.put(LEGACY_FILE, JSONObject().put("name", "My drawing").put("created", legacy.lastModified()))
                index.put("drawings", entries)
                // Listing must work even when the list cannot be written just now (a full phone).
                try { writeIndex(dir, index) } catch (e: Exception) { Log.w(TAG, "list not saved yet", e) }
            }
            val out = ArrayList<Drawing>()
            for (key in entries.keys()) {
                val f = File(dir, key)
                val e = entries.getJSONObject(key)
                // A drawing made but never saved has no file yet; it still exists for the person.
                val modified = if (f.isFile) f.lastModified() else e.optLong("created", 0L)
                val thumb = File(File(dir, THUMBS), "$key.png")
                out.add(Drawing(key, e.optString("name", "Drawing"), modified, if (thumb.isFile) thumb.absolutePath else null, viewOf(e)))
            }
            out.sortByDescending { it.modified }
            return out
        }
    }

    /** A new, empty drawing ("Drawing 3"). Returns its file name, ready for [openIntent]. */
    @JvmStatic
    fun create(context: Context): String? {
        val dir = dir(context) ?: return null
        synchronized(lock) {
            val index = readIndex(dir)
            val entries = index.optJSONObject("drawings") ?: JSONObject()
            val taken = HashSet<String>()
            for (k in entries.keys()) taken.add(entries.getJSONObject(k).optString("name").lowercase())
            var n = entries.length() + 1
            while ("drawing $n" in taken) n++
            val now = System.currentTimeMillis()
            var file = "drawing-$now.joybrush"
            while (File(dir, file).exists() || entries.has(file)) file = "drawing-${now + 1}.joybrush"
            entries.put(file, JSONObject().put("name", "Drawing $n").put("created", now).put(FRESH, true))
            index.put("drawings", entries)
            // A drawing that is not on the list would open as some OTHER drawing ([fileToOpen] falls back to the
            // last one): no new drawing rather than that.
            try { writeIndex(dir, index) } catch (e: Exception) { Log.w(TAG, "new drawing not made: the list could not be saved", e); return null }
            return file
        }
    }

    /** The intent that opens [file] on the drawing screen. */
    @JvmStatic
    fun openIntent(context: Context, file: String): Intent =
        Intent(context, cc.joycreator.joybrush.android.JoyBrushActivity::class.java).putExtra(EXTRA_DRAWING, file)

    /**
     * The working file of the drawing whose copy in the person's folder is [rel] ("Dino walk.joybrush"), or null when
     * the list has none there (DR4-c: a drawing shared in is listed by [syncFromFolder], then opened by this name).
     */
    @JvmStatic
    fun fileForFolderPath(context: Context, rel: String): String? {
        val dir = dir(context) ?: return null
        synchronized(lock) {
            val entries = readIndex(dir).optJSONObject("drawings") ?: return null
            for (k in entries.keys()) if (entries.getJSONObject(k).optString("folderPath", "") == rel) return k
        }
        return null
    }

    /** The drawing the lobby's "Carry on" opens: the one last opened, else the newest. */
    @JvmStatic
    fun lastOpened(context: Context): String? {
        val dir = dir(context) ?: return null
        val all = list(context)
        val last = synchronized(lock) { readIndex(dir).optString("lastOpened", "") }
        return all.firstOrNull { it.file == last }?.file ?: all.firstOrNull()?.file
    }

    /**
     * Rename: the list's name and the file in the person's folder ("Dino walk.joybrush"). The working copy keeps its
     * file name. Not on the main thread.
     */
    @JvmStatic
    fun rename(context: Context, file: String, newName: String): Boolean =
        dir(context)?.let { dir -> rename(dir, file, newName) { JoyFolderHome.open(context) } } ?: false

    internal fun rename(dir: File, file: String, newName: String, open: () -> JoyFolder?): Boolean {
        val clean = ReadableNames.sanitize(newName.trim()).ifEmpty { return false }
        val folderPath: String?
        val id: String?
        synchronized(lock) {
            val index = readIndex(dir)
            val e = index.optJSONObject("drawings")?.optJSONObject(file) ?: return false
            id = e.optString("docId", "").ifEmpty { null }
            e.put("name", clean)
            e.remove(FRESH)   // named by the person: theirs to keep, blank or not
            folderPath = e.optString("folderPath", "").ifEmpty { null }
            try { writeIndex(dir, index) } catch (ex: Exception) { Log.w(TAG, "not renamed: the list could not be saved", ex); return false }
        }
        if (folderPath != null) {
            try {
                val jf = open()
                // After a change of folder another drawing can lie at that place: its name is not ours to change.
                if (jf != null && isOurs(jf, dir, file, id, folderPath)) {
                    val wanted = jf.freeName(Placement.parentOf(folderPath), "$clean.joybrush")
                    if (jf.fs.rename(folderPath, wanted)) {
                        val now = Placement.join(Placement.parentOf(folderPath), wanted)
                        setFolderPath(dir, file, now)
                        Versions.follow(jf, folderPath, now)
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "folder copy not renamed; the next save writes the new name", e)
            }
        }
        return true
    }

    /** Is the folder's file at [rel] this drawing's own copy? By its id; where that does not say, only the very file this device last wrote or read there. */
    private fun isOurs(jf: JoyFolder, dir: File, file: String, id: String?, rel: String): Boolean {
        val there = jf.fs.stat(rel) ?: return false
        val inside = docIdIn(jf, rel)
        if (id != null && id == inside && FolderAdoption.identifies(id)) return true
        return !FolderAdoption.someoneElses(id, inside) &&
            seenOf(dir, file)?.here(jf)?.let { it.size == there.size && it.modified == there.modified } == true   // (not its place: that is noted at the next copy)
    }

    /**
     * Delete: the folder's copy goes to the one Trash with its earlier versions (all restorable there), then the
     * working copy and its thumbnail go. Refused when the folder can't be reached, because then nothing could bring it back.
     * Not on the main thread. Returns null when done, else the reason in words.
     */
    @JvmStatic
    fun delete(context: Context, file: String): String? {
        val dir = dir(context) ?: return "this phone has no drawing folder"
        val working = File(dir, file)
        val jf = JoyFolderHome.open(context) ?: return "your Joy Creator folder can't be reached, so it couldn't be put back later"
        var id: String? = null
        var trashName: String? = null
        try {
            if (working.isFile) {
                // Make sure the folder has the latest before it goes to Trash.
                val rel = mirrorFile(context, jf, dir, file, null)
                if (rel != null) {
                    id = docIdIn(jf, rel)
                    PutAwayVersions.toFolder(jf, rel, working)
                    trashName = jf.trash(rel, System.currentTimeMillis())
                }
            }
        } catch (e: Exception) {
            return "it couldn't be moved to Trash (${e.message})"
        }
        return offTheList(dir, file, id).also {
            if (it == null) cc.joycreator.joybrush.android.timelapse.TimeLapses.trashed(context, id, file, trashName, System.currentTimeMillis())
        }
    }

    /** [file] is in the Trash with its versions: off the list, and its working file goes. Null when done, else the reason in words. */
    private fun offTheList(dir: File, file: String, id: String?): String? {
        val working = File(dir, file)
        synchronized(lock) {
            val index = readIndex(dir)
            index.optJSONObject("drawings")?.remove(file)
            if (index.optString("lastOpened") == file) index.remove("lastOpened")
            PutAwayVersions.note(index, id)
            // The list first: with the file gone but still listed, the list would show a drawing that opens blank.
            try { writeIndex(dir, index) } catch (e: Exception) {
                Log.w(TAG, "not deleted: the list could not be saved", e)
                return "the drawing list couldn't be saved, so it was left where it is"
            }
            // Inside the lock with the list change: a drawing file the list does not know is put back on the list
            // ([adoptUnlisted]), so the file must be gone before anyone else can read the list.
            working.delete()
            // Its versions went to Trash with it; one left here would bring it back as a new one.
            cc.joycreator.joybrush.androidkit.io.DrawingVersions.directory(working).deleteRecursively()
            File(working.path + ".bak").delete()
        }
        File(File(dir, THUMBS), "$file.png").delete()
        return null
    }

    // ── the drawing screen's two hooks ──

    /**
     * Which working file the drawing screen uses for this run: the one the lobby asked for, else the last one opened,
     * else the original. Remembered as "last opened". Main thread is fine (no folder I/O).
     */
    @JvmStatic
    fun fileToOpen(context: Context, intent: Intent?): File? {
        val dir = dir(context) ?: return null
        val asked = intent?.getStringExtra(EXTRA_DRAWING)
        synchronized(lock) {
            val index = readIndex(dir)
            val entries = index.optJSONObject("drawings") ?: JSONObject()
            // An untouched drawing taken off the list ([dropUntouched]) and asked for again (Recents): the same blank page
            // back on the list, never some other drawing in its place.
            index.optJSONObject(DROPPED)?.optJSONObject(asked ?: "")?.let { was ->
                if (!entries.has(asked!!)) { entries.put(asked, was); index.put("drawings", entries) }
                index.getJSONObject(DROPPED).remove(asked)
            }
            var name = asked?.takeIf { it.endsWith(".joybrush") && !it.contains('/') && !it.contains('\\') && entries.has(it) }
                ?: index.optString("lastOpened", "").takeIf { it.isNotEmpty() && entries.has(it) }
                ?: LEGACY_FILE
            if (name == LEGACY_FILE && !entries.has(LEGACY_FILE)) {
                entries.put(LEGACY_FILE, JSONObject().put("name", "My drawing").put("created", System.currentTimeMillis()).put(FRESH, true))
                index.put("drawings", entries)
            }
            openedHere.add(name)
            val before = index.optString("lastOpened", "")
            if (before.isNotEmpty() && before != name) index.put(OPENED_BEFORE, before)
            index.put("lastOpened", name)
            // "Last opened" is a convenience; failing to note it must never stop a drawing from opening.
            try { writeIndex(dir, index) } catch (e: Exception) { Log.w(TAG, "last opened not noted", e) }
            return File(dir, name)
        }
    }

    // ── a drawing nobody touched isn't kept (LOB-blank, 12-23) ──

    /** On a list entry: made by the app and never saved, named or given a cover. */
    private const val FRESH = "fresh"
    private const val DROPPED = "dropped"
    private const val OPENED_BEFORE = "openedBefore"
    private var swept = false
    /** Opened since the app started: the drawing screen looks after these itself. */
    private val openedHere = HashSet<String>()

    /** True when nothing of [file] was ever saved: no file, no backup, no earlier version, no folder copy, and still [FRESH]. */
    private fun neverSaved(dir: File, file: String, entry: JSONObject): Boolean {
        val f = File(dir, file)
        return entry.optBoolean(FRESH) && entry.optString("docId").isEmpty() && entry.optString("folderPath").isEmpty() &&
            !f.exists() && !File(f.path + ".bak").exists() && !File(f.path + ".tmp").exists() &&
            cc.joycreator.joybrush.androidkit.io.DrawingVersions.directory(f).list().isNullOrEmpty()
    }

    private fun takeOffList(dir: File, index: JSONObject, file: String) {
        val entries = index.getJSONObject("drawings")
        val kept = index.optJSONObject(DROPPED) ?: JSONObject().also { index.put(DROPPED, it) }
        kept.put(file, entries.remove(file))
        while (kept.length() > 20) kept.remove(kept.keys().asSequence().minByOrNull { kept.getJSONObject(it).optLong("created") } ?: break)
        if (index.optString("lastOpened") == file) {
            val before = index.optString(OPENED_BEFORE, "")
            if (entries.has(before) && File(dir, before).isFile) index.put("lastOpened", before) else index.remove("lastOpened")
        }
    }

    /**
     * The person left the new drawing [file] without a mark on it: off the list. Only a line of the list goes, and only
     * when nothing of the drawing was ever saved ([neverSaved]); no file is ever deleted here. True when it went.
     */
    fun dropUntouched(context: Context, file: String): Boolean {
        val dir = dir(context) ?: return false
        synchronized(lock) {
            val index = readIndex(dir)
            val entry = index.optJSONObject("drawings")?.optJSONObject(file) ?: return false
            if (!neverSaved(dir, file, entry)) return false
            takeOffList(dir, index, file)
            try { writeIndex(dir, index) } catch (e: Exception) { Log.w(TAG, "a blank drawing stays listed: the list could not be saved", e); return false }
        }
        onChange?.run()
        return true
    }

    /** Untouched drawings the drawing screen never got to leave (the app was swiped away or closed by the phone). */
    private fun sweepUntouched(dir: File, index: JSONObject) {
        val entries = index.optJSONObject("drawings") ?: return
        val gone = entries.keys().asSequence().filter { it !in openedHere && neverSaved(dir, it, entries.getJSONObject(it)) &&
            entries.getJSONObject(it).optLong("created") < startedAt }.toList()
        if (gone.isEmpty()) return
        for (f in gone) takeOffList(dir, index, f)
        try { writeIndex(dir, index) } catch (e: Exception) { Log.w(TAG, "blank drawings not cleared from the list yet", e) }
    }
    private val startedAt = System.currentTimeMillis()

    /** Tests: as if the app had just started. */
    internal fun forgetThisRun() = synchronized(lock) { swept = false; openedHere.clear() }

    /** Nothing at all in what a save read: no paint, line, media, mask or words, and only the one layer a new drawing has. */
    internal fun isBlank(c: JbContents): Boolean = c.tiles.isEmpty() && c.slabs.isEmpty() && c.mediaTiles.isEmpty() &&
        c.strokes.values.all { it.isEmpty() } && c.doc.layers.size <= 1 && c.doc.layers.all { it.mask == null && it.text == null }

    /**
     * After a successful save of [file] (the drawing screen's writer thread): refresh the thumbnail now and then, and
     * have the person's folder copy follow. Never throws: a library problem must not look like a failed save.
     *
     * With [pictures], the list is told here and the pictures are drawn there, from the file, then [afterPictures]: a
     * Library picture took 16 s on the Note 9, and on the saving thread the drawing, reopened, stayed blank that long.
     */
    @JvmStatic
    @JvmOverloads
    fun onSaved(context: Context, file: File, contents: JbContents, whole: Boolean = true, leaving: Boolean = false,
        view: RectPx? = null, pictures: java.util.concurrent.Executor? = null, afterPictures: () -> Unit = {}) {
        val app = context.applicationContext
        val dir = file.parentFile ?: return
        var shown = view
        try {
            synchronized(lock) {
                val index = readIndex(dir)
                val e = index.optJSONObject("drawings")?.optJSONObject(file.name)
                if (e != null) {
                    e.put("docId", contents.doc.id)
                    e.remove(FRESH)
                    // L4 §3b: the last view is kept on the list, so a picture made later (a restore, a missing one) frames the same part.
                    shown = pictureView(e, view)
                    if (view != null) e.put("view", viewJson(view))
                    writeIndex(dir, index)
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "the list was not told of ${file.name}", t)
        }
        val draw = Runnable {
            drawPictures(app, dir, file, contents, whole, leaving, shown, fromFileOnly = pictures != null)
            try { afterPictures() } catch (t: Throwable) { Log.w(TAG, "after the pictures of ${file.name}", t) }
            onChange?.run()
        }
        if (pictures == null) draw.run() else pictures.execute(draw)
        if (!JoyFolderHome.isChosen(app)) return
        // The folder copy is the whole file written again through the folder's own door (tens of megabytes for a full
        // page). Autosaves come every 15 to 30 s since 2026-11-16; the copy follows at most once in [FOLDER_COPY_EVERY_MS],
        // and always after a save that read everything (the first of a screen, and leaving it), so the folder is never
        // behind when the person looks at it.
        val now = android.os.SystemClock.elapsedRealtime()
        synchronized(folderCopied) {
            val last = folderCopied[file.path]
            if (!whole && last != null && now - last < FOLDER_COPY_EVERY_MS) return
            folderCopied[file.path] = now
        }
        JoyFolderHome.io().execute {
            try {
                val jf = JoyFolderHome.open(app)
                if (jf == null) {
                    Log.w(TAG, "folder copy of ${file.name} not written: the Joy Creator folder can't be opened")
                    folderCopyOwed(file); tellFolderCopyFailed(app, file.name)
                    return@execute
                }
                val began = android.os.SystemClock.elapsedRealtime()
                mirrorFile(app, jf, dir, file.name, contents.doc.id)
                Log.i(TAG, "folder copy of ${file.name}: ${file.length() shr 10} KB in ${android.os.SystemClock.elapsedRealtime() - began} ms")
            } catch (e: Throwable) {
                // Throwable: running out of memory here is an Error, and on this plain worker thread an Error that
                // nobody catches closes the whole app, right after a save (work-loss audit 2026-11-10).
                Log.w(TAG, "folder copy of ${file.name} not written; the next save tries again", e)
                folderCopyOwed(file); tellFolderCopyFailed(app, file.name)
            }
        }
    }

    /** The Library's thumbnail, and on leaving the lobby's still, of the save just made ([onSaved]). Never throws. */
    private fun drawPictures(app: Context, dir: File, file: File, contents: JbContents, whole: Boolean, leaving: Boolean,
        shown: RectPx?, fromFileOnly: Boolean) {
        try {
            val thumb = File(File(dir, THUMBS), "${file.name}.png")
            // [whole] false: a save that read back only the tiles that changed. Its contents are not the picture, so the
            // thumbnail waits for a save that read everything (leaving the screen always is one).
            // [leaving]: the person is about to see the Library, so its picture is made from this very save whatever its age
            // (it could be 45 s of drawing behind).
            // A save on leaving that read only what changed (JBX-36 S3), or pictures drawn after the save has let go of
            // its tiles: the picture is the file just written, read a tile at a time.
            val fromFile = fromFileOnly || (!whole && leaving)
            if ((whole || leaving) && (leaving || !thumb.isFile || System.currentTimeMillis() - thumb.lastModified() > THUMB_EVERY_MS)) {
                (if (fromFile) thumbnailOfFile(file, shown) else thumbnailOf(contents, shown))?.let { bmp ->
                    thumb.parentFile?.mkdirs()
                    val tmp = File(thumb.path + ".tmp")
                    FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    bmp.recycle()
                    if (!tmp.renameTo(thumb)) { thumb.delete(); tmp.renameTo(thumb) }
                }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "thumbnail not refreshed for ${file.name}", t)
        }
        // HERO-1: leaving the drawing, the person is about to see the lobby, whose hero shows this drawing: a sharp still
        // at the hero card's real size beside the thumbnail (the thumbnail is small and point-sampled; stretched over
        // the card it looked grainy). A save that read only what changed is drawn from the file just written.
        if (!leaving) return
        try {
            val hero = File(File(dir, THUMBS), heroStillName(file.name))
            val card = heroCard(app)
            (if (whole && !fromFileOnly) heroStillOf(contents, card[0], card[1], shown)
            else heroStillOfFile(file, card[0], card[1], shown))?.let { bmp ->
                hero.parentFile?.mkdirs()
                val tmp = File(hero.path + ".tmp")
                FileOutputStream(tmp).use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                bmp.recycle()
                if (!tmp.renameTo(hero)) { hero.delete(); tmp.renameTo(hero) }
            }
        } catch (t: Throwable) {
            Log.w(TAG, "lobby picture not refreshed for ${file.name}", t)
        }
    }

    /** The folder copy was not made: the next save tries again whatever the clock says. */
    private fun folderCopyOwed(file: File) { synchronized(folderCopied) { folderCopied.remove(file.path) } }

    private val folderCopyNotice = FolderCopyNotice()
    private const val FOLDER_COPY_EVERY_MS = 60_000L
    /** When each working file's folder copy was last asked for (elapsed ms), by path. */
    private val folderCopied = HashMap<String, Long>()

    /** Tells the person, once per drawing per session, that the copy in their Joy Creator folder was not made. Any thread. */
    private fun tellFolderCopyFailed(app: Context, file: String) {
        if (!folderCopyNotice.firstFailure(file)) return
        cc.joycreator.joybrush.android.chrome.JbPopups.note(app, FolderCopyNotice.SENTENCE, cc.joycreator.joybrush.android.chrome.JbNoteKind.WARN)
    }

    /** The copying of the drawings into a folder just chosen: number [at] of [of]. */
    fun interface Copying {
        fun step(at: Int, of: Int)
    }

    /** How many drawings still have no copy in the folder, and whether its storage has no room left. */
    class Copied(val without: Int, val full: Boolean)

    private class FolderChanged : RuntimeException()

    /**
     * FOLD-oldfolder: a copy in the folder of every drawing that has none there, now; the next visit to the lobby tries those
     * again that could not be. Ends when another folder is chosen meanwhile. Folder I/O: call on [JoyFolderHome.io].
     */
    @JvmStatic
    fun copyAll(context: Context, told: Copying?): Copied {
        val dir = dir(context) ?: return Copied(0, false)
        fun all() = Copied(synchronized(lock) { readIndex(dir).optJSONObject("drawings")?.length() ?: 0 }, false)
        val jf = JoyFolderHome.open(context) ?: return all()
        separateSharedCopies(context, jf, dir)
        return try {
            backfillFolderCopies(context, jf, dir) { at, of ->
                if (JoyFolderHome.open(context) !== jf) throw FolderChanged()
                told?.step(at, of)
            }
        } catch (_: FolderChanged) { all() }
    }

    /**
     * Bring in drawings that are in the person's folder but not in the list: put back from Trash, copied in by hand,
     * or the whole folder after a reinstall. Folder I/O: call on [JoyFolderHome.io]. Returns how many came in.
     */
    @JvmStatic
    fun syncFromFolder(context: Context): Int {
        val dir = dir(context) ?: return 0
        val jf = JoyFolderHome.open(context) ?: return 0
        separateSharedCopies(context, jf, dir)
        // Before the paths below are read, or a copy made here would come back in as a new drawing.
        backfillFolderCopies(context, jf, dir)
        jf.index.scan(jf.fs)
        takeNews(context, jf, dir)
        val known = HashSet<String>()
        val knownPaths = HashSet<String>()
        synchronized(lock) {
            val entries = readIndex(dir).optJSONObject("drawings") ?: JSONObject()
            for (k in entries.keys()) {
                val e = entries.getJSONObject(k)
                e.optString("docId", "").takeIf { it.isNotEmpty() }?.let { known.add(it) }
                e.optString("folderPath", "").takeIf { it.isNotEmpty() }?.let { knownPaths.add(it) }
            }
        }
        var added = 0
        // What a sync app set aside comes last, so the drawing itself is known by then; one that becomes a drawing of its own
        // is brought in by the same loop ([fromClash] adds it to the index).
        val clashes = jf.index.items().filter { FileKind.of(Placement.nameOf(it.path)) == FileKind.DRAWING && SharedCopy.clashOf(Placement.nameOf(it.path)) != null }
        val rest = ArrayDeque(jf.index.items().filter { it !in clashes } + clashes)
        while (rest.isNotEmpty()) {
            val it = rest.removeFirst()
            if (FileKind.of(Placement.nameOf(it.path)) != FileKind.DRAWING || it.path in knownPaths) continue
            val id = docIdIn(jf, it.path) ?: continue
            if (notWhole.contains(stampOf(it))) continue
            // The once-shared id says nothing about which drawing a file is: those are told apart by path only.
            if (FolderAdoption.knownById(id, known)) {
                try { fromClash(jf, dir, it, id, known)?.let(rest::add) } catch (e: Exception) { Log.w(TAG, "a sync app's copy not looked at now: ${it.path}", e) }
                continue
            }
            val now = System.currentTimeMillis()
            val name = "drawing-$now-${added + 1}.joybrush"
            val target = File(dir, name)
            val tmp = File(dir, "$name.tmp")
            // LIB-MESS (12-23): one that can't be copied (a full phone) doesn't stop the rest, and leaves nothing behind.
            val says: String
            try {
                says = jf.fs.open(it.path).use { input -> FileOutputStream(tmp).use { out -> SharedCopy.hashOf(input, out).also { out.fd.sync() } } }
            } catch (e: Exception) {
                Log.w(TAG, "not brought in now: ${it.path}", e)
                tmp.delete()
                continue
            }
            // A drawing still being copied from a computer has its id and not its end. Taken in now, it would stay a broken
            // drawing for good: the whole one, there a minute later, has an id the list already knows.
            if (!isWhole(tmp)) {
                Log.w(TAG, "not a whole drawing (yet): ${it.path}")
                notWhole.add(stampOf(it))
                tmp.delete()
                continue
            }
            if (!tmp.renameTo(target)) { tmp.delete(); continue }
            synchronized(lock) {
                val index = readIndex(dir)
                val entries = index.optJSONObject("drawings") ?: JSONObject()
                entries.put(name, JSONObject()
                    .put("name", FileKind.baseOf(Placement.nameOf(it.path)))
                    .put("created", now).put("docId", id).put("folderPath", it.path)
                    .put(COPY_OF, target.lastModified()).put(SEEN, Seen.next(jf, null, it.path, it.size, it.modified, says, null).toJson()))
                index.put("drawings", entries)
                writeIndex(dir, index)
            }
            known.add(id)
            added++
            // Put back from Trash: JoyBrush's Earlier versions has them again too.
            try {
                if (synchronized(lock) { PutAwayVersions.wasPutAway(readIndex(dir), id) }) PutAwayVersions.fromFolder(jf, it.path, target)
            } catch (e: Exception) {
                Log.w(TAG, "earlier versions of ${it.path} stay in the folder only", e)
            }
            // A picture for it straight away, so the list isn't a row of blanks after a reinstall.
            try {
                // Tiles stay in the file while the small picture is drawn: a big drawing does not fit the heap.
                val contents = JbArchive.openDeferringMedia(target)
                val picture = try { thumbnailOf(contents) } finally { (contents.tiles as? java.io.Closeable)?.close() }
                picture?.let { bmp ->
                    val thumb = File(File(dir, THUMBS), "$name.png")
                    thumb.parentFile?.mkdirs()
                    FileOutputStream(thumb).use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 100, out) }
                    bmp.recycle()
                }
            } catch (t: Throwable) {
                Log.w(TAG, "no thumbnail for restored ${it.path}", t)
            }
        }
        return added
    }

    /** Folder drawings found cut short, by path, size and date: looked at again only when the file changes. */
    private val notWhole = java.util.Collections.synchronizedSet(HashSet<String>())

    private fun stampOf(it: com.fadcam.joyfolder.FolderIndex.Item) = "${it.path}|${it.size}|${it.modified}"

    /** A zip's list of contents is its last part, so one cut short can't be opened as a file. */
    private fun isWhole(f: File): Boolean = try {
        java.util.zip.ZipFile(f).use { it.size() > 0 }
    } catch (e: java.io.IOException) {
        false
    }

    /**
     * LIB-MESS: what the Library needs to say about drawings in the folder that are not in the list, looked up once for a
     * whole read. [troubleOf]: 1 = can't be read, or is not all there; 2 = another copy of a drawing in the list; 0 = in the
     * list, or about to be ([syncFromFolder]).
     */
    class FolderLook internal constructor(private val jf: JoyFolder, private val placeById: Map<String, String>, private val places: Set<String>) {
        fun troubleOf(it: com.fadcam.joyfolder.FolderIndex.Item): Int {
            if (it.path in places) return 0
            if (notWhole.contains(stampOf(it))) return 1
            val id = docIdIn(jf, it.path) ?: return 1
            if (!FolderAdoption.knownById(id, placeById.keys)) return 0
            val place = placeById[id]
            return if (!place.isNullOrEmpty() && jf.index.get(place) != null) 2 else 0
        }
    }

    @JvmStatic
    fun folderLook(context: Context, jf: JoyFolder): FolderLook {
        val byId = HashMap<String, String>()
        val places = HashSet<String>()
        dir(context)?.let { dir ->
            synchronized(lock) {
                val entries = readIndex(dir).optJSONObject("drawings") ?: JSONObject()
                for (k in entries.keys()) {
                    val e = entries.getJSONObject(k)
                    val place = e.optString("folderPath", "")
                    if (place.isNotEmpty()) places.add(place)
                    e.optString("docId", "").takeIf { it.isNotEmpty() }?.let { byId[it] = place }
                }
            }
        }
        return FolderLook(jf, byId, places)
    }

    /**
     * Draw the pictures drawings don't have yet (made before thumbnails existed). Reads each archive, so: a
     * background thread, one at a time, and a drawing too big for memory is skipped, never fatal. Returns how many.
     */
    @JvmStatic
    fun fillMissingThumbnails(context: Context): Int {
        val dir = dir(context) ?: return 0
        var made = 0
        for (d in list(context)) {
            if (d.thumbPath != null) continue
            val f = File(dir, d.file)
            if (!f.isFile) continue
            try {
                val contents = JbArchive.openDeferringMedia(f)
                val bmp = (try { thumbnailOf(contents, d.view) } finally { (contents.tiles as? java.io.Closeable)?.close() }) ?: continue
                val thumb = File(File(dir, THUMBS), "${d.file}.png")
                thumb.parentFile?.mkdirs()
                FileOutputStream(thumb).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
                made++
            } catch (t: Throwable) {
                Log.w(TAG, "no thumbnail for ${d.file}", t)
            }
        }
        return made
    }

    // ── internals ──

    /**
     * Write the working copy [file] to its place in the folder. The place is remembered; a copy the person moved is
     * found again by the drawing's id; a new one goes where new work goes (the top), by its readable name.
     * Returns the folder path.
     */
    internal fun mirrorFile(context: Context, jf: JoyFolder, dir: File, file: String, docId: String?, look: Boolean = false): String? {
        separateSharedCopies(context, jf, dir)
        val working = File(dir, file)
        if (!working.isFile) return null
        var name = "Drawing"
        var rel: String?
        var id = docId
        synchronized(lock) {
            val e = readIndex(dir).optJSONObject("drawings")?.optJSONObject(file) ?: return null
            name = e.optString("name", "Drawing")
            rel = e.optString("folderPath", "").ifEmpty { null }
            if (id == null) id = e.optString("docId", "").ifEmpty { null }
        }
        if (rel != null && jf.fs.stat(rel!!) == null) rel = null
        // A working file cut off (a power cut, a full phone) never goes over the folder's copy, which may be the good one.
        if (!isWhole(working)) return rel
        if (rel != null && FolderAdoption.someoneElses(id, docIdIn(jf, rel!!))) {
            Log.w(TAG, "$rel holds another drawing; $file gets a file of its own")
            rel = null
        }
        if (rel == null && id != null) {
            rel = ownFileInFolder(jf, dir, file, id)
        }
        if (rel == null) {
            val where = jf.prepareDir(Placement.What.NEW_WORK, null, null, FileKind.DRAWING)
            rel = Placement.join(where, jf.freeName(where, ReadableNames.sanitize(name) + ".joybrush"))
        }
        val seen = seenOf(dir, file)?.here(jf)
        val there = jf.fs.stat(rel!!)
        // JB-newerfile: the folder's copy is from a newer app than this one and ours is not. Seen before or not, it is not ours
        // to write over: it becomes a drawing of its own beside it, as when two devices have both worked on it.
        val newer = there != null && !JbArchive.isNewer(working) && JbArchive.isNewer(jf.fs.open(rel!!))
        if (there != null && (newer || seen?.isAt(rel!!, there.size, there.modified) != true)) {
            // Not the copy this phone last wrote or read (BAK-2): another device has worked on this drawing, or a sync app has
            // only written the same thing again.
            val theirs = File(dir, "$file.theirs")
            try {
                val says = jf.fs.open(rel!!).use { input -> FileOutputStream(theirs).use { out -> SharedCopy.hashOf(input, out) } }
                val size = working.length()
                val time = working.lastModified()
                val ours = FileInputStream(working).use { SharedCopy.hashOf(it, null) }
                val whole = isWhole(theirs)   // cut short: nothing in it to keep
                val turn = SharedCopy.turn(seen, ours, if (whole) says else null, emptyMap(), there.modified.compareTo(working.lastModified()))
                    .let { if (newer && whole && it == SharedCopy.Turn.WRITE) SharedCopy.Turn.BOTH else it }
                Log.i(TAG, "$file: the folder's copy was written by somebody else: $turn")
                when (turn) {
                    SharedCopy.Turn.SAME -> {
                        setSeen(dir, file, Seen.next(jf, seen, rel!!, there.size, there.modified, says, null), working.lastModified())
                        return rel
                    }
                    SharedCopy.Turn.TAKE -> {
                        // Only its copy in the app gives way, kept as an earlier version; never under a screen that holds it.
                        if (!look || isHeld(file)) return rel
                        val now = System.currentTimeMillis()
                        val kept = FileInputStream(working).use { Versions.add(jf, rel!!, now, it) }
                        // Keeping a big drawing takes seconds: a screen may have opened it meanwhile, or drawn in it and closed.
                        // Then it stays as it is; the next look, or the next save, meets the folder's copy again.
                        val came = theirs.lastModified()
                        if (!swapUnlessOpen(file) { working.length() == size && working.lastModified() == time && theirs.renameTo(working) }) {
                            jf.fs.delete(kept)   // this look's own; older ones are not touched, nor pushed out by it
                            Log.i(TAG, "$file: opened or changed while its copy was being kept; the folder's copy waits")
                            return rel
                        }
                        setSeen(dir, file, Seen.next(jf, seen, rel!!, there.size, there.modified, says, null), came)
                        File(File(dir, THUMBS), "$file.png").delete()   // made again from what it is now ([fillMissingThumbnails])
                        File(File(dir, THUMBS), heroStillName(file)).delete()
                        try { Versions.prune(jf, rel!!, now) } catch (e: Exception) { Log.w(TAG, "older versions of $file not cleared yet", e) }
                        return rel
                    }
                    SharedCopy.Turn.BOTH -> {
                        val newId = SharedCopy.idBeside(id ?: file, says)
                        if (!listed(dir, newId)) SharedCopy.setAside(jf, rel!!, newId, System.currentTimeMillis(), java.util.TimeZone.getDefault())
                    }
                    SharedCopy.Turn.WRITE -> {}
                }
            } finally {
                theirs.delete()
            }
        }
        // Which save this copy is of, noted BEFORE reading: a save landing during the copy leaves a newer working copy,
        // and the next sync then sees the folder behind ([copyBehind]) and copies again.
        val of = working.lastModified()
        // A piece at a time: a drawing can be tens of megabytes, and reading all of it into memory to copy it ran the
        // phone out of memory while the picture itself was still held for the save.
        val digest = java.security.DigestInputStream(FileInputStream(working), java.security.MessageDigest.getInstance("SHA-256"))
        digest.use { jf.writeAtomicFrom(rel!!, it) }
        val says = digest.messageDigest.digest().take(12).joinToString("") { b -> "%02x".format(java.util.Locale.ROOT, b) }
        val st = jf.fs.stat(rel!!)
        if (st != null) jf.index.put(rel!!, st.size, st.modified, null, "joybrush")
        jf.saveIndex()
        setFolderPath(dir, file, rel!!, of)
        if (st != null) setSeen(dir, file, Seen.next(jf, seen, rel!!, st.size, st.modified, says, null), of)
        return rel
    }

    // ── What this phone last saw in the folder (BAK-2, SharedCopy): two phones can share one folder ──

    /** On a list entry: this phone's note of the folder copy it last wrote or read. */
    private const val SEEN = "folderSaw"

    private fun seenOf(dir: File, file: String): Seen? = synchronized(lock) {
        Seen.fromJson(readIndex(dir).optJSONObject("drawings")?.optJSONObject(file)?.optString(SEEN, ""))
    }

    private fun setSeen(dir: File, file: String, seen: Seen, copyOf: Long) = synchronized(lock) {
        val index = readIndex(dir)
        val e = index.optJSONObject("drawings")?.optJSONObject(file) ?: return@synchronized
        e.put(SEEN, seen.toJson()).put("folderPath", seen.place).put(COPY_OF, copyOf)
        writeIndex(dir, index)
    }

    private fun listed(dir: File, docId: String): Boolean = synchronized(lock) {
        val entries = readIndex(dir).optJSONObject("drawings") ?: return false
        entries.keys().asSequence().any { entries.optJSONObject(it)?.optString("docId") == docId }
    }

    /** Which drawing each open Joy Brush screen has in memory: its file is not replaced under it, on the screen or behind it. */
    private val holders = java.util.WeakHashMap<Any, String>()

    /** A drawing screen tells this which drawing it holds, and null when it is gone. */
    @JvmStatic
    fun held(by: Any, file: String?) = synchronized(holders) { if (file == null) holders.remove(by) else holders[by] = file; Unit }

    private fun isHeld(file: String) = synchronized(holders) { holders.containsValue(file) }

    /**
     * [swap] the file for another, or take it away, unless a screen holds [file]. One that opens it now waits for it ([held]), so
     * nothing slow belongs in it.
     */
    private inline fun swapUnlessOpen(file: String, swap: () -> Boolean): Boolean =
        synchronized(holders) { !holders.containsValue(file) && swap() }

    /** No more than this is read for notes in one visit, for drawings from before the notes (a phone full of big ones). */
    private const val FIRST_LOOK_BYTES = 300L shl 20

    /** Listed drawings whose copy in the folder isn't the one this phone last wrote or read: another device's work comes in. */
    internal fun takeNews(context: Context, jf: JoyFolder, dir: File) {
        val at = HashMap<String, Pair<String, Seen?>>()
        val behind = HashSet<String>()
        synchronized(lock) {
            val entries = readIndex(dir).optJSONObject("drawings") ?: return
            for (k in entries.keys()) {
                val e = entries.getJSONObject(k)
                val rel = e.optString("folderPath", "").ifEmpty { null } ?: continue
                at[k] = rel to Seen.fromJson(e.optString(SEEN, ""))?.here(jf)
                if (copyBehind(e, File(dir, k))) behind.add(k)
            }
        }
        var budget = FIRST_LOOK_BYTES
        for ((file, was) in at) {
            val item = jf.index.get(was.first) ?: continue
            val working = File(dir, file)
            if (!working.isFile || was.second?.isAt(item.path, item.size, item.modified) == true) continue
            try {
                if (was.second == null && file !in behind && item.size == working.length()) {
                    if (budget <= 0) continue
                    budget -= working.length()
                    val says = FileInputStream(working).use { SharedCopy.hashOf(it, null) }
                    setSeen(dir, file, Seen.next(jf, null, item.path, item.size, item.modified, says, null), working.lastModified())
                } else mirrorFile(context, jf, dir, file, null, look = true)
            } catch (e: Throwable) {
                Log.w(TAG, "what another device did to $file not looked at now", e)
            }
        }
    }

    /** Files a sync app left that hold nothing the list hasn't got, by path, size and date. */
    private val nothingNew = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * [item] holds a drawing the list has. When a sync app put it there as the losing side of a clash, and it says something
     * this phone has not seen, it becomes a drawing of its own; the file made for it is returned.
     */
    private fun fromClash(jf: JoyFolder, dir: File, item: com.fadcam.joyfolder.FolderIndex.Item, id: String, known: Set<String>): com.fadcam.joyfolder.FolderIndex.Item? {
        if (SharedCopy.clashOf(Placement.nameOf(item.path)) == null || nothingNew.contains(stampOf(item))) return null
        val says = jf.fs.open(item.path).use { SharedCopy.hashOf(it, null) }
        val seen = synchronized(lock) {
            val entries = readIndex(dir).optJSONObject("drawings") ?: return null
            entries.keys().asSequence().firstOrNull { entries.optJSONObject(it)?.optString("docId") == id }
        }?.let { seenOf(dir, it)?.here(jf) }
        if (seen != null && (seen.hash == says || says in seen.past)) { nothingNew.add(stampOf(item)); return null }
        val newId = SharedCopy.idBeside(id, says)
        val made = if (newId in known) null   // the other device has already made it a drawing of its own
            else SharedCopy.setAside(jf, item.path, newId, if (item.modified > 0) item.modified else System.currentTimeMillis(), java.util.TimeZone.getDefault())
        jf.trash(item.path, System.currentTimeMillis())
        return made?.let { jf.index.get(it) }
    }

    /**
     * A folder file that is this drawing, moved or renamed by the person: same drawing id inside. Never a file another
     * drawing in the list already keeps its copy in, and never by the id every drawing once shared (audit 2026-10-18 P1:
     * that adoption overwrote another drawing's folder copy).
     */
    private fun ownFileInFolder(jf: JoyFolder, dir: File, file: String, id: String?): String? {
        val claimed = synchronized(lock) {
            val entries = readIndex(dir).optJSONObject("drawings") ?: JSONObject()
            entries.keys().asSequence().filter { it != file }
                .mapNotNull { k -> entries.optJSONObject(k)?.optString("folderPath", "")?.ifEmpty { null } }.toHashSet()
        }
        jf.index.scan(jf.fs)
        return FolderAdoption.pick(id, jf.index.items().asSequence().map { it.path }
            .filter { FileKind.of(Placement.nameOf(it)) == FileKind.DRAWING }, claimed) { docIdIn(jf, it) }
    }

    /**
     * Give a folder copy to every listed drawing that has a working copy but no place in the folder: one not saved since
     * the library arrived on 2026-10-14 never reached [mirrorFile], and an uninstall would lose it (found on the Note 9,
     * 2026-10-31: "My drawing"). Its own file, if the person's folder already has it, is remembered and left as it is;
     * otherwise it gets a new file under a free name. One that fails doesn't stop the others; the next sync tries again.
     */
    internal fun backfillFolderCopies(context: Context, jf: JoyFolder, dir: File, told: Copying? = null): Copied {
        val placed = HashMap<String, String>()
        val behind = ArrayList<String>()
        val missing = synchronized(lock) {
            val entries = readIndex(dir).optJSONObject("drawings") ?: JSONObject()
            for (k in entries.keys()) {
                entries.getJSONObject(k).optString("folderPath", "").takeIf { it.isNotEmpty() && File(dir, k).isFile }
                    ?.let { placed[k] = it; if (copyBehind(entries.getJSONObject(k), File(dir, k))) behind.add(k) }
            }
            entries.keys().asSequence().filter { k ->
                entries.getJSONObject(k).optString("folderPath", "").isEmpty() && File(dir, k).isFile
            }.toList()
        }
        var without = 0
        var full = false
        for ((n, file) in missing.withIndex()) {
            if (full) { without++; continue }
            told?.step(n + 1, missing.size)
            try {
                val own = ownFileInFolder(jf, dir, file, zipDocId(FileInputStream(File(dir, file))))
                if (own != null) { setFolderPath(dir, file, own); nameRecoveredAfter(dir, file, own) }
                else mirrorFile(context, jf, dir, file, null)
            } catch (e: Throwable) {
                without++
                full = noRoom(jf, e)
                Log.w(TAG, "folder copy of $file not made; the next sync tries again", e)
            }
        }
        // A drawing whose remembered place is not in the folder: the person chose another Joy Creator folder, or
        // removed the copy by hand. It used to get a copy again only when it was next saved, so after a change of
        // folder every drawing not touched since was missing from the new one (work-loss audit 2026-11-10).
        // Also a copy that is there but older than its working copy ([copyBehind], FILE-b).
        // One listing per folder, not one per drawing.
        val names = HashMap<String, Set<String>?>()
        // FOLDER-delete: one that was in its place in this very folder and is gone was deleted there, or is just being replaced by
        // the sync tool. It is not written again here; [cc.joycreator.foldergone.GonePass] sees what became of it.
        val seenHere = if (placed.isEmpty()) emptySet<String>() else cc.joycreator.foldergone.android.GoneHome.notes(context).run {
            first(jf, goneShelf(context, dir))
            here(jf, GONE_KIND)
        }
        val again = placed.filter { (file, rel) ->
            val parent = Placement.parentOf(rel)
            val there = names.getOrPut(parent) {
                try { jf.fs.list(parent).mapTo(HashSet()) { it.name } } catch (e: Exception) { null }
            }
            if (there == null) { without++; return@filter false }   // that folder can't be listed right now: say nothing about its drawings
            file in behind || Placement.nameOf(rel) !in there && file !in seenHere
        }.keys
        for ((n, file) in again.withIndex()) {
            if (full) { without++; continue }
            told?.step(missing.size + n + 1, missing.size + again.size)
            try { mirrorFile(context, jf, dir, file, null, look = true) }
            catch (e: Throwable) { without++; full = noRoom(jf, e); Log.w(TAG, "folder copy of $file not remade; the next sync tries again", e) }
        }
        return Copied(without, full)
    }

    private fun noRoom(jf: JoyFolder, e: Throwable): Boolean {
        val disk = jf.fs.diskPath() ?: return com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e)
        return com.fadcam.joyfolder.SpaceErrors.isOutOfSpace(e, File(disk))
    }

    /** FOLDER-delete: the list as [cc.joycreator.foldergone.GonePass] sees it. Null when this phone has no drawing folder. */
    @JvmStatic
    fun goneShelf(context: Context): Shelf? = dir(context)?.let { goneShelf(context.applicationContext, it) }

    internal fun goneShelf(context: Context, dir: File): Shelf = object : Shelf {
        private fun entry(key: String): JSONObject? = synchronized(lock) { readIndex(dir).optJSONObject("drawings")?.optJSONObject(key) }

        override fun kind() = GONE_KIND

        override fun things(jf: JoyFolder): List<Shelf.Thing> = synchronized(lock) {
            val entries = readIndex(dir).optJSONObject("drawings") ?: JSONObject()
            entries.keys().asSequence().filter { File(dir, it).isFile }.map { k ->
                val e = entries.getJSONObject(k)
                // The once-shared id says nothing about which drawing a file is: those are known by their contents.
                Shelf.Thing(k, e.optString("docId").takeIf { it.isNotEmpty() && FolderAdoption.identifies(it) },
                    placeHere(jf, e))
            }.toList()
        }

        /** Where its copy is in this very folder: the place kept with it is the one in the folder it was last copied to. */
        private fun placeHere(jf: JoyFolder, e: JSONObject): String? {
            val seen = Seen.fromJson(e.optString(SEEN, ""))
            val here = if (seen != null) seen.isAbout(jf) else jf.name.isNotEmpty() && jf.name == jf.nameless
            return if (here) e.optString("folderPath").ifEmpty { null } else seen?.here(jf)?.place
        }

        override fun holds(path: String) = FileKind.of(Placement.nameOf(path)) == FileKind.DRAWING

        override fun idIn(jf: JoyFolder, path: String): String? = docIdIn(jf, path)

        override fun saysIn(jf: JoyFolder, path: String): String? = try {
            jf.fs.open(path).use { SharedCopy.hashOf(it, null) }
        } catch (e: Exception) { null }

        override fun inStep(jf: JoyFolder, t: Shelf.Thing, item: com.fadcam.joyfolder.FolderIndex.Item): Shelf.Step? {
            val e = entry(t.key) ?: return null
            val seen = Seen.fromJson(e.optString(SEEN, ""))?.here(jf) ?: return null
            // The note is of the very save the working file is ([COPY_OF]), so nothing needs to be read.
            if (!seen.isAt(item.path, item.size, item.modified) || !e.has(COPY_OF) || copyBehind(e, File(dir, t.key))) return null
            return Shelf.Step(seen.hash, seen.hash)
        }

        override fun copiedAt(jf: JoyFolder, t: Shelf.Thing): Long =
            Seen.fromJson(entry(t.key)?.optString(SEEN, "") ?: "")?.here(jf)?.takeIf { it.place == t.place }?.modified ?: -1L

        override fun changedSinceCopy(jf: JoyFolder, t: Shelf.Thing): Boolean {
            val copy = Seen.fromJson(entry(t.key)?.optString(SEEN, "") ?: "")?.here(jf)?.hash ?: return false
            return says(t) != copy
        }

        /** Only a drawing that was copied since its last save, and still says what the copy said. */
        override fun before(jf: JoyFolder, t: Shelf.Thing): Shelf.Before? {
            val e = entry(t.key) ?: return null
            val seen = Seen.fromJson(e.optString(SEEN, ""))?.here(jf) ?: return null
            if (seen.place != t.place || !e.has(COPY_OF) || copyBehind(e, File(dir, t.key)) || says(t) != seen.hash) return null
            return Shelf.Before(t, seen.place, seen.hash, seen.hash, seen.size, seen.modified, emptyList())
        }

        override fun says(t: Shelf.Thing): String? = try {
            FileInputStream(File(dir, t.key)).use { SharedCopy.hashOf(it, null) }
        } catch (e: Exception) { null }

        override fun busy(t: Shelf.Thing) = isHeld(t.key)

        override fun moved(jf: JoyFolder, t: Shelf.Thing, path: String): String {
            setFolderPath(dir, t.key, path)
            return t.key
        }

        override fun trash(jf: JoyFolder, t: Shelf.Thing, from: String, now: Long): String {
            val working = File(dir, t.key)
            if (!isWhole(working)) throw java.io.IOException("a drawing is not whole")
            try {
                PutAwayVersions.toFolder(jf, from, working)   // they go into the Trash with it
                return FileInputStream(working).use { jf.trashCopyFrom(from, it, says(t), now) }
            } catch (e: Exception) {
                PutAwayVersions.fromFolder(jf, from, working)   // it stays: Joy Brush has them again
                throw e
            }
        }

        override fun takeOut(jf: JoyFolder, t: Shelf.Thing, says: String, trashName: String) {
            val working = File(dir, t.key)
            val time = working.lastModified()
            if (isHeld(t.key) || says(t) != says) throw java.io.IOException("a drawing has changed")
            // One whose drawing was in the Trash already has its versions here still: they are kept in the folder for it.
            t.place?.let { PutAwayVersions.toFolder(jf, it, working) }
            val id = zipDocId(FileInputStream(working))
            // Taking them there takes seconds: a screen may have opened the drawing meanwhile. Then it stays, and has them again.
            var said: String? = null
            if (!swapUnlessOpen(t.key) { working.lastModified() == time && run { said = offTheList(dir, t.key, id); said == null } }) {
                t.place?.let { PutAwayVersions.fromFolder(jf, it, working) }
                throw java.io.IOException(said ?: "a drawing was opened")
            }
            cc.joycreator.joybrush.android.timelapse.TimeLapses.trashed(context, id, t.key, trashName, System.currentTimeMillis())
        }

        override fun putBack(jf: JoyFolder, t: Shelf.Thing) {
            mirrorFile(context, jf, dir, t.key, null)
        }
    }

    /** What the drawings are called in the notes of what was seen in the folder. */
    private const val GONE_KIND = "drawing"

    /** A drawing put back on the list without its name ([adoptUnlisted]) takes the name of its copy in the folder. */
    private fun nameRecoveredAfter(dir: File, file: String, rel: String) = synchronized(lock) {
        val index = readIndex(dir)
        val e = index.optJSONObject("drawings")?.optJSONObject(file) ?: return@synchronized
        if (!e.optBoolean("recovered", false)) return@synchronized
        val name = FileKind.baseOf(Placement.nameOf(rel))
        if (name.isNotBlank()) e.put("name", name)
        e.remove("recovered")
        writeIndex(dir, index)
    }

    /**
     * Give every drawing its own folder file again. A list made by a build before the 2026-10-18 audit can hold two
     * drawings with one folder path (found on the Note 9, 2026-10-31), and each save then wrote over the other's copy.
     * The file is overwritten by nobody here: the drawing really inside it keeps it, under its own name, and the others
     * get new files from their working copies. If none is really inside it, it stays where it is for [syncFromFolder].
     */
    internal fun separateSharedCopies(context: Context, jf: JoyFolder, dir: File) {
        val paths = HashMap<String, String>()
        val ids = HashMap<String, String>()
        synchronized(lock) {
            val entries = readIndex(dir).optJSONObject("drawings") ?: JSONObject()
            for (k in entries.keys()) {
                val e = entries.getJSONObject(k)
                e.optString("folderPath", "").takeIf { it.isNotEmpty() }?.let { paths[k] = it }
                e.optString("docId", "").takeIf { it.isNotEmpty() }?.let { ids[k] = it }
            }
        }
        for ((rel, drawings) in FolderAdoption.shared(paths)) {
            Log.w(TAG, "${drawings.size} drawings share $rel; separating them")
            val owner = FolderAdoption.owner(drawings, docIdIn(jf, rel), ids::get)
            val others = drawings.filter { it != owner }
            others.forEach { clearFolderPath(dir, it) }
            if (owner != null) {
                val wanted = readableName(dir, owner) + ".joybrush"
                if (Placement.nameOf(rel) != wanted) {
                    val free = jf.freeName(Placement.parentOf(rel), wanted)
                    try {
                        if (jf.fs.rename(rel, free)) {
                            val now = Placement.join(Placement.parentOf(rel), free)
                            setFolderPath(dir, owner, now)
                            Versions.follow(jf, rel, now)
                        }
                    }
                    catch (e: Exception) { Log.w(TAG, "$rel not renamed; it stays this drawing's copy", e) }
                }
            }
            for (other in others) {
                // Left with no folder path, [backfillFolderCopies] tries again on every sync.
                try { mirrorFile(context, jf, dir, other, ids[other]) }
                catch (e: Exception) { Log.w(TAG, "folder copy of $other not made; the next sync tries again", e) }
            }
        }
    }

    private fun readableName(dir: File, file: String): String = synchronized(lock) {
        ReadableNames.sanitize(readIndex(dir).optJSONObject("drawings")?.optJSONObject(file)?.optString("name", "Drawing") ?: "Drawing")
    }

    private fun setFolderPath(dir: File, file: String, rel: String, copyOf: Long? = null) = synchronized(lock) {
        val index = readIndex(dir)
        index.optJSONObject("drawings")?.optJSONObject(file)?.let { e ->
            e.put("folderPath", rel)
            if (copyOf != null) e.put(COPY_OF, copyOf)
        }
        writeIndex(dir, index)
    }

    /**
     * The list entry's note of which save of the working copy (its file time) the folder copy was made from. Autosaves
     * copy at most once a minute, a copy can fail, and Android can close the app before a copy runs: the working copy
     * is app-private (an uninstall takes it), so a folder copy left behind is caught up at the next sync (FILE-b).
     */
    private const val COPY_OF = "folderCopyOf"

    /** True when [entry]'s folder copy was made from an older save than [working] (never for a copy made before the note existed). */
    internal fun copyBehind(entry: JSONObject, working: File): Boolean =
        entry.has(COPY_OF) && working.isFile && working.lastModified() != entry.optLong(COPY_OF)

    private fun clearFolderPath(dir: File, file: String) = synchronized(lock) {
        val index = readIndex(dir)
        index.optJSONObject("drawings")?.optJSONObject(file)?.remove("folderPath")
        writeIndex(dir, index)
    }

    /** The drawing id inside a `.joybrush` in the folder (its document.json's first "id"), or null. */
    private fun docIdIn(jf: JoyFolder, rel: String): String? = try {
        zipDocId(jf.fs.open(rel))
    } catch (e: Exception) {
        null
    }

    private fun zipDocId(input: InputStream): String? = try {
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            var found: String? = null
            while (entry != null && found == null) {
                if (entry.name == "document.json") {
                    val head = ByteArray(4096)
                    val n = zip.read(head)
                    if (n > 0) found = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"").find(String(head, 0, n, Charsets.UTF_8))?.groupValues?.get(1)
                }
                entry = zip.nextEntry
            }
            found
        }
    } catch (e: Exception) {
        null
    }

    /**
     * JBX-15: the paper as the screen and the PNG export show it (its look, surface and tint, through the same
     * [cc.joycreator.joybrush.androidkit.io.PaperResources] the export uses), so a kraft or textured drawing's picture
     * in the list is not plain white. Null for a flat paper (the plain colour is drawn, exactly as before) or a paper
     * whose loading fails outright (the plain colour again: a thumbnail never fails over its paper). A look whose
     * picture is missing comes back from PaperResources as its flat base and tint, as the export does.
     */
    internal fun paperLookOf(p: cc.joycreator.joybrush.core.doc.Paper): ((RectPx) -> ByteArray)? {
        if (p.screenTransparent || (p.lookId == null && p.textureId == null && p.tint == null)) return null
        return try {
            cc.joycreator.joybrush.androidkit.io.PaperResources.load(p)::render
        } catch (e: Exception) {
            Log.w(TAG, "thumbnail paper look unavailable", e); null
        }
    }

    /**
     * A small picture of the active board over its paper (its look and tint since JBX-15, [paperLookOf]). Renders only the rows the picture samples, one row at
     * a time, so a big board costs a few megabytes, never the full-size composite. Layers this renderer can't draw
     * (vector, animated) are left out rather than failing the whole picture. A drawing with editable lines is drawn as the
     * screen shows it ([ExportPicture.asShown], as every export is): handed its line storage, the renderer refused it, and
     * the Library kept a blank or old picture (second code review E8; the Note 9's log, 2026-10-31).
     */
    /** [thumbnailOf] the drawing as [file] holds it, its tiles read from the file as the picture needs them. */
    internal fun thumbnailOfFile(file: File, view: RectPx? = null): Bitmap? {
        val contents = cc.joycreator.joybrush.androidkit.io.JbArchive.openDeferringMedia(file)
        try { return thumbnailOf(contents, view) } finally { (contents.tiles as? java.io.Closeable)?.close(); (contents.mediaTiles as? java.io.Closeable)?.close() }
    }

    internal fun thumbnailOf(saved: JbContents, view: RectPx? = null): Bitmap? =
        pictureOf(saved, 1, view) { w, h -> min(1f, THUMB_SIDE / max(w, h).toFloat()) }

    /** HERO-1: the lobby hero's still's name beside a drawing's thumbnail ("a.joybrush" -> "a.joybrush.hero.jpg"). */
    @JvmStatic
    fun heroStillName(drawingFile: String): String = "$drawingFile.hero.jpg"

    /**
     * The lobby hero card's size in pixels, as the lobby last laid it out (`ui/lobby/hero/HeroPrefs`, preferences
     * "lobby_hero", keys "card_w" / "card_h"); a phone card's size before the lobby has been seen.
     */
    private fun heroCard(context: Context): IntArray {
        val p = context.getSharedPreferences("lobby_hero", Context.MODE_PRIVATE)
        val w = p.getInt("card_w", 0)
        val h = p.getInt("card_h", 0)
        return if (w > 0 && h > 0) intArrayOf(min(w, 1600), min(h, 1600)) else intArrayOf(1080, 608)
    }

    /**
     * HERO-1: the drawing as big as it needs to be to cover a [cardW] x [cardH] card (never bigger than the drawing),
     * each pixel the average of four samples when it is shrunk to under half, so fine strokes and paper grain come out
     * smooth instead of sparkling.
     */
    internal fun heroStillOf(saved: JbContents, cardW: Int, cardH: Int, view: RectPx? = null): Bitmap? =
        pictureOf(saved, 0, view) { w, h -> min(1f, max(cardW / w.toFloat(), cardH / h.toFloat())) }

    internal fun heroStillOfFile(file: File, cardW: Int, cardH: Int, view: RectPx? = null): Bitmap? {
        val contents = cc.joycreator.joybrush.androidkit.io.JbArchive.openDeferringMedia(file)
        try { return heroStillOf(contents, cardW, cardH, view) } finally { (contents.tiles as? java.io.Closeable)?.close(); (contents.mediaTiles as? java.io.Closeable)?.close() }
    }

    /**
     * The board (the part of it [ThumbFrame] picks from [view]) as a picture over its paper at the scale [scaleOf] gives
     * for that part's size, with [samples] x [samples] samples a pixel (0: two when it is shrunk to under half, else one).
     */
    private fun pictureOf(saved: JbContents, samples: Int, view: RectPx?, scaleOf: (Int, Int) -> Float): Bitmap? {
        val contents = cc.joycreator.joybrush.androidkit.io.ExportPicture.asShown(saved)
        val full = contents.doc
        val doc = full.copy(layers = full.layers.filter { it.kind.hasPixels && it.animatedIn == null })
        val board = doc.boards.firstOrNull { it.id == doc.activeBoardId } ?: doc.boards.firstOrNull() ?: return null
        if (board.rect.w <= 0 || board.rect.h <= 0) return null
        // L4 §3b: the part of the board the person last looked at, unless it is mostly empty paper ([ThumbFrame]).
        val r = ThumbFrame.pick(board.rect, view) { inkShare(doc, contents, it) }
        val scale = scaleOf(r.w, r.h)
        val ss = if (samples > 0) samples else if (scale < 0.5f) 2 else 1
        val tw = max(1, (r.w * scale).roundToInt())
        val th = max(1, (r.h * scale).roundToInt())
        val paper = full.paper.color.takeIf { Regex("^#[0-9a-fA-F]{6}$").matches(it) } ?: "#FFFFFF"
        val look = paperLookOf(full.paper)
        // The rows go down the picture: a tile still in its file (thumbnailOfFile) is read once, not once a row.
        val source = RowTiles(contents.tiles)
        val out = IntArray(tw * th)
        if (ss == 1) {
            for (oy in 0 until th) {
                val sy = min(r.h - 1, ((oy + 0.5f) / scale).toInt())
                val row = RegionRenderer.render(doc, source, RectPx(r.x, r.y + sy, r.w, 1), null,
                    if (look != null) null else paper, look)
                for (ox in 0 until tw) {
                    val sx = min(r.w - 1, ((ox + 0.5f) / scale).toInt())
                    val i = sx * 4
                    out[oy * tw + ox] = ((row[i + 3].toInt() and 0xFF) shl 24) or ((row[i].toInt() and 0xFF) shl 16) or
                        ((row[i + 1].toInt() and 0xFF) shl 8) or (row[i + 2].toInt() and 0xFF)
                }
            }
        } else {
            // HERO-1: ss x ss samples a pixel, averaged (the lobby hero's still; the thumbnail keeps one)
            val acc = IntArray(tw * 4)
            val n = ss * ss
            for (oy in 0 until th) {
                java.util.Arrays.fill(acc, 0)
                for (j in 0 until ss) {
                    val sy = min(r.h - 1, ((oy + (j + 0.5f) / ss) / scale).toInt())
                    val row = RegionRenderer.render(doc, source, RectPx(r.x, r.y + sy, r.w, 1), null,
                        if (look != null) null else paper, look)
                    for (ox in 0 until tw) {
                        val a = ox * 4
                        for (k in 0 until ss) {
                            val sx = min(r.w - 1, ((ox + (k + 0.5f) / ss) / scale).toInt())
                            val i = sx * 4
                            acc[a] += row[i].toInt() and 0xFF
                            acc[a + 1] += row[i + 1].toInt() and 0xFF
                            acc[a + 2] += row[i + 2].toInt() and 0xFF
                            acc[a + 3] += row[i + 3].toInt() and 0xFF
                        }
                    }
                }
                for (ox in 0 until tw) {
                    val a = ox * 4
                    out[oy * tw + ox] = ((acc[a + 3] / n) shl 24) or ((acc[a] / n) shl 16) or
                        ((acc[a + 1] / n) shl 8) or (acc[a + 2] / n)
                }
            }
        }
        return Bitmap.createBitmap(out, tw, th, Bitmap.Config.ARGB_8888)
    }

    /** The last view as the drawings list keeps it: `[x, y, w, h]` in drawing pixels. */
    internal fun viewJson(r: RectPx) = org.json.JSONArray().put(r.x).put(r.y).put(r.w).put(r.h)

    /** FILE-a: the list key of a chosen cover ("Use this view as the Library picture"), the same `[x, y, w, h]` as "view". */
    internal const val COVER = "cover"

    /**
     * FILE-a ("use this view as the cover", brief §0 3b): the Library picture of [file] is [view] from now on, whatever the
     * person looks at later; null takes the cover off and the picture follows the last view again. The picture itself is
     * made at the next save (leaving the drawing always is one). False when [file] is not on the list or the list could not
     * be written. Not on the main thread.
     */
    @JvmStatic
    fun setCover(context: Context, file: String, view: RectPx?): Boolean {
        val dir = dir(context) ?: return false
        synchronized(lock) {
            val index = readIndex(dir)
            val e = index.optJSONObject("drawings")?.optJSONObject(file) ?: return false
            e.remove(FRESH)
            if (view != null && view.w > 0 && view.h > 0) e.put(COVER, viewJson(view)) else e.remove(COVER)
            return try { writeIndex(dir, index); true } catch (ex: Exception) { Log.w(TAG, "cover not kept: the list could not be saved", ex); false }
        }
    }

    /**
     * The part of the drawing its Library picture frames: the cover the person chose (FILE-a), else this save's [view],
     * else the last view kept on the list (L4 §3b). Null: the whole board.
     */
    internal fun pictureView(entry: JSONObject?, view: RectPx?): RectPx? = viewOf(entry, COVER) ?: view ?: viewOf(entry)

    /** True when [file] has a cover the person chose ([setCover]). */
    @JvmStatic
    fun hasCover(context: Context, file: String): Boolean {
        val dir = dir(context) ?: return false
        return synchronized(lock) { viewOf(readIndex(dir).optJSONObject("drawings")?.optJSONObject(file), COVER) != null }
    }

    /** [viewJson] read back from a list entry; null when there is none or it is not four whole numbers with a size. */
    internal fun viewOf(entry: JSONObject?, key: String = "view"): RectPx? {
        val a = entry?.optJSONArray(key) ?: return null
        if (a.length() != 4) return null
        val r = RectPx(a.optInt(0), a.optInt(1), a.optInt(2), a.optInt(3))
        return r.takeIf { it.w > 0 && it.h > 0 }
    }

    /** Rows of [r] sampled for [inkShare]: enough to see a drawing, few enough to cost nothing beside the picture. */
    private const val INK_ROWS = 24

    /** The share of [r]'s pixels that hold paint (drawn without paper), from [INK_ROWS] rows across it, every 4th pixel. */
    private fun inkShare(doc: cc.joycreator.joybrush.core.doc.JbDocument, contents: JbContents, r: RectPx): Float {
        val source = RowTiles(contents.tiles)   // read once here too, not once a sampled row
        val rows = min(INK_ROWS, r.h)
        var seen = 0
        var inked = 0
        for (k in 0 until rows) {
            val y = r.y + ((k + 0.5f) * r.h / rows).toInt()
            val row = try { RegionRenderer.render(doc, source, RectPx(r.x, y, r.w, 1), null, null, null) } catch (e: Exception) { return 1f }
            var i = 3
            while (i < row.size) { seen++; if ((row[i].toInt() and 0xFF) > 8) inked++; i += 16 }
        }
        return if (seen == 0) 0f else inked.toFloat() / seen
    }

    /**
     * The list of drawings. It is one small file, and every drawing's name and place hang on it, so it is read with
     * a fall-back and repaired from the drawings themselves (work-loss audit 2026-11-10). Before: an unreadable
     * library.json was read as an empty list, and the next write (every time Joy Brush opens) saved that. Every
     * drawing vanished from the list while its file sat untouched in the same folder.
     *
     * Order: the file; its backup (the list as it was one write ago); nothing. Then every `.joybrush` file in the
     * folder that the list does not know is put back on it ([adoptUnlisted]): the files are the truth, the list is
     * only how they are named and found. Call with [lock] held.
     */
    private fun readIndex(dir: File): JSONObject {
        val index = IndexFile.read(File(dir, INDEX)) { which, e -> Log.w(TAG, "$which unreadable", e) }
        adoptUnlisted(dir, index)
        return index
    }

    /**
     * Drawings whose files are here but whose line in the list is gone. Named "Recovered drawing N" (the real name
     * went with the list); [backfillFolderCopies] gives one its real name back when its copy in the person's folder
     * is found. A file is told from a stray by being a readable drawing archive: its id is read and kept, so the
     * folder sync does not bring the same drawing in a second time.
     */
    private fun adoptUnlisted(dir: File, index: JSONObject) {
        val entries = index.optJSONObject("drawings") ?: JSONObject()
        val listed = HashSet<String>()
        for (k in entries.keys()) listed.add(k)
        val strays = IndexFile.unlisted(dir.list(), listed, LEGACY_FILE)
        if (strays.isEmpty()) return
        val taken = HashSet<String>()
        for (k in entries.keys()) taken.add(entries.getJSONObject(k).optString("name").lowercase())
        var n = 1
        var adopted = 0
        for (file in strays) {
            val f = File(dir, file)
            val id = try { zipDocId(FileInputStream(f)) } catch (e: Exception) { null } ?: continue
            while ("recovered drawing $n" in taken) n++
            taken.add("recovered drawing $n")
            entries.put(file, JSONObject().put("name", "Recovered drawing $n").put("created", f.lastModified())
                .put("docId", id).put("recovered", true))
            adopted++
        }
        if (adopted == 0) return
        index.put("drawings", entries)
        Log.w(TAG, "$adopted drawing(s) were in the folder but not on the list; put back on it")
        try { writeIndex(dir, index) } catch (e: Exception) { Log.w(TAG, "the repaired list could not be saved yet", e) }
    }

    private fun writeIndex(dir: File, index: JSONObject) = IndexFile.write(File(dir, INDEX), index.toString(2))
}
