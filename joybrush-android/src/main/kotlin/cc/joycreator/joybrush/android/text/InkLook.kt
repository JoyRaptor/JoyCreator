package cc.joycreator.joybrush.android.text

import android.content.Context
import android.content.DialogInterface
import android.graphics.Bitmap
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.android.chrome.JbAsk
import cc.joycreator.joybrush.android.chrome.JbPopups
import cc.joycreator.joybrush.android.chrome.JbShown
import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.androidkit.select.PaintClipPicture
import cc.joycreator.joybrush.core.text.TextStamp

/**
 * W1-P037 ink as letters (the owner's idea): Select some paint, More › Text look…, pick a TextLab look, Dress. The
 * selected drawing is the letter: TextLab dresses it ([JbTextLooks.Host.dressInk]) the size it is, and the dressed
 * picture goes back exactly over the old marks through [swap] (ONE undo step, then floating in the Select box).
 */
class InkLook(private val context: Context, private val say: (String) -> Unit) {

    /** Offered only with TextLab's looks to hand (none in unit tests or a bench). */
    val available: Boolean get() = JbTextLooks.installed()

    /** [paint] is the selection's paint as it stands; [swap] puts the dressed paint in its place. Main thread. */
    fun open(paint: PaintClip, swap: (PaintClip) -> Unit) {
        val looks = JbTextLooks.host() ?: return
        val (box, px) = PaintClipPicture.argb(paint) ?: run { say(context.getString(R.string.jb_ink_no_marks)); return }
        val dp = context.resources.displayMetrics.density
        var lookKey: String? = null
        var drawing = false
        val hint = TextView(context).apply {
            text = context.getString(R.string.jb_ink_hint)
            textSize = 13f
            setPadding(0, 0, 0, (8 * dp).toInt())
        }
        val picker = looks.picker(context, context.getString(R.string.jb_ink_sample), null) { key -> lookKey = key }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val side = (4 * dp).toInt()
            setPadding(side, 0, side, 0)
            addView(hint)
            addView(picker, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        lateinit var shown: JbShown
        shown = JbPopups.ask(context, JbAsk.Kind.WORDS)
            .title(R.string.jb_ink_title)
            .view(column)
            .negative(android.R.string.cancel)
            .positiveChecked(context.getText(R.string.jb_ink_dress)) go@{
                if (drawing) return@go false
                val key = lookKey ?: run { say(context.getString(R.string.jb_text_need_look)); return@go false }
                drawing = true
                val button = shown.button(DialogInterface.BUTTON_POSITIVE)
                button?.isEnabled = false
                button?.text = context.getString(R.string.jb_text_drawing)
                val ink = Bitmap.createBitmap(px, box.w, box.h, Bitmap.Config.ARGB_8888)
                looks.dressInk(context, key, ink, { shown.isShowing }) { dressed ->
                    drawing = false
                    if (!shown.isShowing) { dressed?.picture?.recycle(); return@dressInk }   // Cancel while it was drawn: nothing changes
                    shown.dismiss()
                    val clip = dressed?.let { toClip(it, box.x, box.y) }
                    if (clip == null) say(context.getString(R.string.jb_ink_not_drawn)) else swap(clip)
                }
                false   // closed by the answer above, once the picture is back
            }
            .show()
    }

    private fun toClip(d: JbTextLooks.Dressed, x0: Int, y0: Int): PaintClip? {
        val w = d.picture.width
        val h = d.picture.height
        val px = IntArray(w * h)
        // getPixels gives straight (not premultiplied) colour, which is what TextStamp takes
        d.picture.getPixels(px, 0, w, 0, 0, w, h)
        d.picture.recycle()
        val stamp = TextStamp.of(px, w, h, x0 + d.x, y0 + d.y) ?: return null
        return PaintClip(stamp.tiles, stamp.cover)
    }
}
