package cc.joycreator.joybrush.android.library

import android.content.Context
import cc.joycreator.joybrush.androidkit.io.ArchivePlain
import cc.joycreator.joybrush.androidkit.io.ExportPicture
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.JbArchiveException
import cc.joycreator.joybrush.androidkit.io.JbArchiveNewer
import cc.joycreator.joybrush.androidkit.io.PsdExport
import java.io.Closeable
import java.io.File
import java.io.IOException

/**
 * A saved drawing's layers as a layered file, with no drawing screen open: Avatar Studio makes a character of it (each layer a
 * part, by its name). The same writer as Export > Photoshop.
 */
object DrawingLayers {
    /** Writes the drawing [file] (its working copy's name, [DrawingLibrary.Drawing.file]) to [out]. Not on the main thread. */
    @JvmStatic
    @Throws(IOException::class)
    fun write(context: Context, file: String, out: File) {
        val saved = DrawingLibrary.dir(context)?.let { File(it, file) }
        if (saved == null || !saved.isFile) throw IOException("That drawing has nothing in it yet, or it isn't saved yet.")
        // The callers are Java and expect an IOException; the archive's own kind went past them.
        val contents = try { JbArchive.openDeferringMedia(saved) }
            catch (e: JbArchiveNewer) { throw IOException(ArchivePlain.NEWER, e) }
            catch (e: JbArchiveException) { throw IOException(e.message, e) }
        try {
            val shown = ExportPicture.asShown(contents)
            out.outputStream().buffered().use {
                PsdExport.write(it, shown, "", null, false, region = ExportPicture.wholeDrawing(shown), spoolDir = out.parentFile)
            }
        } catch (e: Throwable) {
            out.delete()
            throw e
        } finally {
            (contents.tiles as? Closeable)?.close()
            (contents.mediaTiles as? Closeable)?.close()
        }
    }
}
