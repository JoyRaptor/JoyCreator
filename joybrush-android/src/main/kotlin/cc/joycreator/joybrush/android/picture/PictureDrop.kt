package cc.joycreator.joybrush.android.picture

import android.app.Activity
import android.content.ClipDescription
import android.net.Uri
import android.os.Build
import android.view.DragEvent
import android.view.View

/** Pictures dragged in from another app on a split screen (12-23): dropped where the finger lets go, as Paste picture brings one in. */
object PictureDrop {
    /** [onDrop] gets the pictures' links and the spot on [view]; an empty list = a file that is no picture was dropped. */
    fun listen(activity: Activity, view: View, onDrop: (List<Uri>, Float, Float) -> Unit) = view.setOnDragListener { _, e ->
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> takes(e.clipDescription)
            DragEvent.ACTION_DROP -> {
                val clip = e.clipData
                val links = (0 until (clip?.itemCount ?: 0)).mapNotNull { clip.getItemAt(it).uri }
                // The other app lends its files to this screen only when asked, and only until the screen closes.
                if (Build.VERSION.SDK_INT >= 24 && links.any { it.scheme == "content" })
                    try { activity.requestDragAndDropPermissions(e) } catch (_: RuntimeException) {}
                val pictures = links.filter { u ->
                    val type = try { activity.contentResolver.getType(u) } catch (_: Exception) { null }
                    type?.startsWith("image/") ?: (e.clipDescription?.hasMimeType("image/*") == true)
                }
                onDrop(pictures, e.x, e.y)
                true
            }
            else -> true
        }
    }

    /** A drag with a picture or a file in it; words being dragged are left to the field they are meant for. */
    internal fun takes(d: ClipDescription?): Boolean =
        d != null && (0 until d.mimeTypeCount).any { d.getMimeType(it).let { m -> m.startsWith("image/") || m == ClipDescription.MIMETYPE_TEXT_URILIST } }
}
