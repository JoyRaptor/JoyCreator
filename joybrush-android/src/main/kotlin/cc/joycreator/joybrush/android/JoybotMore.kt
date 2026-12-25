package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.android.board.BoardRuntimeController
import cc.joycreator.joybrush.android.text.TextTool
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.JbDocument
import cc.joycreator.joybrush.core.select.ColourAdjust
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** The rest of the JoyBrush screen Joybot's newer hands use (paint, boards, words, exports): the screen is both this and [JoybotEnv]. */
interface JoybotMore {
    val boards: BoardRuntimeController?
    fun textTool(): TextTool
    /** Lets go of whatever is selected; a floating piece is put down. */
    fun settle()
    /** Select's Adjust colour on what is selected, as ONE step. */
    fun adjustSelection(adj: ColourAdjust)
    /** The brush in hand keeps its strokes as editable lines, or paints pixels. */
    fun keepLines(on: Boolean)
    /** Smoothing 0..1 of every stroke; null = each brush's own again. */
    fun smoothing(amount: Float?)
    /** The person's colour sets changed on disk: the colour wheel reads them again. */
    fun colourSetsChanged()
    /**
     * The Export menu, by name: png, jpeg, webp, svg, psd, ora of [board] (null: the selected one, or the page) or of the
     * [whole] drawing; gif, frames, sheet of an animation board. Into the Joy Creator folder when the person exports there,
     * else Android's save screen opens for them. What happens now, in words.
     */
    fun export(kind: String, whole: Boolean, board: Board?, paper: Boolean?): String
}

/** What [JoybotLayers], [JoybotPaint], [JoybotFrames], [JoybotBoards] and [JoybotWords] share. */
internal object JoybotAsk {
    fun more(e: JoybotEnv): JoybotMore = e as? JoybotMore ?: throw HandsException("That isn't available on this screen.")

    /** Starts [start] on the screen's thread and waits for the one answer it gives there; null when none came in time. Not the main thread. */
    fun <T : Any> answer(seconds: Long = 20, start: (JoybotEnv, (T?) -> Unit) -> Unit): T? {
        val out = AtomicReference<T?>()
        val latch = CountDownLatch(1)
        JoybotHands.onUi(null, group = false) { e -> start(e) { out.set(it); latch.countDown() } }
        return if (latch.await(seconds, TimeUnit.SECONDS)) out.get() else null
    }

    fun numbers(s: String): List<Float> = Regex("-?(?:\\d+(?:\\.\\d+)?|\\.\\d+)").findAll(s).map { it.value.toFloat() }.toList()

    fun colours(s: String): List<Int> = Regex("#([0-9a-fA-F]{6})\\b").findAll(s).map { it.groupValues[1].toInt(16) or (0xFF shl 24) }.toList()

    /** [s] without its colours, so their digits are not read as numbers. */
    fun plain(s: String): String = s.replace(Regex("#[0-9a-fA-F]+"), " ")

    fun unquote(s: String): String = s.trim().trim('"', '“', '”').trim()

    fun onOff(s: String): Boolean? = when (s.trim().lowercase(Locale.US)) {
        "", "on", "yes", "true" -> true
        "off", "no", "false" -> false
        else -> null
    }

    /** The board the words [ref] mean; blank: the selected one, or the only one [fits]. */
    fun board(doc: JbDocument, selected: String?, ref: String, fits: (Board) -> Boolean = { true }): Board {
        val all = doc.boards
        val names = all.joinToString { "“${it.name}”" }
        val q = unquote(ref).lowercase(Locale.US)
        if (q.isEmpty() || q == "this" || q == "selected") {
            return all.firstOrNull { it.id == selected && fits(it) } ?: all.filter(fits).singleOrNull()
                ?: throw HandsException("Which board? Boards: $names.")
        }
        all.firstOrNull { it.name.lowercase(Locale.US) == q }?.let { return it }
        val hits = all.filter { it.name.lowercase(Locale.US).contains(q) }
        return hits.singleOrNull() ?: throw HandsException(
            if (hits.isEmpty()) "No board is called “${unquote(ref)}”. Boards: $names." else "Several boards match “${unquote(ref)}”: ${hits.joinToString { it.name }}.")
    }

    fun pct(f: Float): String = if (f == f.toInt().toFloat()) f.toInt().toString() else "%.1f".format(Locale.US, f)
}
