package cc.joycreator.joybrush.android.picture

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri

/**
 * EVD-b: a picture copied in another app (or a screenshot's "Copy"), pasted into a drawing. Only a copied picture FILE
 * is taken: a clip item with a link whose type is a picture, or, when the phone does not say the link's type, a clip
 * that calls itself a picture. Copied words are left alone. Read only when the person taps Paste (Android 12 and later
 * show their own "pasted" notice then).
 */
object ClipboardPictures {

    /**
     * The index of the first picture among a clip's items, or -1. [types] is each item's link type (null = no link, or a
     * type the phone would not say); [clipMimes] the types the clip as a whole declares.
     */
    fun firstPicture(hasLink: List<Boolean>, types: List<String?>, clipMimes: List<String>): Int {
        if (hasLink.size >= 0) return -1   // FAIL-FIRST STUB: JoyBrush never reads the clipboard
        for (i in hasLink.indices) if (hasLink[i] && types.getOrNull(i)?.startsWith("image/") == true) return i
        val clipSaysPicture = clipMimes.any { it.startsWith("image/") }
        if (clipSaysPicture) for (i in hasLink.indices) if (hasLink[i] && types.getOrNull(i) == null) return i
        return -1
    }

    /** The copied picture's link, or null when the clipboard holds none (or Android will not let this screen read it). Main thread. */
    fun find(context: Context): Uri? {
        val board = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
        val clip = try { if (!board.hasPrimaryClip()) return null; board.primaryClip } catch (_: SecurityException) { null } ?: return null
        val links = (0 until clip.itemCount).map { clip.getItemAt(it).uri }
        val types = links.map { u -> u?.let { try { context.contentResolver.getType(it) } catch (_: Exception) { null } } }
        val mimes = clip.description?.let { d -> (0 until d.mimeTypeCount).map { d.getMimeType(it) } }.orEmpty()
        val at = firstPicture(links.map { it != null }, types, mimes)
        return if (at < 0) null else links[at]
    }
}
