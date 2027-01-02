package cc.joycreator.joybrush.android.timelapse

import android.content.Context
import cc.joycreator.joybrush.android.library.FolderAdoption
import java.io.File

/**
 * JB-TIMELAPSE: where the time-lapses lie: one folder for each drawing in the app's private storage that is in no backup, by the
 * id inside the drawing. So it stays with it over a new name or a move, and is not in the drawing's file, the Joy Creator folder or
 * on another device. A drawing in the Trash leaves a note of its name there: put back, it finds its time-lapse again; cleared for
 * good, the time-lapse goes with it.
 */
object TimeLapses {
    private const val ROOT = "joybrush-timelapse"
    private const val TRASHED = "trashed"
    private const val KEEP_MS = 30L * 24 * 60 * 60 * 1000

    internal fun root(context: Context) = File(context.applicationContext.noBackupFilesDir, ROOT)

    /** The folder of the drawing with the id [docId] in the working file [file]. Old drawings all had one id: those go by their file. */
    fun of(context: Context, docId: String?, file: String): File = File(root(context),
        if (docId != null && FolderAdoption.identifies(docId)) "id-" + plain(docId) else "file-" + plain(file))

    fun board(drawing: File, boardId: String?): File = File(drawing, if (boardId == null) "page" else "board-" + plain(boardId))

    private fun plain(s: String): String = s.replace(Regex("[^A-Za-z0-9-]"), { "_%x".format(java.util.Locale.ROOT, it.value[0].code) }).take(120)

    /** The drawing went to the Trash, where it is called [trashName]; null: it is nowhere any more. */
    fun trashed(context: Context, docId: String?, file: String, trashName: String?, now: Long) {
        val d = of(context, docId, file)
        if (!d.isDirectory) return
        if (trashName == null || d.name.startsWith("file-")) { d.deleteRecursively(); return }   // such a one is not known again
        try { File(d, TRASHED).writeText("$now\n$trashName") } catch (_: java.io.IOException) { d.deleteRecursively() }
    }

    /** It is open: whatever it came back from. */
    fun opened(drawing: File) { File(drawing, TRASHED).delete() }

    /** These were cleared from the Trash for good. */
    @JvmStatic fun cleared(context: Context, trashNames: Collection<String>) = sweep(root(context)) { _, name -> name in trashNames }

    /** What has lain in the Trash for 30 days. */
    fun tidy(context: Context, now: Long) = sweep(root(context)) { at, _ -> now - at > KEEP_MS }

    internal fun sweep(root: File, goes: (Long, String) -> Boolean) {
        for (d in root.listFiles() ?: return) {
            val note = File(d, TRASHED)
            val said = try { if (note.isFile) note.readText().split('\n', limit = 2) else continue } catch (_: java.io.IOException) { continue }
            if (goes(said[0].toLongOrNull() ?: 0L, said.getOrElse(1) { "" })) d.deleteRecursively()
        }
    }
}
