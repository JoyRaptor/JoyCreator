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
     * is killed part-way). [nothing] is true only when it is certain that no file is there: a new one, with none to keep.
     */
    class Before(val read: () -> InputStream?, val spare: File, val nothing: () -> Boolean = { false }, val kept: (File) -> Unit = {})

    fun write(bytes: ByteArray, open: () -> OutputStream?, writtenSize: () -> Long?, remove: () -> Boolean, before: Before? = null) =
        copy(bytes.size.toLong(), { it.write(bytes) }, open, writtenSize, remove, before)

    /** The same for a finished file too big to hold in memory (a layered Photoshop or OpenRaster file). */
    fun write(finished: File, open: () -> OutputStream?, writtenSize: () -> Long?, remove: () -> Boolean, before: Before? = null) =
        copy(finished.length(), { out -> finished.inputStream().use { it.copyTo(out, 1 shl 16) } }, open, writtenSize, remove, before)

    private fun copy(length: Long, send: (OutputStream) -> Unit, open: () -> OutputStream?, writtenSize: () -> Long?,
        remove: () -> Boolean, before: Before?) {
        val old = before?.takeIf { keepAside(it, writtenSize) }
        fun failed(why: String?): Nothing {
            if (old == null) throw JbArchiveException(cutOff(runCatching(remove).getOrDefault(false), why))
            val back = putBack(old.spare, open, writtenSize)
            if (back) old.spare.delete()
            throw JbArchiveException(
                (if (back) "it couldn't be saved. The file that was there is still as it was"
                else "it couldn't be saved, and the file that was there is cut off. JoyBrush kept a copy and puts it back the next time it opens") +
                    (if (why.isNullOrBlank()) "." else ". $why"))
        }
        val out = open()
        if (out == null) { old?.spare?.delete(); throw JbArchiveException("the export destination could not be opened") }
        try {
            out.use(send)
        } catch (e: Exception) {
            failed(e.message)
        }
        val size = runCatching(writtenSize).getOrNull()
        if (size != null && size != length) failed("$size of $length bytes arrived")
        old?.spare?.delete()
    }

    /** True when something was at the place and is now held in the spare. Nothing may be written over what cannot be kept. */
    private fun keepAside(before: Before, writtenSize: () -> Long?): Boolean {
        if (before.nothing()) return false
        try {
            val had = (before.read() ?: throw java.io.IOException("it could not be read")).use { from ->
                before.spare.parentFile?.mkdirs()
                before.spare.outputStream().use { to -> from.copyTo(to, 1 shl 16).also { to.fd.sync() } }
            }
            if (had == 0L) { before.spare.delete(); return false }
            before.kept(before.spare)
            return true
        } catch (e: Exception) {
            before.spare.delete()
            if (runCatching(writtenSize).getOrNull() == 0L) return false   // the empty file the save screen just made
            throw JbArchiveException("it couldn't be saved: the file that is there could not be kept safe first, so it has not been touched" +
                (e.message?.let { ". $it" } ?: "."))
        }
    }

    /** Writes [spare] back to the place; true when all of it arrived. */
    fun putBack(spare: File, open: () -> OutputStream?, writtenSize: () -> Long?): Boolean = runCatching {
        (open() ?: return false).use { out -> spare.inputStream().use { it.copyTo(out, 1 shl 16) } }
        val size = runCatching(writtenSize).getOrNull()
        size == null || size == spare.length()
    }.getOrDefault(false)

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
