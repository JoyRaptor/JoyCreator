package cc.joycreator.joybrush.android

import android.app.Activity
import android.os.Handler
import android.os.Looper
import cc.joycreator.joybrush.android.library.DrawingLibrary
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.chrome.ToolMemory
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.NewFrame
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import cc.joycreator.joybrush.core.guide.GuideSettings
import cc.joycreator.joybrush.core.layers.LayerState
import java.util.Locale
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** What the open JoyBrush screen lends Joybot's hands. The screen implements it; every member runs on the UI thread. */
interface JoybotEnv {
    val canvas: JbCanvasView
    fun ready(): Boolean
    fun brushes(): List<BrushPreset>
    fun tools(): ToolMemory
    fun setTools(next: ToolMemory)
    fun colourChanged()
    fun selectedBoardId(): String?
    fun drawingName(): String?

    // BOT4-b (12-09): the rest of the top bar. Defaults say "not here" so another screen can lend hands without them.
    /** Whether the top bar's Undo / Redo would do anything now (guide edits count, as on the buttons). */
    fun canUndo(): Boolean = false
    fun canRedo(): Boolean = false
    /** What the next Undo (or Redo) press is about, in a few words (null = no plain name), and the request that made it. Any thread. */
    fun nextStep(redo: Boolean, done: (words: String?, token: String?) -> Unit) = done(null, null)
    /** The guides on now, and putting new ones on exactly as the Guides menu does (one Undo step, remembered). */
    fun guides(): GuideSettings = GuideSettings.NONE
    fun setGuides(next: GuideSettings) { throw HandsException("Guides can't be changed here.") }
    /** The screen's own placement for a guide launch name (perspective-2, ruler, isometric), or null. */
    fun launchGuide(name: String): GuideSettings? = null
    /** The paper was changed through the canvas: autosave clock, sheet previews. */
    fun paperChanged() {}
    /** Starts "Send to Studio" for the whole drawing as the Export menu does; null = started, else why not. */
    fun sendToStudio(): String? = "Send to Studio isn't available here."
    /**
     * Starts the board export sheet's own "Send to Studio" / "Open in SpriteLab" for one board (an animation goes as a sprite
     * sheet with its frames and speed); [board] = its name, null = the board open now or the only animation. Answers what was
     * sent, or throws why not.
     */
    @Throws(HandsException::class)
    fun sendBoard(board: String?, spriteLab: Boolean): String = throw HandsException("Boards can't be sent from here.")
    /** The Select tool (its row's own one-step actions), or null before the screen made it. */
    fun selectTool(): cc.joycreator.joybrush.androidkit.select.SelectTool? = null
    /** A fresh line id (Duplicate), as the Select row makes them. */
    fun newLineId(): String = UUID.randomUUID().toString()
    /** "Make editable lines" on the paint inside [loop] (document px); false when Select isn't ready. [report] answers later. */
    fun traceToLines(loop: List<cc.joycreator.joybrush.core.shape.Pt>, keepPaint: Boolean, report: (String, Boolean) -> Unit): Boolean = false
    /** Whether the brush in hand can keep its strokes as editable lines (its "Editable lines" switch can be on). */
    fun brushCanMakeLines(): Boolean = false
    /** A PNG of [region] (document px; null = the painted part) as the Export menu draws it; [done] answers on any thread. */
    fun regionPicture(region: cc.joycreator.joybrush.core.doc.RectPx?, paper: Boolean, done: (ByteArray?, String?) -> Unit) {
        done(null, "Pictures of the drawing can't be made here.")
    }
    /** Select's own Paste for a picture Joybot made into paint; null = it went down, else why not. */
    fun pastePicture(clip: cc.joycreator.joybrush.androidkit.select.PaintClip): String? = "Pictures can't be put on this canvas."

    // P064 (12-10): the brush maker. Defaults say "not here" so another screen can lend hands without them.
    /** The slider positions saved for brush [id] (the settings sheet's tuning), empty when it is as shipped. */
    fun tuningOf(id: String): Map<String, Float> = emptyMap()
    /** Saves brush [id]'s slider positions exactly as the settings sheet does (the tool in hand redraws with them). */
    fun setTuning(id: String, positions: Map<String, Float>) { throw HandsException("Brushes can't be tuned here.") }
    /** The tip pictures [p] needs to be drawn, or null when it needs none. */
    fun brushImages(p: BrushPreset): cc.joycreator.joybrush.core.brush.FrozenBrushPngs? =
        if (cc.joycreator.joybrush.core.brush.BrushAssetPaths.required(p).isNotEmpty()) canvas.brushPngs?.invoke(p) else null
    /** Saves [p] as a new brush of the person's own with tip [images]; [done] answers the brush as saved, or null and why. */
    fun saveBrush(p: BrushPreset, images: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?, done: (BrushPreset?, String?) -> Unit) {
        done(null, "New brushes can't be saved here.")
    }

    // JB-FINGERS: what fingers and the pen do. Null, false, empty: this screen has none.
    /** Does what [words] ask of the finger and pen settings ("switch to present", "lock turning") and answers the sentence to
     *  say; null when they are about something else. No AI needed. */
    fun fingers(words: String): cc.joycreator.joybrush.android.fingers.FingerAnswer? = null
    /** What [fingers] would answer; changes nothing. */
    fun fingersWould(words: String): cc.joycreator.joybrush.android.fingers.FingerAnswer? = null
    /** The newest change of those settings; 0: none to put back. */
    fun fingersUndoId(): Long = 0L
    /** Puts change [id] back; false when it is not the newest any more. */
    fun fingersUndo(id: Long): Boolean = false
    /** Every mode's name, always in the same order, and the one that is on. */
    fun fingerModes(): List<String> = emptyList()
    fun fingerMode(): String? = null
    /**
     * JoyBrush's own rows (its settings, files and page) as a part of Joybot's chat (BOT-g1), with the group called [open] unfolded
     * (null: none). [show]: show them again with this group; [close]: put the chat away. Null: this screen has none.
     */
    fun menu(open: String?, show: (String?) -> Unit, close: () -> Unit): android.view.View? = null
}

/** Joybot said something the person's screen could not do; [message] is the sentence to say back. */
class HandsException(message: String) : Exception(message)

/**
 * Joybot's hands in JoyBrush (the app-wide action family "joybrush" calls these). Everything goes through the same canvas calls the
 * buttons use, so a layer made here is a layer made by hand: refusals are the screen's own sentences, undo is the screen's undo.
 * One request is one Undo press ([JbCanvasView.beginUndoGroup]). The commands are plain words, parsed here so the model writes
 * "hide Sketch" rather than a structure. Callable from any thread.
 */
object JoybotHands {
    @Volatile private var env: JoybotEnv? = null
    private val ui = Handler(Looper.getMainLooper())

    @JvmStatic fun attach(e: JoybotEnv) { env = e }
    @JvmStatic fun detach(e: JoybotEnv) { if (env === e) env = null }
    @JvmStatic fun isOpen(): Boolean = env != null

    /** The drawings in the library (any time; no screen needed). */
    @JvmStatic
    fun drawings(app: android.content.Context): String {
        val all = DrawingLibrary.list(app)
        if (all.isEmpty()) return "No drawings yet."
        val open = env?.drawingName()
        val sb = StringBuilder("${all.size} drawing${if (all.size == 1) "" else "s"}, newest first:\n")
        for (d in all) sb.append(if (d.name == open) "★ " else "• ").append(d.name).append('\n')
        sb.append(if (open != null) "★ = open now." else "None is open (open_room joybrush).")
        return sb.toString()
    }

