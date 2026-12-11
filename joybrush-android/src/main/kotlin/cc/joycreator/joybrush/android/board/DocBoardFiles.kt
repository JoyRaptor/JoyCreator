package cc.joycreator.joybrush.android.board

import android.content.Context
import com.fadcam.joyfolder.DocText
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.android.JoyFolderHome

/**
 * DOC-1h: the documents a JoyBrush document board can show: the .md and .txt files in the Joy folder (the same list as the
 * Capture prompter's and Studio's), read as text. Every call does folder work: run it on [JoyFolderHome.io], never the main
 * thread. The file is the truth; the board keeps a copy of the words it read last (BoardDoc.text).
 */
object DocBoardFiles {

    /** The words a board shows at most (the document editor's own limit); longer files are cut at a line end. */
    private const val MAX_BYTES = DocText.MAX_EDIT_BYTES

    /** Every document in the Joy folder, A to Z; null when there is no Joy folder yet. [scan] walks the folder first. */
    fun list(context: Context, scan: Boolean): List<String>? {
        val jf = JoyFolderHome.open(context.applicationContext) ?: return null
        if (scan) jf.index.scan(jf.fs)
        val docs = jf.index.items().map { it.path }.filter { DocText.isDoc(it) && !it.startsWith(JoyFolder.HIDDEN) }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
        if (scan) jf.saveIndex()
        return docs
    }

    /** The words of [rel], or null when the file (or the folder) is not there. */
    fun read(context: Context, rel: String): String? {
        if (rel.isBlank()) return null
        val jf = JoyFolderHome.open(context.applicationContext) ?: return null
        val bytes = try { jf.readAll(rel) } catch (e: java.io.IOException) { return null }
        val body = DocText.decode(if (bytes.size > MAX_BYTES) bytes.copyOf(MAX_BYTES) else bytes).body
        return if (bytes.size > MAX_BYTES) body.substring(0, maxOf(0, body.lastIndexOf('\n'))) else body
    }

    /** A new empty document at the top of the folder ("Notes.md", numbered when taken); its path, or null with no folder. */
    fun create(context: Context, name: String = "Notes.md"): String? {
        val jf = JoyFolderHome.open(context.applicationContext) ?: return null
        return DocText.create(jf, "", name, null)
    }

    /** What a board calls its file: the name without folders or the ending. */
    fun title(rel: String): String = rel.substringAfterLast('/').substringBeforeLast('.').ifBlank { "Document" }
}
