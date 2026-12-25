package cc.joycreator.joybrush.android

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import cc.joycreator.joybrush.android.text.JbTextLooks
import cc.joycreator.joybrush.android.text.PlainLetters
import cc.joycreator.joybrush.android.text.TextTool
import cc.joycreator.joybrush.core.text.TextRecipe
import cc.joycreator.joybrush.core.text.TextStamp
import java.util.Locale

/**
 * Joybot's hands on WORDS in a drawing: new words on a text layer of their own, other words, letters, colour or size for one that is there, and
 * a text layer made plain paint, as the Text button does. Not for the main thread.
 */
object JoybotWords {

    /**
     * New words. [font]: Sans, Serif, Narrow, Mono, Hand or Script; [look]: a TitleScreen look's key instead of plain letters; [sizePct]: the
     * letters' size in percent of the page's height; [x], [y]: the middle of the words, percent of the page (null: the middle).
     */
    @JvmStatic @Throws(HandsException::class)
    fun add(context: Context, words: String, font: String?, look: String?, argb: Int?, sizePct: Double?, x: Double?, y: Double?): String {
        offMain()
        val text = checked(words, look != null)
        val family = family(font)
        class Page(val h: Int, val wrap: Double, val ink: Int)
        val page = JoybotHands.onUi(null, group = false) { e -> Page(e.canvas.pageHeight, e.canvas.pageWidth * 0.9, e.canvas.strokeColor) }
        val px = ((sizePct ?: 8.0).coerceIn(0.5, 100.0) / 100.0 * page.h).coerceAtLeast(2.0)
        val drawn = draw(context, text, family, look, argb ?: page.ink, px, page.wrap / px)
        val placed = JoybotHands.onUi(null, group = false) { e ->
            if (e.canvas.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
            val (cx, cy) = JoybotPaint.at(e.canvas, (x ?: 50.0).toFloat(), (y ?: 50.0).toFloat())
            val more = JoybotAsk.more(e)
            val ok = more.textTool().placeAt(drawn.first, drawn.second, px, cx, cy)
            if (ok) more.settle()
            if (ok) e.canvas.layers.active.name else ""
        }
        if (placed.isEmpty()) throw HandsException("The words weren't put down: JoyBrush says why on the screen.")
        return "Put “${short(text)}” on its own layer “$placed”; the words can still be changed."
    }

    /** Other words, letters, colour or size for the text layer [layer] (null: the one being painted on); what isn't given stays. */
    @JvmStatic @Throws(HandsException::class)
    fun change(context: Context, layer: String?, words: String?, font: String?, look: String?, argb: Int?, sizePct: Double?): String {
        offMain()
        class There(val id: String, val name: String, val tool: TextTool, val pageH: Int, val wrap: Double)
        val there = JoybotHands.onUi(null, group = false) { e ->
            val c = e.canvas
            val l = if (layer.isNullOrBlank()) c.layers.active else JoybotHands.resolve(c, layer)
            if (c.layerText(l.id) == null) throw HandsException("“${l.name}” isn't a text layer" + texts(e))
            c.selectLayer(l.id)
            There(l.id, l.name, JoybotAsk.more(e).textTool(), c.pageHeight, c.pageWidth * 0.9)
        }
        val stand = JoybotAsk.answer<TextTool.Standing> { _, done -> there.tool.standingNow(there.id, done) }
            ?: throw HandsException("“${there.name}” has no paint left, so its words can't be drawn where they stood.")
        val old = stand.recipe
        val key = look ?: old.look.takeIf { font == null && argb == null }
        val text = checked(words ?: old.words, key != null)
        val wanted = sizePct?.let { (it.coerceIn(0.5, 100.0) / 100.0 * there.pageH).coerceAtLeast(2.0) } ?: stand.shownPx
        val wrap = old.wrapEm?.times(stand.shownPx) ?: maxOf(there.wrap, old.w * stand.shownPx / old.letterPx)
        val drawn = draw(context, text, font?.let(::family) ?: old.font, key, argb ?: old.argb, wanted, wrap / wanted)
        val before = JoybotHands.onUi(null, group = false) { e -> e.canvas.boardContentRevision }
        JoybotHands.onUi(null, group = false) { _ -> there.tool.change(there.id, stand, drawn.first, drawn.second, wanted) }
        val after = JoybotHands.onUi(null, group = false) { e -> e.canvas.boardContentRevision }
        if (after == before) throw HandsException("The words weren't changed: JoyBrush says why on the screen.")
        return "“${there.name}” says “${short(text)}” now, where the words stood."
    }

    /** The words of [layer] become plain paint. */
    @JvmStatic @Throws(HandsException::class)
    fun flatten(layer: String?): String = JoybotHands.onUi(null, group = false) { e ->
        val c = e.canvas
        val l = if (layer.isNullOrBlank()) c.layers.active else JoybotHands.resolve(c, layer)
        if (c.layerText(l.id) == null) throw HandsException("“${l.name}” isn't a text layer" + texts(e))
        JoybotAsk.more(e).textTool().flatten(l.id)
        "“${l.name}” is plain paint now; its words can't be changed any more unless you Undo."
    }

    // ------------------------------------------------------------------ helpers

    private fun offMain() = check(Looper.myLooper() != Looper.getMainLooper()) { "not on the main thread" }

    private fun texts(e: JoybotEnv): String {
        val t = e.canvas.layers.layers.filter { it.text != null }
        return if (t.isEmpty()) "; this drawing has none yet." else ". Text layers: ${t.joinToString { it.name }}."
    }

    private fun checked(typed: String, looked: Boolean): String {
        val text = TextStamp.words(typed) ?: throw HandsException("Which words?")
        val most = if (looked) TextStamp.MAX_LOOK_CHARS else TextStamp.MAX_CHARS
        if (text.length > most) throw HandsException("That is ${text.length} letters; at most $most fit in one go.")
        return text
    }

    private fun short(text: String) = TextStamp.cut(text.replace(Regex("\\s+"), " "), 40)

    private fun family(name: String?): String? {
        if (name.isNullOrBlank()) return null
        val q = name.trim().lowercase(Locale.US)
        return (PlainLetters.families.firstOrNull { it.name.lowercase(Locale.US) == q || it.key == q }
            ?: throw HandsException("No letters are called “$name”. There are: ${PlainLetters.families.joinToString { it.name }}.")).key
    }

    private fun draw(context: Context, words: String, font: String?, look: String?, argb: Int, px: Double, wrapEm: Double): Pair<Bitmap, TextRecipe> {
        if (look == null) {
            val d = PlainLetters.fit(words, font, argb, px, wrapEm) ?: throw HandsException("Those words are too big for this phone at that size.")
            return d.picture to TextRecipe(words, font = PlainLetters.family(font).key, argb = argb, letterPx = d.letterPx,
                w = d.picture.width, h = d.picture.height, wrapEm = wrapEm)
        }
        val host = JbTextLooks.host() ?: throw HandsException("TitleScreen's looks aren't there on this phone; plain letters work.")
        return JoybotAsk.answer<Pair<Bitmap, TextRecipe>>(60) { _, done ->
            host.render(context, look, words, px.coerceIn(TextRecipe.MIN_PX, TextRecipe.MAX_PX)) { picture, drawnPx ->
                done(picture?.let { it to TextRecipe(words, look = look, letterPx = drawnPx, w = it.width, h = it.height) })
            }
        } ?: throw HandsException("The words couldn't be drawn in that look.")
    }
}
