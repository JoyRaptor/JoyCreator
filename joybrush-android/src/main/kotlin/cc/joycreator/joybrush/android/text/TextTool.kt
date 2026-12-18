package cc.joycreator.joybrush.android.text

import android.content.Context
import android.graphics.Bitmap
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.core.text.TextRecipe
import cc.joycreator.joybrush.core.text.TextStamp

/**
 * JB-TEXT (W1-P037), GOTO-d (12-17): the Text button's work. Opens [TextToolDialog]. New words are drawn centred where the
 * person is looking: kept editable, they go on a text layer of their own ([placeEditable]: ONE undo press, floating in
 * the Select box); otherwise onto the active layer as plain paint ([placePaint], the old way). On a text layer the button
 * opens its words instead, and Change redraws that layer where its paint is now, as big as it is shown (ONE undo press).
 */
class TextTool(
    private val context: Context,
    private val kit: ChromeKit,
    private val canvas: JbCanvasView,
    /** Put [clip] on the active layer as the selection (ONE step); false = refused, already said in words. */
    private val placePaint: (PaintClip) -> Boolean,
    /** Put [clip] on a NEW layer named [name] that keeps [recipe], selected; ONE undo press. False = refused, said. */
    private val placeEditable: (clip: PaintClip, name: String, recipe: TextRecipe) -> Boolean,
    /** Let go of any floating selection first, so the layer's paint is where it shows. */
    private val settle: () -> Unit,
    private val say: (String) -> Unit,
) {
    /** Whether the Text button is offered: plain letters always work; TextLab's looks join them when the app gives them. */
    val available: Boolean get() = true

    fun open() {
        val layer = canvas.activeLayerId
        val recipe = canvas.layerText(layer)
        if (recipe == null) {
            TextToolDialog(context, kit, JbTextLooks.host(), letterPx(), canvas.strokeColor, null, ::placeNew, say).show()
            return
        }
        settle()
        canvas.paintBox(layer) { box ->
            if (box == null) { say(context.getString(R.string.jb_text_empty_layer)); return@paintBox }
            TextToolDialog(context, kit, JbTextLooks.host(), recipe.letterPxShown(box.h), canvas.strokeColor, recipe, edit@{ picture, next, _ ->
                val stamp = stampOf(picture, box.x + box.w / 2.0, box.y + box.h / 2.0) ?: return@edit
                if (canvas.activeLayerId != layer || canvas.layerText(layer) == null) return@edit
                canvas.replaceTextLayer(layer, stamp.tiles, next)
                say(context.getString(R.string.jb_text_changed))
            }, say).show()
        }
    }

    /** Text layer's words forgotten: plain paint from now on (layer menu > Flatten text). ONE undo step. */
    fun flatten(layerId: String) {
        if (canvas.layerText(layerId) == null) return
        canvas.setLayerText(layerId, null)
        say(context.getString(R.string.jb_text_flattened))
    }

    private fun letterPx(): Double = TextStamp.letterPx(canvas.height / canvas.view.zoom.toDouble())

    private fun placeNew(picture: Bitmap, recipe: TextRecipe, editable: Boolean) {
        val (cx, cy) = canvas.view.screenToDoc(canvas.width / 2f, canvas.height / 2f)
        val stamp = stampOf(picture, cx.toDouble(), cy.toDouble()) ?: return
        val clip = PaintClip(stamp.tiles, stamp.cover)
        // No "placed" note for the old way: the paste answers at once but may still be refused on the drawing's thread.
        if (!editable) { placePaint(clip); return }
        if (placeEditable(clip, layerName(recipe.words), recipe)) say(context.getString(R.string.jb_text_placed_editable))
    }

    /** [picture] (straight colour) as paint centred on ([cx], [cy]); null (said) when nothing could be drawn. */
    private fun stampOf(picture: Bitmap, cx: Double, cy: Double): TextStamp? {
        val w = picture.width
        val h = picture.height
        val px = IntArray(w * h)
        // getPixels gives straight (not premultiplied) colour, which is what TextStamp takes
        picture.getPixels(px, 0, w, 0, 0, w, h)
        picture.recycle()
        val (x, y) = TextStamp.originCentredOn(cx, cy, w, h)
        return TextStamp.of(px, w, h, x, y) ?: run { say(context.getString(R.string.jb_text_not_drawn)); null }
    }

    companion object {
        /** A text layer is named by its words, a T first so it reads as text in the layer list. */
        fun layerName(words: String): String = "T " + words.trim().take(24)
    }
}
