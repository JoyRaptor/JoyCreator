package cc.joycreator.joybrush.android.handoff

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import cc.joycreator.joybrush.androidkit.io.PaintAlone
import cc.joycreator.joybrush.androidkit.io.PictureDrawing
import java.io.File

/**
 * DOOR-4: Studio to JoyBrush and back. Studio's "Paint on this frame in JoyBrush" hands over the frame it shows; it
 * becomes a new Library drawing (the frame on the bottom layer, an empty layer on top) that remembers the Studio
 * project it came from. JoyBrush's own "Send to Studio" then says "Back to Studio" and puts the paint, without the
 * frame, into that project as a new layer, with no question; so does its home button, and Android's Back
 * too when a whole frame was painted on (a single picture would be replaced, so there Back only leaves).
 */
object StudioReturn {
    /** On JoyBrush's intent: the Studio project this drawing goes back to. */
    const val EXTRA_PROJECT = "joybrush_board_return_project"

    /** W1-P027: the Studio picture layer this drawing was painted from; going back, it REPLACES that picture. */
    const val EXTRA_ITEM = "joybrush_board_return_item"

    /** STU-w-paintframe: the layer a whole Studio frame came in, and its pixels' mark: going back, it is left out. */
    private const val EXTRA_FRAME = "joybrush_board_return_frame"
    private const val EXTRA_FRAME_MARK = "joybrush_board_return_frame_mark"

    /** The frame this drawing was painted over, or null (a picture layer, an Avatar's part, a drawing of its own). */
    fun frameOf(intent: Intent?): PaintAlone.Frame? = intent?.getStringExtra(EXTRA_FRAME)?.let { PaintAlone.Frame(it, intent.getLongExtra(EXTRA_FRAME_MARK, 0L)) }

    /**
     * File thread. Makes the drawing from [png] (Studio's composed frame, or one picture layer's own picture with
     * [itemId]) and returns the intent that opens it, or null with nothing left behind (no drawing folder, a picture
     * that cannot be read, a full disk).
     */
    @JvmStatic
    @JvmOverloads
    fun drawingFromFrame(context: Context, png: File, name: String, projectId: String, itemId: String? = null): Intent? {
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888; inPremultiplied = true }
        val bitmap = BitmapFactory.decodeFile(png.path, opts) ?: return null
        val made = try {
            cc.joycreator.joybrush.android.picture.SizedDrawing.contentsOf(bitmap, name, PictureDrawing.FRAME_LAYER_NAME)
        } catch (e: Exception) { return null } finally { bitmap.recycle() }
        val whole = projectId.isNotEmpty() && itemId.isNullOrEmpty()
        val (drawing, frame) = if (whole) PaintAlone.lockFrame(made) else made to null
        val open = cc.joycreator.joybrush.android.picture.SizedDrawing.save(context, drawing, name) ?: return null
        if (frame != null) open.putExtra(EXTRA_FRAME, frame.layerId).putExtra(EXTRA_FRAME_MARK, frame.mark)
        open.putExtra(EXTRA_PROJECT, projectId)
        if (!itemId.isNullOrEmpty()) open.putExtra(EXTRA_ITEM, itemId)
        return open
    }
}
