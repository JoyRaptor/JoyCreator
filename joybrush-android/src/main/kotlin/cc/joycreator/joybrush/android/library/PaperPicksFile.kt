package cc.joycreator.joybrush.android.library

import android.util.Log
import cc.joycreator.joybrush.core.paper.PaperFlags
import com.fadcam.joyfolder.FileKind
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.Placement
import java.io.File

/**
 * Paper picks on disk (owner, 12-05): `Supplies/Papers/Paper picks.json` in the Joy Creator folder, hand-editable JSON
 * (one entry per paper: id, plain name, flag, date), so the picks survive a reinstall and can be pulled off the phone.
 * A private copy in the app keeps them while no folder can be reached; the folder's file wins whenever it is there.
 * A folder file that cannot be read is copied aside as "Paper picks (could not read).json" before the next save, never
 * overwritten blind. Folder thread only (JoyFolderHome.io()): SAF calls block.
 */
class PaperPicksFile(private val privateFile: File, private val folder: () -> JoyFolder?) {
    @Volatile var flags: PaperFlags = PaperFlags.EMPTY
        private set
    /** True after [load] found a folder file it could not read and it has not been set aside yet. */
    @Volatile var folderFileUnreadable = false
        private set
    private var unreadableBytes: ByteArray? = null

    fun load(): PaperFlags {
        val fromFolder = folder()?.let { readFolder(it) }
        val read = fromFolder ?: readPrivate() ?: PaperFlags.EMPTY
        flags = read
        return read
    }

    fun save(next: PaperFlags) {
        flags = next
        val text = next.toJson()
        try {
            privateFile.parentFile?.mkdirs()
            val tmp = File(privateFile.path + ".tmp")
            tmp.writeText(text)
            if (!tmp.renameTo(privateFile)) { privateFile.writeText(text); tmp.delete() }
        } catch (t: Throwable) {
            Log.w(TAG, "private copy not written", t)
        }
        val jf = folder() ?: return
        try {
            val dir = jf.prepareDir(Placement.What.SUPPLY, null, null, FileKind.PAPER)
            unreadableBytes?.let { bytes ->
                jf.writeAtomic(Placement.join(dir, jf.freeName(dir, "$BASE (could not read).json")), bytes)
                unreadableBytes = null
                folderFileUnreadable = false
            }
            jf.writeAtomic(Placement.join(dir, FILE), text.encodeToByteArray())
        } catch (t: Throwable) {
            Log.w(TAG, "$FILE not written to the Joy Creator folder", t)
        }
    }

    private fun readFolder(jf: JoyFolder): PaperFlags? = try {
        val dir = Placement.dirFor(Placement.What.SUPPLY, null, null, FileKind.PAPER, jf.roles).dir
        val rel = Placement.join(dir, FILE)
        if (jf.fs.stat(rel) == null) null else {
            val bytes = jf.readAll(rel)
            val parsed = PaperFlags.parseOrNull(bytes.decodeToString())
            if (parsed == null) { unreadableBytes = bytes; folderFileUnreadable = true; Log.w(TAG, "$rel could not be read") }
            parsed
        }
    } catch (t: Throwable) {
        Log.w(TAG, "$FILE could not be read from the Joy Creator folder", t)
        null
    }

    private fun readPrivate(): PaperFlags? = try {
        if (privateFile.isFile) PaperFlags.parseOrNull(privateFile.readText()) else null
    } catch (t: Throwable) {
        null
    }

    companion object {
        private const val TAG = "JoyBrushPaperPicks"
        private const val BASE = "Paper picks"
        /** The file's name inside the folder's Supplies/Papers. */
        const val FILE = "$BASE.json"
    }
}
