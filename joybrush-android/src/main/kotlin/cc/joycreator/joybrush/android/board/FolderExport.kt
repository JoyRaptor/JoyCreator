package cc.joycreator.joybrush.android.board

import android.app.Activity
import android.content.Context
import android.util.Log
import com.fadcam.joyfolder.Placement
import com.fadcam.joyfolder.android.JoyFolderHome
import java.io.File
import java.io.FileInputStream

/**
 * EVD-f / LIB-x1: a JoyBrush export goes straight into the Joy Creator folder (its Exports folder when the person has
 * one), so it shows in the Library at once, with no save screen and no "which app" chooser. The export is written as
 * before, to a file of its own in the cache ([stage]), then filed into the folder ([file]); "Choose where each time"
 * keeps Android's save screen.
 */
object FolderExport {
    private const val TAG = "JoyBrushExport"
    private const val STAGING = "jb-export"

    /**
     * The app's export-finished notice (Watch / Show in Library), set by the app (`ExportNotice`); null shows the plain
     * banner. Called on the main thread with the file's place in the folder.
     */
    @JvmStatic var notice: ((Activity, CharSequence, String) -> Unit)? = null

    /** Whether exports go to the folder: the person's choice, and only while a folder is chosen. */
    fun on(context: Context, chosen: Boolean): Boolean = chosen && JoyFolderHome.isChosen(context)

    /** A fresh file named [title] to write the export into. Old staged exports (a crash mid-way) are cleared first. */
    fun stage(cacheDir: File, title: String): File {
        val root = File(cacheDir, STAGING)
        root.listFiles()?.forEach { if (System.currentTimeMillis() - it.lastModified() > STALE_MS) it.deleteRecursively() }
        val dir = File(root, System.nanoTime().toString()).apply { mkdirs() }
        return File(dir, safe(title))
    }

    /** Whether [file] is one [stage] made. */
    fun isStaged(cacheDir: File, file: File?): Boolean =
        file != null && file.canonicalPath.startsWith(File(cacheDir, STAGING).canonicalPath + File.separator)

    /**
     * Folder thread: the finished [staged] export into the folder under its own name (numbered when taken). Returns
     * its place ("Exports/Cat.png"); throws with a plain reason when the folder can't take it. The staged copy goes only
     * once it is in the folder: one that was refused stays, to be saved somewhere else.
     */
    fun file(context: Context, staged: File): String {
        if (!staged.isFile || staged.length() == 0L) throw IllegalStateException("the export came out empty")
        val jf = JoyFolderHome.open(context) ?: throw IllegalStateException("your Joy Creator folder can't be reached")
        val dir = jf.prepareDir(Placement.What.EXPORT, null, null, null)
        val rel = FileInputStream(staged).use { jf.addFile(dir, staged.name, it, "export") }
        jf.saveIndex()
        Log.i(TAG, "exported into the folder: $rel")
        discard(staged)
        return rel
    }

    /** The staged file and its folder, gone (a failed or refused export). */
    fun discard(staged: File) { staged.parentFile?.deleteRecursively() }

    private fun safe(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), " ").trim().ifEmpty { "JoyBrush export" }

    private const val STALE_MS = 24L * 60 * 60 * 1000
}
