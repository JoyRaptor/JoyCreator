package cc.joycreator.joybrush.androidkit.io

import java.io.File
import java.util.UUID
import java.util.zip.ZipFile

/**
 * Earlier versions of one drawing, kept by the app itself so they are there with no folder chosen or with the folder
 * gone. A version is a copy of the saved file, named by the time of the work in it, in the drawing's own folder under
 * `recent/` ([DrawingHistory] lists it). Kept: the drawing as it was opened, one every [GAP_MS] while it is worked on,
 * whatever stood there before another version was brought back, and a newer save that would not open.
 */
object DrawingVersions {
    const val GAP_MS = 10 * 60_000L
    const val KEEP = 8

    fun directory(drawing: File): File = File(File(drawing.parentFile, "recent"), drawing.nameWithoutExtension)

    /**
     * Copies [drawing] (a whole saved file, or one set aside) into its versions unless that work is kept already or the
     * newest version is less than [gapMs] older. Never fills the phone: with too little room it keeps nothing. Never
     * throws; a version not kept must not spoil an open or a save. Returns the copy, or null when none was made.
     */
    fun keep(drawing: File, gapMs: Long = GAP_MS): File? = try {
        val time = drawing.lastModified()
        val length = drawing.length()
        val directory = directory(drawing)
        val kept = DrawingHistory.list(directory)
        val newest = kept.firstOrNull()?.let(::timeOf)
        val already = kept.any { timeOf(it) == time && it.length() == length }
        if (!drawing.isFile || length == 0L || !isWhole(drawing) || already || (newest != null && gapMs > 0 && time - newest < gapMs)) null
        else if (!directory.isDirectory && !directory.mkdirs()) null
        else if (directory.usableSpace < length * 3 + (64L shl 20)) null
        else {
            val copy = File(directory, "$time-${UUID.randomUUID()}.joybrush")
            val part = File(directory, copy.name + ".part")
            try {
                drawing.copyTo(part, overwrite = true)
                if (part.length() == length && part.renameTo(copy)) copy else null
            } finally {
                part.delete()
            }.also { made ->
                if (made != null) {
                    keepPicture(drawing, made)
                    DrawingHistory.list(directory).drop(KEEP).forEach { it.delete(); picture(it).delete() }
                }
            }
        }
    } catch (_: Exception) {
        null
    }

    /**
     * Right after a save of [drawing]: the file it moved aside is a version when it is not the one this screen knew
     * ([ours], its [DrawingRecovery.mark]; null when it knew none). Another device's drawing that came onto the path while
     * this one was open would otherwise be gone with the save after. Moved, not copied, so it needs no room; also one that
     * came while the save was being written is found. Never throws.
     */
    fun keepOthers(drawing: File, ours: String?): File? = try {
        val aside = File(drawing.path + ".bak")
        val directory = directory(drawing)
        if (ours == null || !aside.isFile || DrawingRecovery.mark(aside) == ours || !isWhole(aside)) null
        else if (!directory.isDirectory && !directory.mkdirs()) null
        else File(directory, "${aside.lastModified()}-${UUID.randomUUID()}.joybrush").takeIf { aside.renameTo(it) }
    } catch (_: Exception) {
        null
    }

    /** Whether [file] has its end: a drawing cut off while being copied or written lacks it and will never open. */
    fun isWhole(file: File): Boolean = try {
        ZipFile(file).use { it.size() > 0 }
    } catch (_: java.io.IOException) {
        false
    }

    /** When the work in a version was done. */
    fun timeOf(version: File): Long = version.name.substringBefore('-').toLongOrNull() ?: version.lastModified()

    /** The drawing list's picture of [drawing] as it stands (`thumbs/`), put beside [version]. Never throws. */
    fun keepPicture(drawing: File, version: File) {
        try {
            val now = File(File(drawing.parentFile, "thumbs"), drawing.name + ".png")
            if (now.isFile) now.copyTo(picture(version), overwrite = true)
        } catch (_: Exception) {
        }
    }

    private fun picture(version: File) = File(version.path + ".png")

    /** The version's own little picture, or null when it has none or cannot be read. */
    fun thumbnail(version: File): ByteArray? = try {
        picture(version).takeIf { it.isFile }?.readBytes()
            ?: ZipFile(version).use { zip -> zip.getEntry("thumbnail.png")?.let { zip.getInputStream(it).readBytes() } }
    } catch (_: Exception) {
        null
    }
}