    @JvmStatic @Throws(HandsException::class) fun describe(): String = onUi { e -> describe(e) }

    /**
     * The drawing's STRUCTURE for Joybot's revision guard (BOT3-c): which drawing, page size, layers in order, boards and
     * frames in order, and how many editable lines the painted-on layer holds — what layer numbers, frame numbers and
     * "last N lines" depend on. Paint, colours and opacity are left out (a brush stroke doesn't make Joybot's numbers wrong).
     * Null when JoyBrush isn't open or ready (then nothing is checked). A read only: no undo group, no settle wait.
     */
    @JvmStatic
    fun shape(): String? = readNow { e -> shapeOf(e) }

    private fun shapeOf(e: JoybotEnv): String {
        val c = e.canvas
        val sb = StringBuilder(256)
        sb.append(e.drawingName()).append('|').append(c.pageWidth).append('x').append(c.pageHeight).append("|L")
        for (l in c.layers.layers) sb.append(l.id).append(',')
        sb.append("|B")
        for (b in c.boardDocument?.boards.orEmpty()) {
            sb.append(b.id).append(':')
            for (f in b.frames) sb.append(f.id).append(',')
            sb.append(';')
        }
        sb.append("|n").append(c.layers.activeId).append('=').append(e.selectTool()?.benchActiveLines()?.size ?: -1)
        return sb.toString()
    }

    /**
     * The drawing's REVISION for a picture job (BOT4-d): "<drawing name>\n<edit stamp>\n<structure>". The edit stamp is
     * this canvas's identity and its content counter (boardContentRevision: every stroke, Undo and Redo moves it), so
     * any paint change, and reopening the drawing, reads as a change; the structure is [shape]'s. Paper changes are not
     * counted (a picture put on its own layer can't overwrite paper). Null when JoyBrush isn't open or ready. A read only.
     */
    @JvmStatic
    fun revision(): String? = readNow { e ->
        val c = e.canvas
        "${e.drawingName() ?: ""}\n${System.identityHashCode(c)}:${c.boardContentRevision}\n${shapeOf(e)}"
    }

    /**
     * The selection's bounding box as [picture]'s region ("x,y w,h", percent of the page), or null when nothing is
     * selected by a loop (a tapped line has no loop; the caller then takes the painted part). A read only.
     */
    @JvmStatic
    fun selectionBox(): String? = readNow { e ->
        val loop = when (val s = e.selectTool()?.selection) {
            is cc.joycreator.joybrush.core.select.SelectionState.Pixels -> s.loop
            is cc.joycreator.joybrush.core.select.SelectionState.Lines -> s.loop
            else -> null
        }
        if (loop == null || loop.size < 3) null else {
            val p = e.canvas.pageRect
            val w = p.w.toDouble(); val h = p.h.toDouble()
            val x0 = (loop.minOf { it.x } - p.x).coerceIn(0.0, w); val x1 = (loop.maxOf { it.x } - p.x).coerceIn(0.0, w)
            val y0 = (loop.minOf { it.y } - p.y).coerceIn(0.0, h); val y1 = (loop.maxOf { it.y } - p.y).coerceIn(0.0, h)
            if (x1 - x0 < 2 || y1 - y0 < 2) null
            else String.format(Locale.US, "%.3f,%.3f %.3f,%.3f", x0 / w * 100, y0 / h * 100, (x1 - x0) / w * 100, (y1 - y0) / h * 100)
        }
    }

    /**
     * JB-FINGERS: a finger or pen setting asked for in words, done at once, with what to answer and to undo; null: they are
     * not about that (or JoyBrush isn't open). A mode's exact name always switches to it. For orders, not questions.
     */
    @JvmStatic fun fingers(words: String): cc.joycreator.joybrush.android.fingers.FingerAnswer? = readNow { it.fingers(words) }
    /** The sentence [fingers] would answer, with nothing changed; null: not about that. */
    @JvmStatic fun fingersWould(words: String): String? = readNow { it.fingersWould(words)?.said }
    /** The newest finger or pen change (0: none), and putting it back. False when it is not the newest any more, or the
     *  person has changed a setting by hand since: an old card never overwrites a newer choice. Apart from the drawing's Undo. */
    @JvmStatic fun fingersUndoId(): Long = readNow { it.fingersUndoId() } ?: 0L
    @JvmStatic fun fingersUndo(id: Long): Boolean = readNow { it.fingersUndo(id) } ?: false
    @JvmStatic fun fingersUndo(): Boolean = fingersUndo(fingersUndoId())
    /** The modes' names in an order that never changes, and the one that is on (null: JoyBrush isn't open). */
    @JvmStatic fun fingerModes(): List<String> = readNow { it.fingerModes() } ?: emptyList()
    @JvmStatic fun fingerMode(): String? = readNow { it.fingerMode() }
    /** What [fingers] understands, a line each. */
    @JvmStatic fun fingerPhrases(): String = cc.joycreator.joybrush.core.input.FingerWords.PHRASES.joinToString("\n")
    /** JoyBrush's own rows for the chat ([JoybotEnv.menu]); null when JoyBrush isn't open. On the UI thread. */
    @JvmStatic fun menu(open: String?, show: java.util.function.Consumer<String?>, close: Runnable): android.view.View? =
        readNow { it.menu(open, { g -> show.accept(g) }, { close.run() }) }

