package cc.joycreator.joybrush.androidkit.io

import java.io.File
import java.util.UUID

/** Complete safety copies made BEFORE Open replaces the drawing, separate from autosave's backup. */
object DrawingHistory {
    const val KEEP = 8

    fun list(directory: File): List<File> = directory.listFiles()?.filter {
        it.isFile && it.name.endsWith(".joybrush")
    }?.sortedByDescending { it.name } ?: emptyList()

    /** Returns only after the archive has landed. Failed writes never prune previous drawings. */
    fun preserve(directory: File, contents: JbContents): File {
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw JbArchiveException("there is nowhere to keep the previous drawing")
        }
        val file = File(directory, "${System.currentTimeMillis()}-${UUID.randomUUID()}.joybrush")
        JbArchive.save(file, contents)
        // Always retain this copy, even if the clock moved backwards or timestamps tied.
        list(directory).filter { it != file }.drop(KEEP - 1).forEach { it.delete() }
        return file
    }

    /** [from] is the file that opened; [recoveredBackup] when it is not the drawing's own. */
    data class Working(val contents: JbContents, val recoveredBackup: Boolean, val from: File, val fromVersion: Boolean = false)

    /**
     * A interrupted rename may leave only .bak; corrupt main files also get a validated fallback.
     *
     * Catches THROWABLE, not Exception, and that is the whole point of the method. A 28 MB working
     * file on a 512 MB heap exhausts memory inside [open], and OutOfMemoryError is an Error, so
     * `catch (e: Exception)` let it escape: the .bak fallback below was unreachable in exactly the
     * case it exists for, and the error then propagated out of the caller's `catch (e: Exception)`
     * on a background thread and killed the process. Observed on the Note 9 as Joy Brush loading,
     * crashing four times in a row and bouncing the owner to the lobby.
     *
     * Reading the backup instead of dying is the intended behaviour and is now reachable. If BOTH
     * fail we still throw, and the caller reports it in words rather than taking the process with it.
     *
     * JB-newerfile: a file that does not open because a NEWER app saved it is not broken. Then nothing older is opened in its
     * place (the next saves would go over the newer drawing): [JbArchiveNewer], and every file stays as it lies.
     *
     * [open] is a seam so the OOM path is testable: raising a real OutOfMemoryError from the zip
     * reader needs a file large enough to exhaust a real heap, which no unit test should do.
     */
    // The paint state stays in the file until the canvas takes it tile by tile (JbArchive.openDeferringMedia): the
    // working drawing is the one opened most often, and the one whose size ran the heap out.
    fun readWorking(file: File, open: (File) -> JbContents = { JbArchive.openDeferringMedia(it) }): Working? {
        var failure: Throwable? = null
        fun failed(at: File, e: Throwable) {
            if (e is JbArchiveNewer || JbArchive.isNewer(at)) throw if (e is JbArchiveNewer) e else JbArchiveNewer()
            if (failure == null) failure = e
        }
        // A save cut short just before its last move: the newest drawing is still the `.tmp`.
        if (!file.isFile) File(file.path + ".tmp").let { if (JbArchive.isNewer(it)) throw JbArchiveNewer() }
        if (!file.isFile && ArchiveCarrying.finishInterruptedMove) finishInterruptedMove(file, open)
        if (file.isFile) {
            try { return Working(open(file), false, file) }
            catch (e: Throwable) { failed(file, e) }
        }
        val backup = File(file.path + ".bak")
        if (backup.isFile) {
            try { return Working(open(backup), true, backup) }
            catch (e: Throwable) { failed(backup, e) }
        }
        // Neither is there, or neither opens: the newest earlier version that does, never a blank page.
        for (version in list(DrawingVersions.directory(file))) {
            try { return Working(open(version), true, version, fromVersion = true) }
            catch (e: Throwable) { failed(version, e) }
        }
        if (failure != null) throw JbArchiveException("the working drawing and its backup could not be read: ${failure?.message}")
        return null
    }

    /**
     * The app was killed in the middle of a save, between its last two moves (JBX-36 S4): the new file was written whole
     * and synced as `.tmp`, the drawing was moved aside to `.bak`, and the move of `.tmp` onto it never ran. `.tmp` is the
     * newest save, so it is opened, once it opens whole, and the move is finished. A `.tmp` that does not open (a save
     * killed while writing it, the first save of a drawing) is left where it is and never moved into place; `.bak` is
     * never touched here.
     */
    private fun finishInterruptedMove(file: File, open: (File) -> JbContents) {
        val tmp = File(file.path + ".tmp")
        if (!tmp.isFile) return
        try {
            val checked = open(tmp)
            DeferredMedia.release(checked)
        } catch (e: Throwable) {
            return
        }
        tmp.renameTo(file)
    }
}
