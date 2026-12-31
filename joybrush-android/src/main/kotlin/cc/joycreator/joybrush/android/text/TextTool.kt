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
import cc.joycreator.joybrush.core.text.TextFit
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
        standingNow(layer) { stand ->
            if (stand == null) { say(context.getString(R.string.jb_text_empty_layer)); return@standingNow }
            val old = stand.recipe
            // lines keep the width they have; a drawing from before lines wrapped keeps its long line, if it is one
            val wrap = old.wrapEm?.times(stand.shownPx) ?: maxOf(lineWidth(), old.w * stand.shownPx / old.letterPx)
            TextToolDialog(context, kit, JbTextLooks.host(), stand.shownPx, canvas.strokeColor, old, wrap,
                { picture, next, wanted, _, ready -> val (at, px) = refit(stand, next, wanted); change(layer, at, picture, next, px, ready) }, say).show()
        }
    }

    /** A text layer's words and where they stand on the page: [map], from their picture to the document. */
    internal class Standing(val recipe: TextRecipe, val map: Homography) {
        /** How big their letters are on the page, px to the em. */
        val shownPx: Double get() = recipe.letterPxOn(map)
    }

    /** [layer]'s words as they stand now; null when the layer has no words or no paint. */
    internal fun standingNow(layer: String, done: (Standing?) -> Unit) {
        val recipe = canvas.layerText(layer) ?: return done(null)
        settle()
        canvas.paintBox(layer) { box -> done(box?.let { standing(recipe, it) }) }
    }

    /**
     * [next]'s [picture] in place of the words of [layer], standing as they stood ([stand]), letters [wanted] px. ONE undo press.
     * The words are shaped on a thread of their own; [ready] then gets, on the main thread, what puts them down.
     */
    internal fun change(layer: String, stand: Standing, picture: Bitmap, next: TextRecipe, wanted: Double, ready: (put: () -> Unit) -> Unit) =
        clipOf(picture, next, stand.recipe.placeFor(stand.map, picture.width, picture.height, next.letterPx, wanted), ready) put@{ clip ->
            if (canvas.activeLayerId != layer || canvas.layerText(layer) == null) return@put
            val was = stand.recipe.words
            // a layer the person named keeps its name
            val name = layerName(next.words).takeIf { canvas.layers[layer]?.name in setOf(layerName(was), oldLayerName(was)) }
            canvas.replaceTextLayer(layer, clip.tiles, clip.words!!, name)
            say(context.getString(R.string.jb_text_changed))
        }

    /** Plain letters as the pop-up draws them, with their recipe (WordsBench). */
    internal fun drawn(words: String, font: String, argb: Int, px: Double, wrapEm: Double?): Pair<Bitmap, TextRecipe>? =
        PlainLetters.fit(words, font, argb, px, wrapEm)?.let { it.picture to TextRecipe(words, font = font, argb = argb, letterPx = it.letterPx,
            w = it.picture.width, h = it.picture.height, wrapEm = wrapEm) }

    /** Text layer's words forgotten: plain paint from now on (layer menu > Flatten text). ONE undo step. */
    fun flatten(layerId: String) {
        if (canvas.layerText(layerId) == null) return
        canvas.setLayerText(layerId, null)
        say(context.getString(R.string.jb_text_flattened))
    }

    private fun letterPx(): Double = TextStamp.letterPx(canvas.height / canvas.view.zoom.toDouble())

    /**
     * How much smaller words in a look, [w] px wide as drawn, are put down: a look is one line and never wraps, so at Size
     * 100 % a long one ran off the screen at both ends. The other sizes keep their measure to that one. The letters are
     * what has to fit: the shadow and sparkles round them may reach past the edge, or the letters would come out small.
     */
    private fun fitting(recipe: TextRecipe, w: Int): Double =
        if (recipe.plain || w <= 0) 1.0 else minOf(1.0, lineWidth() * recipe.letterPx / (TextFit.lettersWide(recipe.copy(w = w), room(recipe)) * letterPx()))

    /**
     * Where [next]'s words go in place of those of [stand], and how big their letters are shown when [wanted] was asked: as
     * the old ones stand, but on the page ([TextFit]). Words in a look are fitted at Size 100 %, as new ones are; plain
     * letters come wrapped for the size they were asked at.
     */
    private fun refit(stand: Standing, next: TextRecipe, wanted: Double): Pair<Standing, Double> {
        val shown = if (next.plain) wanted else stand.shownPx
        val fit = TextFit.again(stand.recipe, stand.map, room(stand.recipe), next, room(next), shown, canvas.pageRect)
        return Standing(stand.recipe, stand.map.then(Homography.translate(fit.dx, fit.dy))) to wanted * fit.size
    }

    /** The room round the letters in [recipe]'s picture, em: left, top, right, bottom ([PlainLetters.render] leaves half a letter). */
    private fun room(recipe: TextRecipe): DoubleArray =
        recipe.look?.let { JbTextLooks.host()?.room(it) ?: DoubleArray(4) } ?: DoubleArray(4) { 0.5 }

    /** Most of what is on the screen, or of the page when that is narrower: words wrap there. */
    private fun lineWidth(): Double = minOf(canvas.width / canvas.view.zoom.toDouble(), canvas.pageWidth.toDouble()) * 0.9

    /** [recipe] and where its picture stands on the page: as the drawing says, else worked out from the paint's [box]. */
    private fun standing(recipe: TextRecipe, box: RectPx): Standing {
        recipe.map()?.let { m ->
            // the paint can have gone somewhere the words were not told of; then they stand where it is
            val c = listOf(Pt(0.0, 0.0), Pt(recipe.w.toDouble(), 0.0), Pt(recipe.w.toDouble(), recipe.h.toDouble()), Pt(0.0, recipe.h.toDouble())).map(m::apply)
            val away = c.maxOf { it.x } < box.x || c.minOf { it.x } > box.x + box.w || c.maxOf { it.y } < box.y || c.minOf { it.y } > box.y + box.h
            if (!away) return Standing(recipe, m)
            return Standing(recipe, m.then(Homography.translate(box.x + box.w / 2.0 - c.sumOf { it.x } / 4, box.y + box.h / 2.0 - c.sumOf { it.y } / 4)))
        }
        val again = if (recipe.plain) PlainLetters.render(recipe.words, recipe.font, recipe.argb, recipe.letterPx) else null
        val ink = again?.let(PlainLetters::inkBox) ?: return Standing(recipe, recipe.placeFrom(box, null))
        val same = recipe.copy(w = again.width, h = again.height)
        again.recycle()
        return Standing(same, same.placeFrom(box, ink))
    }

    /** New words in the middle of what is on the screen; [ready] as in [change]. */
    internal fun placeNew(picture: Bitmap, recipe: TextRecipe, wanted: Double, editable: Boolean, ready: (put: () -> Unit) -> Unit) {
        val (cx, cy) = canvas.view.screenToDoc(canvas.width / 2f, canvas.height / 2f)
        val f = wanted / recipe.letterPx * fitting(recipe, picture.width)
        val at = Homography(doubleArrayOf(f, 0.0, cx - f * picture.width / 2, 0.0, f, cy - f * picture.height / 2, 0.0, 0.0, 1.0))
        clipOf(picture, recipe, at, ready) { placed ->
            // No "placed" note for the old way: the paste answers at once but may still be refused on the drawing's thread.
            if (!editable) placePaint(PaintClip(placed.tiles, placed.cover))
            else if (placeEditable(placed, layerName(recipe.words), placed.words!!)) say(context.getString(R.string.jb_text_placed_editable))
        }
    }

    /**
     * [picture] (straight colour) as paint put down through [at], with its words, or why it can't be. Worked out off the main
     * thread: big or bent words take seconds on a slow phone, and Android ends an app that answers nothing for five.
     */
    private fun clipOf(picture: Bitmap, recipe: TextRecipe, at: Homography, ready: (put: () -> Unit) -> Unit, put: (PaintClip) -> Unit) {
        SHAPING.execute {
            var why = R.string.jb_text_not_drawn
            val clip = try {
                shaped(picture, recipe) { why = R.string.jb_text_too_big; it.moved(at) }
            } catch (e: OutOfMemoryError) { why = R.string.jb_text_too_big; null }
            catch (e: Exception) { android.util.Log.w("JoyBrushText", "words not shaped", e); why = R.string.jb_text_not_drawn; null }
            UI.post { ready { if (clip != null) put(clip) else say(context.getString(why)) } }
        }
    }

    /** [picture] as paint at the page's corner, given to [move]; null when nothing is drawn on it. */
    private fun shaped(picture: Bitmap, recipe: TextRecipe, move: (PaintClip) -> PaintClip?): PaintClip? {
        val w = picture.width
        val h = picture.height
        val px = IntArray(w * h)
        // getPixels gives straight (not premultiplied) colour, which is what TextStamp takes
        picture.getPixels(px, 0, w, 0, 0, w, h)
        picture.recycle()
        val stamp = TextStamp.of(px, w, h, 0, 0) ?: return null
        return move(PaintClip(stamp.tiles, stamp.cover, recipe.at(Homography.IDENTITY)))
    }

    companion object {
        private val SHAPING = java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "jb-words").apply { isDaemon = true } }
        private val UI = android.os.Handler(android.os.Looper.getMainLooper())

        /** A text layer is named by its words, a T first so it reads as text in the layer list. */
        fun layerName(words: String): String = "T " + TextStamp.cut(words.trim().replace(Regex("\\s+"), " "), 24)

        /** What a drawing from before 12-23 called it. */
        private fun oldLayerName(words: String): String = "T " + words.trim().take(24)
    }
}
