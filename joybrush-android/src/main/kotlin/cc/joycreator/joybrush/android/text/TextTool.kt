package cc.joycreator.joybrush.android.text

import android.content.Context
import android.graphics.Bitmap
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.core.text.TextStamp

/**
 * JB-TEXT (W1-P037): the Text button's work. Opens [TextToolDialog]; the picture TextLab draws becomes paint
 * ([TextStamp]) centred where the person is looking, and goes onto the active layer through Select's paste
 * ([placePaint]: ONE undo step, then floating in the Select box so the handles move and size it).
 */
class TextTool(
    private val context: Context,
    private val canvas: JbCanvasView,
    /** Put [clip] on the active layer as the selection (ONE step); false = refused, already said in words. */
    private val placePaint: (PaintClip) -> Boolean,
    private val say: (String) -> Unit,
) {
    /** Whether the Text button is offered: only with TextLab's looks to hand. */
    val available: Boolean get() = JbTextLooks.installed()

    fun open() {
        val looks = JbTextLooks.host() ?: return
        TextToolDialog(context, looks, ::letterPx, ::place, say).show()
    }

    private fun letterPx(): Double = TextStamp.letterPx(canvas.height / canvas.view.zoom.toDouble())

    private fun place(picture: Bitmap) {
        val w = picture.width
        val h = picture.height
        val px = IntArray(w * h)
        // getPixels gives straight (not premultiplied) colour, which is what TextStamp takes
        picture.getPixels(px, 0, w, 0, 0, w, h)
        picture.recycle()
        val (cx, cy) = canvas.view.screenToDoc(canvas.width / 2f, canvas.height / 2f)
        val (x, y) = TextStamp.originCentredOn(cx.toDouble(), cy.toDouble(), w, h)
        val stamp = TextStamp.of(px, w, h, x, y)
        if (stamp == null) { say(context.getString(R.string.jb_text_not_drawn)); return }
        // No "placed" note: the paste answers at once but may still be refused on the drawing's thread, which says why.
        placePaint(PaintClip(stamp.tiles, stamp.cover))
    }
}
