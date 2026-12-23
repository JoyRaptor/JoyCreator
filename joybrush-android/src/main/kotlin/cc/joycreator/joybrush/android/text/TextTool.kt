package cc.joycreator.joybrush.android.text

import android.content.Context
import android.graphics.Bitmap
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.select.PaintClip
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.select.Homography
import cc.joycreator.joybrush.core.shape.Pt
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
            TextToolDialog(context, kit, JbTextLooks.host(), letterPx(), canvas.strokeColor, null, lineWidth(), ::placeNew, say).show()
            return
        }
        settle()
        canvas.paintBox(layer) { box ->
            if (box == null) { say(context.getString(R.string.jb_text_empty_layer)); return@paintBox }
            val (old, map) = standing(recipe, box)
            val shown = old.letterPxOn(map)
            // lines keep the width they have; a drawing from before lines wrapped keeps its long line, if it is one
            val wrap = old.wrapEm?.times(shown) ?: maxOf(lineWidth(), old.w * shown / old.letterPx)
            TextToolDialog(context, kit, JbTextLooks.host(), shown, canvas.strokeColor, old, wrap, edit@{ picture, next, wanted, _ ->
                val clip = clipOf(picture, next, old.placeFor(map, picture.width, picture.height, next.letterPx, wanted)) ?: return@edit
                if (canvas.activeLayerId != layer || canvas.layerText(layer) == null) return@edit
                val name = layerName(next.words).takeIf { canvas.layers[layer]?.name in setOf(layerName(recipe.words), oldLayerName(recipe.words)) }
                canvas.replaceTextLayer(layer, clip.tiles, clip.words!!, name)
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

    /** Most of what is on the screen, or of the page when that is narrower: words wrap there. */
    private fun lineWidth(): Double = minOf(canvas.width / canvas.view.zoom.toDouble(), canvas.pageWidth.toDouble()) * 0.9

    /** [recipe] and where its picture stands on the page: as the drawing says, else worked out from the paint's [box]. */
    private fun standing(recipe: TextRecipe, box: RectPx): Pair<TextRecipe, Homography> {
        recipe.map()?.let { m ->
            // the paint can have gone somewhere the words were not told of; then they stand where it is
            val c = listOf(Pt(0.0, 0.0), Pt(recipe.w.toDouble(), 0.0), Pt(recipe.w.toDouble(), recipe.h.toDouble()), Pt(0.0, recipe.h.toDouble())).map(m::apply)
            val away = c.maxOf { it.x } < box.x || c.minOf { it.x } > box.x + box.w || c.maxOf { it.y } < box.y || c.minOf { it.y } > box.y + box.h
            if (!away) return recipe to m
            return recipe to m.then(Homography.translate(box.x + box.w / 2.0 - c.sumOf { it.x } / 4, box.y + box.h / 2.0 - c.sumOf { it.y } / 4))
        }
        val again = if (recipe.plain) PlainLetters.render(recipe.words, recipe.font, recipe.argb, recipe.letterPx) else null
        val ink = again?.let(PlainLetters::inkBox) ?: return recipe to recipe.placeFrom(box, null)
        val same = recipe.copy(w = again.width, h = again.height)
        again.recycle()
        return same to same.placeFrom(box, ink)
    }

    private fun placeNew(picture: Bitmap, recipe: TextRecipe, wanted: Double, editable: Boolean) {
        val (cx, cy) = canvas.view.screenToDoc(canvas.width / 2f, canvas.height / 2f)
        val f = wanted / recipe.letterPx
        val at = Homography(doubleArrayOf(f, 0.0, cx - f * picture.width / 2, 0.0, f, cy - f * picture.height / 2, 0.0, 0.0, 1.0))
        val placed = clipOf(picture, recipe, at) ?: return
        val clip = if (editable) placed else PaintClip(placed.tiles, placed.cover)
        // No "placed" note for the old way: the paste answers at once but may still be refused on the drawing's thread.
        if (!editable) { placePaint(clip); return }
        if (placeEditable(clip, layerName(recipe.words), clip.words!!)) say(context.getString(R.string.jb_text_placed_editable))
    }

    /** [picture] (straight colour) as paint put down through [at], with its words; null (said) when it can't be. */
    private fun clipOf(picture: Bitmap, recipe: TextRecipe, at: Homography): PaintClip? {
        val w = picture.width
        val h = picture.height
        val px = IntArray(w * h)
        // getPixels gives straight (not premultiplied) colour, which is what TextStamp takes
        picture.getPixels(px, 0, w, 0, 0, w, h)
        picture.recycle()
        val stamp = TextStamp.of(px, w, h, 0, 0) ?: run { say(context.getString(R.string.jb_text_not_drawn)); return null }
        return PaintClip(stamp.tiles, stamp.cover, recipe.at(Homography.IDENTITY)).moved(at)
            ?: run { say(context.getString(R.string.jb_text_too_big)); null }
    }

    companion object {
        /** A text layer is named by its words, a T first so it reads as text in the layer list. */
        fun layerName(words: String): String = "T " + TextStamp.cut(words.trim().replace(Regex("\\s+"), " "), 24)

        /** What a drawing from before 12-23 called it. */
        private fun oldLayerName(words: String): String = "T " + words.trim().take(24)
    }
}
