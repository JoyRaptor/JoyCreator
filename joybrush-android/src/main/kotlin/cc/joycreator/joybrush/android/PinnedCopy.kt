package cc.joycreator.joybrush.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/**
 * REC-ref: the app's own copy of the pinned reference picture. The pin is an address, and one that stops answering (the
 * photo deleted or moved, a cloud picture offline) made the reference vanish without a word; the copy still shows it.
 */
internal class PinnedCopy(private val dir: File) {
    private val file get() = File(dir, "pinned_reference.png")

    /** Keeps [picture] as it is shown (upright, already made small). A copy that can't be written is left out. */
    fun keep(picture: Bitmap) {
        val part = File(dir, "pinned_reference.part")
        val written = runCatching { part.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } }.getOrDefault(false)
        if (written) { file.delete(); part.renameTo(file) } else part.delete()
    }

    fun read(): Bitmap? = file.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) }

    fun forget() { file.delete() }
}
