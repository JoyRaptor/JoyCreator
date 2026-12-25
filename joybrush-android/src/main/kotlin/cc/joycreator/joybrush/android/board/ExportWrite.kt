package cc.joycreator.joybrush.android.board

import cc.joycreator.joybrush.androidkit.io.JbArchiveException
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Writing a finished export to the place the person chose, and PROVING it got there
 * (EXPORT-FORMATS audit 11-24). Android's file picker hands back a place that can only be written
 * in place, so a write that dies part-way would leave a cut-off file under the person's chosen
 * name while the app said "Picture exported". Here the length that reached the disk is read back;
 * if it is not the whole picture, the cut-off file is removed (where the folder allows it) and the
 * person is told in plain words, so a short file never sits there looking like a good one.
 *
 * Pure Kotlin over three small functions so the test can play every way it goes wrong.
 */
object ExportWrite {

    /**
     * @param open opens the chosen place for writing (null when it cannot be opened)
     * @param writtenSize the size the place now holds, or null when the folder cannot say
     * @param remove removes the file at the chosen place; true when it went
     * @throws JbArchiveException with a sentence for the person when the file did not arrive whole
     */
    /**
     * What the person may already have at the chosen place: [read] opens it, [spare] is a file of the app's own that
     * holds it until the new one is proven whole, and [kept] is told once it does (so it can be put back after the app
     * is killed part-way).
     */
    class Before(val read: () -> InputStream?, val spare: File, val kept: (File) -> Unit = {})

    fun write(bytes: ByteArray, open: () -> OutputStream?, writtenSize: () -> Long?, remove: () -> Boolean, before: Before? = null) =
        copy(bytes.size.toLong(), { it.write(bytes) }, open, writtenSize, remove)

    /** The same for a finished file too big to hold in memory (a layered Photoshop or OpenRaster file). */
    fun write(finished: File, open: () -> OutputStream?, writtenSize: () -> Long?, remove: () -> Boolean) =
        copy(finished.length(), { out -> finished.inputStream().use { it.copyTo(out, 1 shl 16) } }, open, writtenSize, remove)

    private fun copy(length: Long, send: (OutputStream) -> Unit, open: () -> OutputStream?, writtenSize: () -> Long?,
        remove: () -> Boolean) {
        val out = open() ?: throw JbArchiveException("the export destination could not be opened")
        try {
            out.use(send)
        } catch (e: Exception) {
            val gone = runCatching(remove).getOrDefault(false)
            throw JbArchiveException(cutOff(gone, e.message))
        }
        val size = runCatching(writtenSize).getOrNull()
        if (size != null && size != length) {
            val gone = runCatching(remove).getOrDefault(false)
            throw JbArchiveException(cutOff(gone, "$size of $length bytes arrived"))
        }
    }

    /**
     * Makes the picture with [encode]. Android's save screen has already made an empty file under the chosen name by
     * then, so when making the picture is refused (a blank drawing has nothing to export) that empty file is removed
     * with [remove] before the refusal goes on to the person, unchanged (Note 9, 12-05: a 0-byte .psd sat in Downloads).
     */
    fun prepare(encode: () -> ByteArray, remove: () -> Boolean): ByteArray = orRemove(remove, encode)

    /**
     * Runs [work]; when it is refused or fails, the file the save screen made is removed with [remove] and the refusal
     * goes on unchanged. Board exports (a board, a frame, a GIF) go through here too (EXP 12-16: a refused board export
     * left the save screen's empty file, as the whole-drawing export did before 12-05).
     */
    fun <T> orRemove(remove: () -> Boolean, work: () -> T): T =
        try {
            work()
        } catch (e: Throwable) {
            runCatching(remove)
            throw e
        }

    private fun cutOff(gone: Boolean, why: String?): String =
        (if (gone) "the file did not arrive whole, so it was removed rather than left cut off"
        else "the file did not arrive whole and could not be removed; delete it and export again") +
            (if (why.isNullOrBlank()) "." else ". $why")
}