    /** [block] on the UI thread against an open, ready screen; null when there is none, it throws, or it takes over 5 s. */
    private fun <T : Any> readNow(block: (JoybotEnv) -> T?): T? {
        val out = AtomicReference<T?>(null)
        val latch = CountDownLatch(1)
        val run = Runnable {
            try {
                val e = env
                if (e != null && e.ready()) out.set(block(e))
            } catch (t: Throwable) {
                out.set(null)
            } finally {
                latch.countDown()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) run.run() else ui.post(run)
        return if (latch.await(5, TimeUnit.SECONDS)) out.get() else null
    }

    /** Layer commands, one per line. [token] is the request: its changes are one Undo. */
    @JvmStatic @Throws(HandsException::class) fun layers(lines: List<String>, token: String?): String = onUi(token) { e -> layerLines(e, lines) }

    @JvmStatic @Throws(HandsException::class) fun frames(lines: List<String>, token: String?): String = onUi(token) { e -> frameLines(e, lines) }

    @JvmStatic @Throws(HandsException::class)
    fun brush(brush: String?, argb: Int?, size: Double?, opacityPct: Double?, token: String?): String =
        onUi(token, group = false) { e -> setBrush(e, brush, argb, size, opacityPct) }

    /** Shapes, one per line: "line 10,10 90,90", "rect x,y w,h", "ellipse cx,cy rx,ry", "polyline x,y x,y …", "polygon …". Percent of the page. */
    @JvmStatic @Throws(HandsException::class)
    fun draw(shapes: List<String>, layer: String?, token: String?): String = draw(shapes, layer, false, token)

    /** [asLines]: keep the strokes as editable lines (P111), whatever the brush's own switch says; refused when the brush can't. */
    @JvmStatic @Throws(HandsException::class)
    fun draw(shapes: List<String>, layer: String?, asLines: Boolean, token: String?): String = onUi(token) { e ->
        val c = e.canvas
        if (!asLines) return@onUi drawShapes(e, shapes, layer)
        if (c.editableLines) return@onUi drawShapes(e, shapes, layer) + " They are editable lines."   // the brush's own line switch is on
        if (!e.brushCanMakeLines()) {
            val liners = e.brushes().filter { BrushLinePreferences.canSwitch(it) }.take(6).joinToString { it.name }
            throw HandsException("The brush in hand paints pixels and can't make editable lines. Pick a line brush first (joybrush_brush)" +
                (if (liners.isNotEmpty()) ", for example: $liners" else "") + ", then draw again.")
        }
        c.editableLines = true
        try { drawShapes(e, shapes, layer) + " They are editable lines." } finally { c.editableLines = false }
    }

    /**
     * Undo or Redo [steps] presses (1-20), each the top bar's own button, waiting for each to settle. Stops early when there is
     * nothing left and says so. Never grouped: it walks the history the buttons walk.
     */
    @JvmStatic @Throws(HandsException::class)
    fun history(undo: Boolean, steps: Int): String {
        val want = steps.coerceIn(1, 20)
        var done = 0
        for (i in 0 until want) {
            val pressed = onUi(group = false) { e ->
                if (e.canvas.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
                if (if (undo) e.canUndo() else e.canRedo()) { if (undo) e.canvas.undo() else e.canvas.redo(); true } else false
            }
            if (!pressed) break
            done++
        }
        val word = if (undo) "Undo" else "Redo"
        return when {
            done == 0 -> "Nothing to ${word.lowercase(Locale.US)}."
            done < want -> "Pressed $word $done time${if (done == 1) "" else "s"}; there was nothing more to ${word.lowercase(Locale.US)}."
            else -> "Pressed $word $done time${if (done == 1) "" else "s"}."
        }
    }

    /** What the next Undo (or Redo) press takes. [words] null: it has no plain name. [joybots]: one of his requests made it. */
    class NextStep(@JvmField val words: String?, @JvmField val joybots: Boolean)

    /** The step a press of Undo (or Redo) would take, or null when there is none. A read only. */
    @JvmStatic @Throws(HandsException::class)
    fun nextStep(redo: Boolean): NextStep? {
        val answer = AtomicReference(NextStep(null, false))
        val done = CountDownLatch(1)
        val any = onUi(group = false) { e ->
            if (e.canvas.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
            (if (redo) e.canRedo() else e.canUndo()).also { any ->
                if (any) e.nextStep(redo) { words, token ->
                    // a picture brought in and words put down are one press too, by the person's own hand
                    answer.set(NextStep(words, token != null && !token.startsWith("import-pictures-") && !token.startsWith("text-place-")))
                    done.countDown()
                }
            }
        }
        if (!any) return null
        done.await(5, TimeUnit.SECONDS)
        return answer.get()
    }

    /** Guide lines ([JoybotSetup.guides]): symmetry, radial, grid, perspective, ruler, off, clear. One Undo step. */
    @JvmStatic @Throws(HandsException::class)
    fun guides(lines: List<String>): String = onUi(group = false) { e ->
        val c = e.canvas
        val (next, said) = JoybotSetup.guides(e.guides(), lines, c.pageRect) { e.launchGuide(it) }
        e.setGuides(next)
        "Guides: " + said.joinToString(", ") + ". " + JoybotSetup.guidesInWords(e.guides())
    }

    /** Paper lines ([JoybotSetup.paper]). The change is one Undo step, as a visit to the Paper sheet is. */
    @JvmStatic @Throws(HandsException::class)
    fun paper(lines: List<String>, token: String?): String = onUi(token) { e ->
        val c = e.canvas
        if (c.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
        val cat = cc.joycreator.joybrush.androidkit.io.PaperResources.catalogue
        val before = c.documentPaper
        val (next, said) = JoybotSetup.paper(before, lines, cat)
        c.applyDocumentPaper(next)
        c.commitPaperVisit(before)
        e.paperChanged()
        "Paper now: " + said.joinToString(", ") + "."
    }

    /** The paper on now and the choices, in words. */
    @JvmStatic @Throws(HandsException::class)
    fun paperChoices(): String = onUi(group = false) { e ->
        JoybotSetup.paperInWords(e.canvas.documentPaper, cc.joycreator.joybrush.androidkit.io.PaperResources.catalogue)
    }

    /** Sends the whole drawing to Studio as one picture, the Export menu's own way (Studio asks where it goes). */
    @JvmStatic @Throws(HandsException::class)
    fun sendToStudio(): String = onUi(group = false) { e ->
        e.sendToStudio()?.let { throw HandsException(it) }
        "Sending the whole drawing to Studio as a picture; Studio opens and asks where it goes."
    }

    /** BOT4-c: one board (an animation as a sprite sheet) to Studio or SpriteLab, the board export sheet's own way. */
    @JvmStatic @Throws(HandsException::class)
    fun sendBoard(board: String?, spriteLab: Boolean): String = onUi(group = false) { e ->
        if (e.canvas.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
        e.sendBoard(board, spriteLab)
    }

    /**
     * Select commands, one per line, on the editable LINES of the layer being painted on (the Select tool's own actions, each
     * the one step its row button makes; the whole request is one Undo). See [JoybotSelect].
     */
    @JvmStatic @Throws(HandsException::class)
    fun select(lines: List<String>, token: String?): String = onUi(token) { e ->
        if (e.canvas.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
        val tool = e.selectTool() ?: throw HandsException("The Select tool isn't ready yet; try again in a moment.")
        JoybotSelect.run(tool, lines, e.canvas.pageRect, e.brushes(), e::newLineId)
    }

    /** A picture of the drawing for another room (BOT4-c). PNG bytes and the drawing's name for the file. */
    class Picture(val png: ByteArray, val name: String, val widthPx: Int, val heightPx: Int)

    /**
     * The drawing, or [box] of it ("x,y w,h", percent of the page; null or "all" = the painted part), as the PNG the
     * Export menu makes (transparent unless [paper]). Waits for the snapshot; changes nothing.
     */
    @JvmStatic @Throws(HandsException::class)
    fun picture(box: String?, paper: Boolean): Picture {
        val answer = AtomicReference<Pair<ByteArray?, String?>?>(null)
        val done = CountDownLatch(1)
        val size = IntArray(2)
        var name = "Drawing"
        onUi(group = false) { e ->
            val c = e.canvas
            if (c.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
            name = e.drawingName() ?: "Drawing"
            val region = if (box.isNullOrBlank() || box.trim().equals("all", true)) null else {
                val n = Regex("-?\\d+(?:\\.\\d+)?").findAll(box).map { it.value.toDouble() }.toList()
                if (n.size < 4) throw HandsException("Give the region as x,y width,height (percent of the page), or all.")
                partOf(c.pageRect, n) ?: throw HandsException("That region is empty or off the page.")
            }
            if (region != null) { size[0] = region.w; size[1] = region.h }
            e.regionPicture(region, paper) { png, why -> answer.set(png to why); done.countDown() }
        }
        if (!done.await(60, TimeUnit.SECONDS)) throw HandsException("Making the picture is taking long; try a smaller region.")
        val (png, why) = answer.get() ?: throw HandsException("The picture didn't come back.")
        if (png == null) throw HandsException(why ?: "The picture could not be made.")
        return Picture(png, name, size[0], size[1])
    }

    /** x, y, width and height in percent of [page], as document px and no further than its edges; null when next to nothing is left. */
    private fun partOf(page: cc.joycreator.joybrush.core.doc.RectPx, n: List<Double>): cc.joycreator.joybrush.core.doc.RectPx? {
        val x0 = (n[0] / 100 * page.w).toInt().coerceIn(0, page.w); val y0 = (n[1] / 100 * page.h).toInt().coerceIn(0, page.h)
        val x1 = ((n[0] + n[2]) / 100 * page.w).toInt().coerceIn(0, page.w); val y1 = ((n[1] + n[3]) / 100 * page.h).toInt().coerceIn(0, page.h)
        return if (x1 - x0 < 2 || y1 - y0 < 2) null else cc.joycreator.joybrush.core.doc.RectPx(page.x + x0, page.y + y0, x1 - x0, y1 - y0)
    }

    // ------------------------------------------------------------------ P064: the brush maker

    /** What a brush-maker request answers: the sentence, and the trial stroke as a PNG (null when it could not be drawn). */
    class BrushMade(val said: String, val trialPng: ByteArray?)

    /** A brush's advanced settings as lines Joybot can read and send back ([brush] null = the one in hand). Changes nothing. */
    @JvmStatic @Throws(HandsException::class)
    fun brushKnobs(brush: String?): String = onUi(group = false) { e ->
        val p = findBrush(e, brush)
        "“${p.name}” (${p.engine} brush) settings, each a slider 0-100% (key: label = position):\n" +
            JoybotBrushMaker.knobLines(p).joinToString("\n")
    }

    /**
     * Tunes [brush] (null = the one in hand) with settings lines, through the same saved slider positions the settings
     * sheet keeps, so the sheet's Reset to factory undoes it. Tried with a trial stroke first: a tuning that draws nothing
     * or breaks the stroke apart is refused and nothing changes.
     */
    @JvmStatic @Throws(HandsException::class)
    fun tuneBrush(brush: String?, lines: List<String>): BrushMade {
        class Plan(val p: BrushPreset, val tuned: BrushPreset, val positions: Map<String, Float>, val said: List<String>, val images: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?)
        val plan = onUi(group = false) { e ->
            val p = findBrush(e, brush)
            val s = JoybotBrushMaker.settings(p, lines)
            Plan(p, JoybotBrushMaker.apply(p, s.positions), e.tuningOf(p.id) + s.positions, s.said, e.brushImages(p))
        }
        val trial = tryOut(plan.tuned, plan.p, plan.images)
        onUi(group = false) { e -> e.setTuning(plan.p.id, plan.positions) }
        return BrushMade("Tuned “${plan.p.name}”: ${plan.said.joinToString(", ")}. I tried it first: ${trial.words}. " +
            "Its settings sheet shows the new positions; Reset to factory there puts it back.", trial.png)
    }

    /**
     * A new brush from [base] (null = the one in hand) with settings [lines] (may be empty: a copy), saved as [name] in the
     * person's brushes (Supplies/Brushes in their Joy Creator folder), tried with a trial stroke first, then put in hand.
     */
    @JvmStatic @Throws(HandsException::class)
    fun makeBrush(base: String?, lines: List<String>, name: String): BrushMade {
        class Plan(val base: BrushPreset, val made: BrushPreset, val said: List<String>, val images: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?)
        val plan = onUi(group = false) { e ->
            val b = findBrush(e, base)
            if (e.brushes().any { it.name.equals(name.trim(), true) }) throw HandsException("There is already a brush called “${name.trim()}”; pick another name.")
            val s = if (lines.any { it.isNotBlank() }) JoybotBrushMaker.settings(b, lines) else JoybotBrushMaker.Settings(emptyMap(), emptyList())
            Plan(b, JoybotBrushMaker.make(b, s.positions, name), s.said, e.brushImages(b))
        }
        val trial = tryOut(plan.made, plan.base, plan.images)
        val answer = AtomicReference<Pair<BrushPreset?, String?>?>(null)
        val done = CountDownLatch(1)
        onUi(group = false) { e -> e.saveBrush(plan.made, plan.images) { saved, why -> answer.set(saved to why); done.countDown() } }
        if (!done.await(30, TimeUnit.SECONDS)) throw HandsException("Saving the brush is taking long; look in the brush drawer in a moment.")
        val (saved, why) = answer.get() ?: throw HandsException("The brush didn't save.")
        if (saved == null) throw HandsException(why ?: "The brush couldn't be saved.")
        val inHand = onUi(group = false) { e ->
            val hit = e.brushes().firstOrNull { it.id == saved.id } ?: return@onUi false
            e.setTools(e.tools().pick(hit)); true
        }
        val changes = if (plan.said.isEmpty()) "a copy of “${plan.base.name}”" else "“${plan.base.name}” with ${plan.said.joinToString(", ")}"
        return BrushMade("Made the brush “${saved.name}”: $changes. I tried it first: ${trial.words}. It is saved with your brushes" +
            (if (inHand) " and is in hand now." else "; it appears in the brush drawer once your folder's brushes load."), trial.png)
    }

    private class Tried(val words: String, val png: ByteArray?)

    /** Draws the trial stroke for [made] (and [before], to compare; both with [images], the base brush's tip pictures), refuses a brush that fails, and keeps the picture. */
    private fun tryOut(made: BrushPreset, before: BrushPreset, images: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?): Tried {
        val (madeBmp, madeScore) = trialStroke(made, images) ?: throw HandsException("I couldn't draw a trial stroke with it, so I didn't hand it over. Try again in a moment.")
        val judged = JoybotBrushMaker.judged(made)
        val beforeScore = if (judged) trialStroke(before, images)?.let { (b, s) -> b.recycle(); s } else null
        try {
            if (judged) JoybotBrushMaker.refusal(madeScore, beforeScore)?.let { throw HandsException(it) }
            val out = java.io.ByteArrayOutputStream()
            madeBmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            return Tried(if (judged) madeScore.words() else JoybotBrushMaker.UNJUDGED, out.toByteArray())
        } finally { madeBmp.recycle() }
    }

    /** One offscreen trial stroke (the drawer preview's own renderer: never the drawing or its Undo), scored. */
    private fun trialStroke(p: BrushPreset, images: cc.joycreator.joybrush.core.brush.FrozenBrushPngs?): Pair<android.graphics.Bitmap, JoybotBrushMaker.Trial>? {
        val got = AtomicReference<android.graphics.Bitmap?>(null)
        val done = CountDownLatch(1)
        onUi(group = false) { e ->
            val request = cc.joycreator.joybrush.androidkit.preview.BrushPreviewRequest.snapshot(p, TRIAL_W, TRIAL_H,
                cc.joycreator.joybrush.androidkit.preview.BrushPreviewStyle(), pngs = images)
            e.canvas.renderBrushPreview(request) { bmp -> got.set(bmp); done.countDown() }
        }
        if (!done.await(15, TimeUnit.SECONDS)) return null
        val bmp = got.get() ?: return null
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        return bmp to JoybotBrushMaker.score(px, bmp.width, bmp.height)
    }

    private const val TRIAL_W = 480
    private const val TRIAL_H = 160

    /** A brush by id, name or a part of its name only it has; null or blank = the brush in hand. */
    private fun findBrush(e: JoybotEnv, brush: String?): BrushPreset {
        val all = e.brushes()
        if (brush.isNullOrBlank()) {
            val id = e.tools().current?.brushId
            return all.firstOrNull { it.id == id } ?: throw HandsException("No brush is in hand; name one.")
        }
        val r = brush.trim().lowercase(Locale.US)
        return all.firstOrNull { it.id.lowercase(Locale.US) == r || it.name.lowercase(Locale.US) == r }
            ?: all.filter { it.name.lowercase(Locale.US).contains(r) }.let { m ->
                if (m.size > 1) throw HandsException("Several brushes match “$brush”: ${m.joinToString { it.name }}.")
                m.firstOrNull()
            }
            ?: throw HandsException("No brush is called “$brush”. Brushes: ${all.joinToString { it.name }}.")
    }

    /**
     * A picture (from the Library) into the drawing (BOT4-c): on a NEW layer named [name], fitted inside [box] ("x,y w,h",
     * percent of the page; null = the whole page) without stretching, never enlarged, put down by Select's own Paste: it
     * stays selected, so joybrush_select can move or scale it, and "none" settles it. The layer and the paste are one Undo.
     */
    @JvmStatic @Throws(HandsException::class)
    fun placePicture(picture: android.graphics.Bitmap, name: String, box: String?, token: String?): String = onUi(token) { e ->
        val c = e.canvas
        if (c.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
        val page = c.pageRect
        val region = if (box.isNullOrBlank() || box.trim().equals("all", true)) null else {
            val n = Regex("-?\\d+(?:\\.\\d+)?").findAll(box).map { it.value.toDouble() }.toList()
            if (n.size < 4) throw HandsException("Give the place as x,y width,height (percent of the page), or all.")
            partOf(page, n) ?: throw HandsException("That place is empty or off the page.")
        }
        val at = JoybotPaste.place(picture.width, picture.height, page.w, page.h, region ?: page)
        val sized = if (at.w == picture.width && at.h == picture.height) picture
            else android.graphics.Bitmap.createScaledBitmap(picture, at.w, at.h, true)
        val px = IntArray(at.w * at.h)
        sized.getPixels(px, 0, at.w, 0, 0, at.w, at.h)
        if (sized !== picture) sized.recycle()
        val clip = JoybotPaste.clip(px, at.w, at.h, at) ?: throw HandsException("That picture is completely see-through; there is nothing to put down.")
        if (!c.addLayer()) throw HandsException("No room for another layer.")
        c.renameLayer(c.activeLayerId, name)
        e.pastePicture(clip)?.let { throw HandsException(it) }
        e.selectTool()?.end()   // settled where it was put: joybrush_select works on lines, not on pasted paint
        val pct = { v: Int, of: Int -> Math.round(v * 100f / of) }
        "Put the picture on a new layer “$name”, ${at.w}×${at.h} px at ${pct(at.x - page.x, page.w)},${pct(at.y - page.y, page.h)}% of the page" +
            (if (at.w < picture.width) " (made smaller to fit)" else "") +
            ". To put it somewhere else, Undo and place it again with another place."
    }

    /**
     * Trace to editable lines: the paint inside [box] ("x,y w,h", percent of the page; null or "all" = the whole page) on the
     * layer being painted on becomes editable lines drawn with the brush in hand (a line brush), as Select's "Make editable
     * lines" does: the lines replace the paint unless [keepPaint]; one Undo step. Waits for the tracer and says what came of it.
     */
    @JvmStatic @Throws(HandsException::class)
    fun trace(box: String?, keepPaint: Boolean): String {
        val answer = AtomicReference<Pair<String, Boolean>?>(null)
        val done = CountDownLatch(1)
        onUi(group = false) { e ->
            val c = e.canvas
            if (c.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
            val page = c.pageRect
            val w = page.w.toDouble(); val h = page.h.toDouble()
            val n = Regex("-?\\d+(?:\\.\\d+)?").findAll(box.orEmpty()).map { it.value.toDouble() }.toList()
            val (left, top, bw, bh) = when {
                box.isNullOrBlank() || box.trim().equals("all", true) -> listOf(0.0, 0.0, w, h)
                n.size >= 4 -> listOf(n[0] / 100 * w, n[1] / 100 * h, n[2] / 100 * w, n[3] / 100 * h)
                else -> throw HandsException("Give the region as x,y width,height (percent of the page), or all.")
            }
            if (bw <= 0 || bh <= 0) throw HandsException("The region needs a width and a height.")
            val x = page.x + left; val y = page.y + top
            val loop = listOf(cc.joycreator.joybrush.core.shape.Pt(x, y), cc.joycreator.joybrush.core.shape.Pt(x + bw, y),
                cc.joycreator.joybrush.core.shape.Pt(x + bw, y + bh), cc.joycreator.joybrush.core.shape.Pt(x, y + bh))
            if (!e.traceToLines(loop, keepPaint) { said, _ -> answer.set(said to true); done.countDown() }) {
                throw HandsException("The Select tool isn't ready yet; try again in a moment.")
            }
        }
        if (!done.await(60, TimeUnit.SECONDS)) throw HandsException("Tracing is taking long; look at the drawing in a moment.")
        val (said, _) = answer.get() ?: throw HandsException("Tracing didn't answer.")
        if (!said.startsWith("Made ")) throw HandsException(said)
        return "$said from the paint" + (if (keepPaint) " (the paint stays under them)" else " (they replace the paint; one Undo brings it back)") +
            ". They are selected: joybrush_select can move, recolour or smooth them now."
    }

    /** True when a line of [lines] deletes something (the person's yes is owed first). */
    @JvmStatic
    fun deletes(lines: List<String>): List<String> = lines.map { it.trim() }.filter { it.lowercase(Locale.US).startsWith("delete") }

    // ------------------------------------------------------------------ running on the screen

    /** What the screen refused (its own sentences) while this request ran; UI thread. */
    private val refusals = ArrayList<String>()

    private fun <T> onUi(token: String? = null, group: Boolean = true, block: (JoybotEnv) -> T): T {
        val result = AtomicReference<Any?>()
        val latch = CountDownLatch(1)
        var canvas: JbCanvasView? = null
        var oldRefused: ((String) -> Unit)? = null
        val run = Runnable {
            try {
                val e = env ?: throw HandsException("JoyBrush isn't open. Open a drawing first (open_room joybrush).")
                if (!e.ready()) throw HandsException("The drawing is still opening; try again in a moment.")
                val c = e.canvas
                canvas = c; oldRefused = c.onRefused
                refusals.clear()
                c.onRefused = { why -> refusals.add(why) }
                if (group) c.beginUndoGroup()
                try { result.set(Ok(block(e))) } finally { if (group) c.endUndoGroup(token) }
            } catch (t: Throwable) {
                result.set(Failed(t))
            } finally {
                latch.countDown()
            }
        }
        val onMain = Looper.myLooper() == Looper.getMainLooper()
        if (onMain) run.run() else ui.post(run)
        if (!latch.await(20, TimeUnit.SECONDS)) throw HandsException("JoyBrush didn't answer; try again.")
        // Work the screen queued for the drawing's own thread has run once this answers; its refusals arrive by then.
        val c = canvas
        if (c != null && !onMain && result.get() is Ok) {
            val settled = CountDownLatch(1)
            ui.post { c.ensureBoardDocument { settled.countDown() } }
            settled.await(5, TimeUnit.SECONDS)
        }
        val late = CountDownLatch(1)
        val finish = Runnable {
            if (c != null) c.onRefused = oldRefused
            if (result.get() is Ok && refusals.isNotEmpty()) result.set(Failed(HandsException(refusals.joinToString(" "))))
            late.countDown()
        }
        if (onMain) finish.run() else { ui.post(finish); late.await(5, TimeUnit.SECONDS) }
        return when (val r = result.get()) {
            is Ok -> @Suppress("UNCHECKED_CAST") (r.value as T)
            is Failed -> throw (r.error as? HandsException ?: HandsException("JoyBrush couldn't do that: ${r.error.message}"))
            else -> throw HandsException("JoyBrush didn't answer; try again.")
        }
    }

    private class Ok(val value: Any?)
    private class Failed(val error: Throwable)

    // ------------------------------------------------------------------ reading

    private fun describe(e: JoybotEnv): String {
        val c = e.canvas
        val sb = StringBuilder()
        sb.append("Drawing “").append(e.drawingName() ?: "untitled").append("”, ").append(c.pageWidth).append("×").append(c.pageHeight).append(" px.\n")
        val stack = c.layers
        sb.append("Layers, top to bottom (number 1 = bottom):\n")
        for ((i, l) in stack.layers.withIndex().reversed()) {
            sb.append(if (l.id == stack.activeId) "★ " else "• ").append(i + 1).append(". ").append(l.name)
            sb.append(" — ").append(if (l.visible) "shown" else "hidden").append(", ").append(Math.round(l.opacity * 100)).append("%")
            if (l.locked) sb.append(", locked")
            if (l.hasMask) sb.append(", has a mask")
            sb.append('\n')
        }
        sb.append("★ = the layer being painted on.\n")
        val doc = c.boardDocument
        val boards = doc?.boards.orEmpty()
        if (boards.isEmpty()) sb.append("No boards (animation frames need an animation board).\n")
        for (b in boards) {
            sb.append("Board “").append(b.name).append("” (").append(b.kind.name.lowercase(Locale.US)).append(")")
            if (b.kind == BoardKind.ANIMATION) {
                val at = b.frames.indexOfFirst { it.id == b.currentFrameId } + 1
                sb.append(": ").append(b.frames.size).append(" frame").append(if (b.frames.size == 1) "" else "s")
                sb.append(", on frame ").append(at).append(", ").append(b.fps.toInt()).append(" fps")
            }
            if (b.id == e.selectedBoardId()) sb.append(" ★")
            sb.append('\n')
        }
        val t = e.tools()
        val cur = t.current
        val brush = e.brushes().firstOrNull { it.id == cur?.brushId }
        sb.append("In hand: ").append(brush?.name ?: "no brush").append(", size ").append(cur?.sizePx?.let { Math.round(it) } ?: 0).append(" px, ")
            .append(Math.round((cur?.opacity ?: 1f) * 100)).append("% opacity, colour ").append(hex(c.strokeColor)).append(".\n")
        sb.append(JoybotSetup.guidesInWords(e.guides())).append('\n')
        val p = c.documentPaper
        val cat = cc.joycreator.joybrush.androidkit.io.PaperResources.catalogue
        sb.append("Paper: ").append(p.lookId?.let { id -> cat.looks.firstOrNull { it.id == id }?.name } ?: "flat ${p.color}").append(".\n")
        sb.append("Undo ").append(if (e.canUndo()) "available" else "empty").append(", redo ").append(if (e.canRedo()) "available" else "empty").append('.')
        return sb.toString()
    }

    private fun hex(argb: Int) = String.format(Locale.US, "#%06X", 0xFFFFFF and argb)

    // ------------------------------------------------------------------ layers

    private fun resolve(c: JbCanvasView, ref: String): LayerState {
        val stack = c.layers
        val r = ref.trim().trim('"', '“', '”').lowercase(Locale.US)
        if (r == "active" || r == "current" || r == "this") return stack.active
        if (r == "top") return stack.layers.last()
        if (r == "bottom" || r == "back") return stack.layers.first()
        r.toIntOrNull()?.let { n ->
            return stack.layers.getOrNull(n - 1) ?: throw HandsException("There is no layer $n; there are ${stack.layers.size}.")
        }
        stack.layers.firstOrNull { it.name.lowercase(Locale.US) == r || it.id.lowercase(Locale.US) == r }?.let { return it }
        val hits = stack.layers.filter { it.name.lowercase(Locale.US).contains(r) }
        if (hits.size == 1) return hits[0]
        if (hits.size > 1) throw HandsException("Several layers match “$ref”: ${hits.joinToString { it.name }}. Use the number.")
        throw HandsException("No layer is called “$ref”. Layers: ${stack.layers.joinToString { it.name }}.")
    }

    private fun layerLines(e: JoybotEnv, lines: List<String>): String {
        val c = e.canvas
        val done = ArrayList<String>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            done.add(layerLine(e, c, line))
            if (refusals.isNotEmpty()) throw HandsException(refusals.last())
        }
        return done.joinToString("\n")
    }

    private fun layerLine(e: JoybotEnv, c: JbCanvasView, line: String): String {
        val low = line.lowercase(Locale.US)
        val verb = low.substringBefore(' ')
        val rest = line.substring(verb.length).trim()
        when (verb) {
            "add", "new" -> {
                if (!c.addLayer()) throw HandsException("No room for another layer.")
                val name = rest.trim('"', '“', '”')
                if (name.isNotEmpty()) c.renameLayer(c.activeLayerId, name)
                return "Added layer “${c.layers.active.name}”."
            }
            "rename" -> {
                val m = Regex("(?i)^(.+?)\\s+(?:to|as)\\s+(.+)$").find(rest) ?: throw HandsException("Say it as: rename <layer> to <new name>.")
                val l = resolve(c, m.groupValues[1])
                val name = m.groupValues[2].trim().trim('"', '“', '”')
                c.renameLayer(l.id, name)
                return "Renamed “${l.name}” to “$name”."
            }
            "hide", "show" -> {
                val l = resolve(c, rest)
                c.setLayerVisible(l.id, verb == "show")
                return "${if (verb == "show") "Showing" else "Hid"} “${l.name}”."
            }
            "lock", "unlock" -> {
                val l = resolve(c, rest)
                c.setLayerLocked(l.id, verb == "lock")
                return "${if (verb == "lock") "Locked" else "Unlocked"} “${l.name}”."
            }
            "select", "paint" -> {
                val l = resolve(c, rest.removePrefix("on ").trim())
                c.selectLayer(l.id)
                return "Painting on “${l.name}”."
            }
            "opacity" -> {
                val m = Regex("(?i)^(.+?)\\s+(?:to\\s+)?(\\d+(?:\\.\\d+)?)\\s*%?$").find(rest) ?: throw HandsException("Say it as: opacity <layer> <0–100>.")
                val l = resolve(c, m.groupValues[1])
                val pct = m.groupValues[2].toDouble().coerceIn(0.0, 100.0)
                c.commitLayerOpacity(c.layers, l.id, (pct / 100.0).toFloat())
                return "“${l.name}” at ${Math.round(pct)}%."
            }
            "move" -> {
                val m = Regex("(?i)^(.+?)\\s+to\\s+(\\S+)$").find(rest) ?: throw HandsException("Say it as: move <layer> to <number|top|bottom>.")
                val l = resolve(c, m.groupValues[1])
                val n = c.layers.layers.size
                val at = when (val w = m.groupValues[2].lowercase(Locale.US)) {
                    "top", "front" -> n - 1
                    "bottom", "back" -> 0
                    else -> (w.toIntOrNull() ?: throw HandsException("“$w” isn't a position.")) - 1
                }.coerceIn(0, n - 1)
                c.moveLayer(l.id, at)
                return "Moved “${l.name}” to position ${at + 1}."
            }
            "duplicate", "copy" -> {
                val l = resolve(c, rest)
                if (!c.duplicateLayer(l.id)) throw HandsException("“${l.name}” couldn't be duplicated.")
                return "Duplicated “${l.name}”."
            }
            "delete", "remove" -> {
                val l = resolve(c, rest)
                if (!c.deleteLayer(l.id)) throw HandsException("“${l.name}” couldn't be deleted.")
                return "Deleted “${l.name}”. Undo brings it back."
            }
        }
        throw HandsException("I don't know “$line”. Layer commands: add, rename, hide, show, lock, unlock, select, opacity, move, duplicate, delete.")
    }

    /** Names of the layers a "delete" line would remove, for the question to the person. */
    @JvmStatic
    fun deleteNames(lines: List<String>): String = try {
        onUi(group = false) { e ->
            deletes(lines).joinToString(", ") { resolve(e.canvas, it.substringAfter(' ')).name.let { n -> "“$n”" } }
        }
    } catch (x: HandsException) { "that layer" }

    // ------------------------------------------------------------------ frames

    private fun animationBoard(e: JoybotEnv) = e.canvas.boardDocument?.boards.orEmpty().let { boards ->
        boards.firstOrNull { it.id == e.selectedBoardId() && it.kind == BoardKind.ANIMATION }
            ?: boards.firstOrNull { it.kind == BoardKind.ANIMATION }
    }

    private fun frameLines(e: JoybotEnv, lines: List<String>): String {
        val c = e.canvas
        val done = ArrayList<String>()
        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            done.add(frameLine(e, c, line))
            if (refusals.isNotEmpty()) throw HandsException(refusals.last())
        }
        return done.joinToString("\n")
    }

    private fun frameLine(e: JoybotEnv, c: JbCanvasView, line: String): String {
        val low = line.lowercase(Locale.US)
        val verb = low.substringBefore(' ')
        val rest = low.substringAfter(' ', "").trim()
        if (verb == "new" && rest.startsWith("board")) return newBoard(e, c, line.substringAfter("board").trim())
        val board = animationBoard(e)
            ?: throw HandsException("This drawing has no animation board yet. Make one first with: new board <name>.")
        val b = board
        when (verb) {
            "add" -> {
                val mode = when (rest.removePrefix("a ").removePrefix("frame").trim().split(' ').firstOrNull().orEmpty()) {
                    "", "blank", "empty", "new" -> NewFrame.BLANK
                    "copy", "duplicate" -> NewFrame.DUPLICATE
                    "link", "linked" -> NewFrame.LINK
                    else -> throw HandsException("add blank, add copy (duplicate of this frame) or add link.")
                }
                c.editBoards { RegionDocumentOps.addFrame(it, b.id, mode) { UUID.randomUUID().toString() } }
                return "Added a ${mode.name.lowercase(Locale.US)} frame after the current one to “${b.name}”."
            }
            "duplicate", "copy" -> {
                c.editBoards { RegionDocumentOps.addFrame(it, b.id, NewFrame.DUPLICATE) { UUID.randomUUID().toString() } }
                return "Duplicated the current frame of “${b.name}”."
            }
            "select", "go" -> {
                val n = rest.removePrefix("to").removePrefix("frame").trim().toIntOrNull() ?: throw HandsException("Which frame number?")
                val f = b.frames.getOrNull(n - 1) ?: throw HandsException("“${b.name}” has ${b.frames.size} frames.")
                c.selectBoardFrame(b.id, f.id)
                return "On frame $n of “${b.name}”."
            }
            "delete", "remove" -> {
                val n = rest.removePrefix("frame").trim().toIntOrNull()
                val f = if (n != null) b.frames.getOrNull(n - 1) ?: throw HandsException("“${b.name}” has ${b.frames.size} frames.")
                else b.frames.firstOrNull { it.id == b.currentFrameId } ?: throw HandsException("No frame is selected.")
                c.editBoards { RegionDocumentOps.deleteFrame(it, b.id, f.id) }
                return "Deleted frame ${b.frames.indexOf(f) + 1} of “${b.name}”. Undo brings it back."
            }
        }
        throw HandsException("I don't know “$line”. Frame commands: add [blank|copy|link], select <n>, delete [n], new board <name>.")
    }

    private fun newBoard(e: JoybotEnv, c: JbCanvasView, name: String): String {
        val title = name.trim('"', '“', '”').ifEmpty { "Animation" }
        val page = c.pageRect
        val side = max(64, minOf(page.w, page.h) / 2)
        val rect = cc.joycreator.joybrush.core.doc.RectPx(page.x + (page.w - side) / 2, page.y + (page.h - side) / 2, side, side)
        c.editBoards { d -> RegionDocumentOps.create(d, title, rect) { UUID.randomUUID().toString() } }
        return "Made the animation board “$title” (${side}×$side px, in the middle of the page) with one frame."
    }

    /** Names of the frame a "delete" line would remove, for the question to the person. */
    @JvmStatic
    fun deleteFrameName(lines: List<String>): String = try {
        onUi(group = false) { e ->
            val b = animationBoard(e) ?: throw HandsException("no board")
            val n = deletes(lines).firstOrNull()?.substringAfter(' ', "")?.removePrefix("frame")?.trim()?.toIntOrNull()
            val at = if (n != null) n else b.frames.indexOfFirst { it.id == b.currentFrameId } + 1
            "frame $at of “${b.name}”"
        }
    } catch (x: HandsException) { "that frame" }

    // ------------------------------------------------------------------ brush and colour

    private fun setBrush(e: JoybotEnv, brush: String?, argb: Int?, size: Double?, opacityPct: Double?): String {
        val said = ArrayList<String>()
        var tools = e.tools()
        if (!brush.isNullOrBlank()) {
            val r = brush.trim().lowercase(Locale.US)
            val all = e.brushes()
            val hit = all.firstOrNull { it.id.lowercase(Locale.US) == r || it.name.lowercase(Locale.US) == r }
                ?: all.filter { it.name.lowercase(Locale.US).contains(r) }.let { m ->
                    if (m.size > 1) throw HandsException("Several brushes match “$brush”: ${m.joinToString { it.name }}.")
                    m.firstOrNull()
                }
                ?: throw HandsException("No brush is called “$brush”. Brushes (“lines” = can draw editable lines): " +
                    all.joinToString { if (BrushLinePreferences.canSwitch(it)) "${it.name} (lines)" else it.name } + ".")
            tools = tools.pick(hit)
            said.add("brush ${hit.name}")
        }
        if (size != null) { tools = tools.withSize(size.toFloat()); said.add("size ${Math.round(tools.current?.sizePx ?: size.toFloat())} px") }
        if (opacityPct != null) {
            tools = tools.withOpacity((opacityPct / 100.0).coerceIn(0.01, 1.0).toFloat()); said.add("opacity ${Math.round(opacityPct)}%")
        }
        if (said.isNotEmpty()) e.setTools(tools)
        if (argb != null) { e.canvas.colorArgb = argb or (0xFF shl 24); e.colourChanged(); said.add("colour ${hex(argb)}") }
        if (said.isEmpty()) throw HandsException("Nothing to change: give a brush, colour, size or opacity.")
        return "Now using " + said.joinToString(", ") + "."
    }

    // ------------------------------------------------------------------ drawing

    private fun drawShapes(e: JoybotEnv, shapes: List<String>, layer: String?): String {
        val c = e.canvas
        if (c.strokeInProgress) throw HandsException("A stroke is in progress; lift the pen first.")
        if (!layer.isNullOrBlank()) c.selectLayer(resolve(c, layer).id)
        e.selectTool()?.end()   // a paint selection would keep the shape inside itself; a floating piece is put down first
        val done = ArrayList<String>()
        val page = c.pageRect                                                               // (cropped at its left or top, it does not begin at 0,0)
        var strokes = 0
        for (raw in shapes) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            for (shape in shapeStrokes(line, page.w.toFloat(), page.h.toFloat())) {
                val pts = shape.map { (x, y) -> page.x + x to page.y + y }
                if (pts.size > MAX_STROKE_POINTS || pts.any { !it.first.isFinite() || !it.second.isFinite() })
                    throw HandsException("“${line.substringBefore(' ')}” is far bigger than the page. Coordinates are percent of the page, 0 to 100.")
                if (!c.drawStrokeAsPen(pts, exact = true)) throw HandsException(refusals.lastOrNull() ?: "The stroke didn't start (is the layer locked or hidden?).")
                if (refusals.isNotEmpty()) throw HandsException(refusals.last())
                strokes++
            }
            done.add(line.substringBefore(' '))
        }
        return "Drew $strokes stroke${if (strokes == 1) "" else "s"} (${done.joinToString(", ")}) on “${c.layers.active.name}”."
    }

    /**
     * One shape line as strokes. Vector shapes (P111) come from [JoybotPaths] in percent of the page and are scaled here:
     * `svg <path data>` (several strokes when the path has several parts), `star cx,cy r points [inner]`,
     * `ngon cx,cy r sides`, `arc cx,cy r start end` (degrees clockwise from 3 o'clock).
     */
    internal fun shapeStrokes(line: String, w: Float, h: Float): List<List<Pair<Float, Float>>> {
        val kind = line.substringBefore(' ').lowercase(Locale.US)
        val rest = line.substringAfter(' ', "")
        val n = numbers(rest)
        fun scaled(p: List<Pair<Float, Float>>) = densify(p.map { (x, y) -> x / 100f * w to y / 100f * h })
        // a circle-like shape stays round on a non-square page: its radius is percent of the page WIDTH both ways
        fun ry(r: Float) = r * w / h
        try {
            return when (kind) {
                "svg" -> JoybotPaths.svg(rest).map { scaled(it) }
                "star" -> { need(n, 4, kind); listOf(scaled(JoybotPaths.star(n[0], n[1], n[2], n[3].toInt(), n.getOrElse(4) { 0.45f }, ry(n[2])))) }
                "ngon", "regular" -> { need(n, 4, kind); listOf(scaled(JoybotPaths.regular(n[0], n[1], n[2], n[3].toInt(), ry(n[2])))) }
                "arc" -> { need(n, 5, kind); listOf(scaled(JoybotPaths.arc(n[0], n[1], n[2], n[3], n[4], ry(n[2])))) }
                else -> listOf(shapePoints(line, w, h))
            }
        } catch (x: JoybotPaths.PathError) {
            throw HandsException(x.message ?: "I couldn't read that shape.")
        }
    }

    /** The most points one drawn shape may take: about twenty times round the biggest page. */
    private const val MAX_STROKE_POINTS = 60_000

    private fun numbers(s: String): List<Float> =
        Regex("-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][-+]?\\d+)?").findAll(s).map { it.value.toFloat() }.toList()

    /** One shape as document-pixel points, ~every 5 px along it. Coordinates are percent of the page (0–100). */
    private fun shapePoints(line: String, w: Float, h: Float): List<Pair<Float, Float>> {
        val kind = line.substringBefore(' ').lowercase(Locale.US)
        val n = numbers(line.substringAfter(' ', ""))
        fun px(x: Float) = x / 100f * w
        fun py(y: Float) = y / 100f * h
        val corners: List<Pair<Float, Float>> = when (kind) {
            "line" -> { need(n, 4, kind); listOf(px(n[0]) to py(n[1]), px(n[2]) to py(n[3])) }
            "rect", "rectangle", "box" -> {
                need(n, 4, kind)
                val x = px(n[0]); val y = py(n[1]); val rw = px(n[2]); val rh = py(n[3])
                listOf(x to y, x + rw to y, x + rw to y + rh, x to y + rh, x to y)
            }
            "ellipse", "circle" -> {
                need(n, 3, kind)
                val cx = px(n[0]); val cy = py(n[1])
                val rx = px(n[2]); val ry = if (n.size > 3) py(n[3]) else rx
                if (kotlin.math.abs(rx) + kotlin.math.abs(ry) > 100_000f) throw HandsException("“$kind” is far bigger than the page. Sizes are percent of the page, 0 to 100.")
                val steps = max(24, (PI * (kotlin.math.abs(rx) + kotlin.math.abs(ry)) / 5f).toInt())
                return (0..steps).map { i -> val a = 2 * PI * i / steps; (cx + rx * cos(a)).toFloat() to (cy + ry * sin(a)).toFloat() }
            }
            "polyline", "path", "polygon" -> {
                if (n.size < 4 || n.size % 2 != 0) throw HandsException("“$kind” needs pairs of x,y numbers.")
                val p = (0 until n.size / 2).map { px(n[2 * it]) to py(n[2 * it + 1]) }
                if (kind == "polygon") p + p[0] else p
            }
            else -> throw HandsException("I can draw: line, rect, ellipse (circle), polyline, polygon, star, ngon, arc, svg (path data). Not “$kind”.")
        }
        return densify(corners)
    }

    private fun need(n: List<Float>, count: Int, kind: String) {
        if (n.size < count) throw HandsException("“$kind” needs $count numbers (percent of the page).")
    }

    private fun densify(corners: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
        val out = ArrayList<Pair<Float, Float>>()
        out.add(corners[0])
        for (i in 1 until corners.size) {
            val (ax, ay) = corners[i - 1]; val (bx, by) = corners[i]
            val d = kotlin.math.hypot((bx - ax).toDouble(), (by - ay).toDouble()).toFloat()
            if (!(d < 5f * MAX_STROKE_POINTS) || out.size > MAX_STROKE_POINTS) throw HandsException("That shape is far bigger than the page. Coordinates are percent of the page, 0 to 100.")
            val steps = max(1, (d / 5f).toInt())
            for (s in 1..steps) out.add((ax + (bx - ax) * s / steps) to (ay + (by - ay) * s / steps))
        }
        return out
    }
}
