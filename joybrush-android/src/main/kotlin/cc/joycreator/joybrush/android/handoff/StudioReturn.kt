package cc.joycreator.joybrush.android.handoff

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import cc.joycreator.joybrush.android.library.DrawingLibrary
import cc.joycreator.joybrush.androidkit.io.JbArchive
import cc.joycreator.joybrush.androidkit.io.PictureDrawing
import java.io.File
import java.nio.ByteBuffer
import java.util.UUID

/**
 * DOOR-4: Studio to JoyBrush and back. Studio's "Paint on this frame in JoyBrush" hands over the frame it shows; it
 * becomes a new Library drawing (the frame on the bottom layer, an empty layer on top) that remembers the Studio
 * project it came from. JoyBrush's own "Send to Studio" then says "Back to Studio" and puts the drawing into that
 * project as a new layer, with no question.
 */
object StudioReturn {
    /** On JoyBrush's intent: the Studio project this drawing goes back to. */
    const val EXTRA_PROJECT = "joybrush_board_return_project"

    /** W1-P027: the Studio picture layer this drawing was painted from; going back, it REPLACES that picture. */
    const val EXTRA_ITEM = "joybrush_board_return_item"

    /**
     * AVA-k: the Avatar character (its file in the Joy Creator folder) one part's picture was painted from. With
     * [EXTRA_ITEM] (the picture's part id), "Back to Avatar Studio" puts the painting in that part's place.
     */
    const val EXTRA_AVATAR_CHARACTER = "joybrush_board_return_avatar"

    /**
     * File thread. Makes the drawing from [png] (Studio's composed frame, or one picture layer's own picture with
     * [itemId]) and returns the intent that opens it, or null with nothing left behind (no drawing folder, a picture
     * that cannot be read, a full disk).
     */
    @JvmStatic
    @JvmOverloads
    fun drawingFromFrame(context: Context, png: File, name: String, projectId: String, itemId: String? = null): Intent? {
        val open = drawingOf(context, png, name) ?: return null
        open.putExtra(EXTRA_PROJECT, projectId)
        if (!itemId.isNullOrEmpty()) open.putExtra(EXTRA_ITEM, itemId)
        return open
    }

    /**
     * AVA-k, file thread: one Avatar part's picture ([png], at its own pixel size) becomes a drawing that remembers the
     * character file [characterPath] and the part [partId]; null with nothing left behind, as [drawingFromFrame].
     */
    @JvmStatic
    fun drawingFromAvatarPart(context: Context, png: File, name: String, characterPath: String, partId: String): Intent? {
        val open = drawingOf(context, png, name) ?: return null
        open.putExtra(EXTRA_AVATAR_CHARACTER, characterPath)
        open.putExtra(EXTRA_ITEM, partId)
        return open
    }

    /** The picture on the bottom layer of a new Library drawing named [name], and the intent that opens it; else null. */
    private fun drawingOf(context: Context, png: File, name: String): Intent? {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inPremultiplied = true }
        val bitmap = BitmapFactory.decodeFile(png.path, opts) ?: return null
        val made = try {
            val w = bitmap.width
            val h = bitmap.height
            // ARGB_8888 is held premultiplied, R G B A byte order: the archive's own tile format.
            val rgba = ByteBuffer.allocate(w * h * 4).also { bitmap.copyPixelsToBuffer(it) }.array()
            PictureDrawing.contents("jb-" + UUID.randomUUID(), name, rgba, w, h) { UUID.randomUUID().toString() }
        } catch (e: Exception) { return null } finally { bitmap.recycle() }
        val fresh = DrawingLibrary.create(context) ?: return null
        val open = DrawingLibrary.openIntent(context, fresh)
        try {
            val target = DrawingLibrary.fileToOpen(context, open) ?: throw IllegalStateException("no drawing folder")
            JbArchive.save(target, made)
        } catch (e: Exception) {
            try { DrawingLibrary.delete(context, fresh) } catch (_: Exception) { }
            return null
        }
        DrawingLibrary.rename(context, fresh, name)
        return open
    }
}
