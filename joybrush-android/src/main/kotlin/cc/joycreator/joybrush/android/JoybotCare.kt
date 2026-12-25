package cc.joycreator.joybrush.android

import android.content.Context
import android.os.Looper
import cc.joycreator.joybrush.android.chrome.BrushMarks
import cc.joycreator.joybrush.android.library.PaletteEdits
import cc.joycreator.joybrush.android.library.SuppliesPalettes
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.media.WETNESS
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.android.JoyFolderHome
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Joybot's hands on how brushes behave (back to factory, stars, smoothing, editable lines, water) and on the person's own colour sets. None of
 * it is a step of the drawing, so every change brings its own way back ([Done]). Not for the main thread.
 */
object JoybotCare {

    /** What was done. [noun] names the Undo ("smoothing"); null when nothing changed. [now] tells whether the person changed it since. */
    class Done(@JvmField val said: String, @JvmField val noun: String?, private val now: () -> String?, private val back: () -> String) {
        fun now(): String? = now.invoke()
        @Throws(HandsException::class) fun back(): String = back.invoke()
    }

    private fun nothing(said: String) = Done(said, null, { null }, { said })

    // ------------------------------------------------------------------ brushes

    const val BRUSH_KNOWN = "reset [brush], star [brush], unstar [brush], smoothing <0-100>|own, editable lines on|off, water <0-100>|refill"

    @JvmStatic @Throws(HandsException::class)
    fun brush(context: Context, line: String): Done {
        offMain()
        val low = line.trim().lowercase(Locale.US)
        val verb = low.substringBefore(' ')
        val rest = line.trim().substringAfter(' ', "").trim()
        return when (verb) {
            "reset" -> {
                val (p, was) = JoybotHands.onUi(null, group = false) { e -> JoybotHands.findBrush(e, rest).let { it to e.tuningOf(it.id) } }
                if (was.isEmpty()) nothing("“${p.name}” is as it came already.")
                else { tune(p, emptyMap()); tuned(p, was, "“${p.name}” is as it came again.", "reset of “${p.name}”") }
            }
            "star", "unstar", "favourite", "favorite" -> {
                val p = JoybotHands.onUi(null, group = false) { e -> JoybotHands.findBrush(e, rest) }
                val marks = BrushMarks(context)
                val on = verb != "unstar"
                if (marks.isStarred(p.id) == on) nothing("“${p.name}” ${if (on) "has a star already" else "has no star"}.")
                else {
                    marks.toggleStar(p.id)
                    Done(if (on) "Starred “${p.name}”: it stays at the top of your brushes." else "Took the star off “${p.name}”.", "star on “${p.name}”".takeIf { on } ?: "missing star on “${p.name}”",
                        { marks.isStarred(p.id).toString() }, { marks.toggleStar(p.id); "“${p.name}” ${if (on) "has no star again" else "has its star again"}." })
                }
            }
            "smoothing" -> smoothing(rest.lowercase(Locale.US))
            "editable", "lines" -> {
                val on = JoybotAsk.onOff(rest.lowercase(Locale.US).removePrefix("lines")) ?: throw HandsException("Say it as: editable lines on, or editable lines off.")
                lines(on)
            }
            "water" -> water(rest.lowercase(Locale.US))
            else -> throw HandsException("I don't know “$line”. Brush commands: $BRUSH_KNOWN.")
        }
    }

    /** The brush named [brush] (null: in hand) with the slider positions it has now, so a tuning can be taken back; null when there is none. */
    @JvmStatic
    fun tuningNow(brush: String?): Done? = try {
        val (p, was) = JoybotHands.onUi(null, group = false) { e -> JoybotHands.findBrush(e, brush).let { it to e.tuningOf(it.id) } }
        tuned(p, was, "", "tuning of “${p.name}”")
    } catch (_: HandsException) { null }

    private fun tune(p: BrushPreset, to: Map<String, Float>) = JoybotHands.onUi(null, group = false) { e -> e.setTuning(p.id, to) }

    private fun tuned(p: BrushPreset, was: Map<String, Float>, said: String, noun: String) = Done(said, noun,
        { JoybotHands.onUi(null, group = false) { e -> e.tuningOf(p.id).toSortedMap().toString() } },
        { tune(p, was); "“${p.name}” has the settings it had." })

    private fun smoothing(rest: String): Done {
        val p = JoybotAsk.numbers(rest).firstOrNull()
        val own = rest.startsWith("own") || rest.startsWith("brush") || rest == "off"
        if (p == null && !own) throw HandsException("Say it as: smoothing <0-100>, or smoothing own (every brush's own).")
        val (was, by) = JoybotHands.onUi(null, group = false) { e -> e.canvas.smoothing to e.canvas.smoothingFromUser }
        fun set(amount: Float?) = JoybotHands.onUi(null, group = false) { e -> JoybotAsk.more(e).smoothing(amount) }
        set(if (own) null else p!!.coerceIn(0f, 100f) / 100f)
        return Done(if (own) "Every brush has its own smoothing again." else "Strokes are smoothed ${p!!.coerceIn(0f, 100f).roundToInt()}% now, with every brush.", "smoothing",
            { JoybotHands.onUi(null, group = false) { e -> "${e.canvas.smoothing} ${e.canvas.smoothingFromUser}" } },
            {
                set(was)
                if (!by) set(null)
                if (by) "Smoothing is ${(was * 100).roundToInt()}% again." else "Every brush has its own smoothing again."
            })
    }

    private fun lines(on: Boolean): Done {
        val was = JoybotHands.onUi(null, group = false) { e ->
            if (!e.brushCanMakeLines()) throw HandsException("The brush in hand always paints pixels, so it can't keep editable lines. Pick a line brush first.")
            e.canvas.editableLines
        }
        if (was == on) return nothing(if (on) "This brush keeps editable lines already." else "This brush paints pixels already.")
        val id = JoybotHands.onUi(null, group = false) { e -> JoybotAsk.more(e).keepLines(on); e.canvas.preset?.id }
        return Done(if (on) "Strokes of this brush stay editable lines now." else "This brush paints pixels now.", "editable lines",
            { JoybotHands.onUi(null, group = false) { e -> "${e.canvas.preset?.id} ${e.canvas.editableLines}" } },
            {
                JoybotHands.onUi(null, group = false) { e ->
                    if (e.canvas.preset?.id != id) throw HandsException("Another brush is in hand now.")
                    JoybotAsk.more(e).keepLines(!on)
                }
                if (on) "This brush paints pixels again." else "This brush keeps editable lines again."
            })
    }

    private fun water(rest: String): Done {
        if (rest == "refill" || rest == "full") {
            JoybotHands.onUi(null, group = false) { e -> wet(e); e.canvas.mediaRefillWater() }
            return nothing("The brush is full of water again.")
        }
        val step = JoybotAsk.numbers(rest).firstOrNull()?.let { (it.coerceIn(0f, 100f) / 100f * WETNESS.lastIndex).roundToInt() }
            ?: WETNESS.indexOfFirst { it.name.lowercase(Locale.US) == rest }.takeIf { it >= 0 }
            ?: throw HandsException("Water is ${WETNESS.joinToString { it.name }}, or 0 to 100, or refill.")
        val (p, was) = JoybotHands.onUi(null, group = false) { e -> wet(e).let { it to e.tuningOf(it.id) } }
        tune(p, was + ("media.wetness" to step / WETNESS.lastIndex.toFloat()))
        return tuned(p, was, "“${p.name}” is ${WETNESS[step].name} now.", "water in “${p.name}”")
    }

    private fun wet(e: JoybotEnv): BrushPreset = JoybotHands.findBrush(e, null).also {
        if (it.media?.medium != MEDIUM_WET) throw HandsException("“${it.name}” doesn't use water. Pick a watercolour brush first.")
    }

    // ------------------------------------------------------------------ colour sets

    const val SETS_KNOWN = "new <name> #A #B …, add <set> #RRGGBB, remove <set> #RRGGBB, rename <set> to <name>, delete <set>"

    /** The person's colour sets and their packs', one line each. */
    @JvmStatic @Throws(HandsException::class)
    fun colourSets(context: Context): String = folder(context) { jf ->
        val all = SuppliesPalettes.load(jf)
        if (all.isEmpty()) "There are no colour sets yet." else all.joinToString("\n") { p ->
            "${p.name}${p.from?.let { " (from the pack $it)" } ?: ""}: ${p.colours.joinToString(" ") { hex(it) }}"
        }
    }

    @JvmStatic @Throws(HandsException::class)
    fun colourSet(context: Context, line: String): Done {
        val verb = line.trim().substringBefore(' ').lowercase(Locale.US)
        val rest = line.trim().substringAfter(' ', "").trim()
        val colours = JoybotAsk.colours(rest)
        val named = JoybotAsk.unquote(rest.substringBefore('#').trim().trimEnd(':', ','))
        class Did(val said: String, val noun: String, val change: PaletteEdits.Done)
        val did = folder(context) { jf ->
            fun set(name: String) = own(jf, name)
            when (verb) {
                "new", "make" -> {
                    if (colours.isEmpty()) throw HandsException("Which colours? Say it as: new Autumn #B5442A #E0A040.")
                    val d = PaletteEdits.create(jf, named.ifEmpty { PaletteEdits.NEW_NAME }, colours)
                    val name = SuppliesPalettes.load(jf).firstOrNull { it.rel == d.rel }?.name ?: named
                    Did("Made the colour set “$name” with ${colours.size} colour${if (colours.size == 1) "" else "s"}; it is in the colour wheel.", "colour set “$name”", d)
                }
                "add" -> {
                    val s = set(named)
                    val c = colours.firstOrNull() ?: throw HandsException("Which colour? Say it as: add Autumn #5A3A22.")
                    Did("Added ${hex(c)} to “${s.name}”.", "colour in “${s.name}”", PaletteEdits.add(jf, s.rel, c)
                        ?: throw HandsException("“${s.name}” has ${hex(c)} already, or is full (${SuppliesPalettes.MAX_COLOURS} colours)."))
                }
                "remove" -> {
                    val s = set(named)
                    val c = colours.firstOrNull() ?: throw HandsException("Which colour? Say it as: remove Autumn #5A3A22.")
                    if (s.colours.size == 1) throw HandsException("That is the last colour of “${s.name}”; delete the set instead.")
                    Did("Took ${hex(c)} out of “${s.name}”.", "missing colour in “${s.name}”", PaletteEdits.remove(jf, s.rel, s.colours.indexOf(c))
                        ?: throw HandsException("“${s.name}” has no ${hex(c)}. It has: ${s.colours.joinToString { hex(it) }}."))
                }
                "rename" -> {
                    val m = Regex("(?i)^(.+?)\\s+(?:to|as)\\s+(.+)$").find(rest) ?: throw HandsException("Say it as: rename <set> to <new name>.")
                    val s = set(m.groupValues[1]); val to = JoybotAsk.unquote(m.groupValues[2])
                    Did("“${s.name}” is called “$to” now.", "new name for “${s.name}”", PaletteEdits.rename(jf, s.rel, to) ?: throw HandsException("It is called that already."))
                }
                "delete" -> set(JoybotAsk.unquote(rest)).let { s -> Did("The colour set “${s.name}” is in the Trash.", "deleting “${s.name}”", PaletteEdits.delete(jf, s.rel)) }
                else -> throw HandsException("I don't know “$line”. Colour set commands: $SETS_KNOWN.")
            }
        }
        show()
        val rel = did.change.rel
        return Done(did.said, did.noun, { rel?.let { r -> folder(context) { jf -> jf.readAll(r).decodeToString() } } },
            { folder(context) { did.change.undo() }; show(); "The colour sets are as they were." })
    }

    /** One of the person's own sets: a pack's is not theirs to change. */
    private fun own(jf: JoyFolder, name: String): SuppliesPalettes.Palette {
        val all = SuppliesPalettes.load(jf)
        val q = JoybotAsk.unquote(name).lowercase(Locale.US)
        val hit = all.firstOrNull { it.from == null && it.name.lowercase(Locale.US) == q } ?: all.filter { q.isNotEmpty() && it.name.lowercase(Locale.US).contains(q) }.singleOrNull()
            ?: throw HandsException("Which colour set? " + if (all.isEmpty()) "There are none yet." else "There are: ${all.joinToString { it.name }}.")
        if (hit.from != null) throw HandsException("“${hit.name}” came with the pack ${hit.from}, so it can't be changed. Make a new set with its colours instead: ${hit.colours.joinToString(" ") { hex(it) }}.")
        return hit
    }

    /** The colour wheel of an open drawing reads the sets again. */
    private fun show() { try { JoybotHands.onUi(null, group = false) { e -> JoybotAsk.more(e).colourSetsChanged() } } catch (_: HandsException) { } }

    /** [work] on the folder's own thread, waited for. */
    private fun <T> folder(context: Context, work: (JoyFolder) -> T): T {
        offMain()
        val out = AtomicReference<Result<T>?>()
        val latch = CountDownLatch(1)
        JoyFolderHome.io().execute {
            out.set(runCatching { work(JoyFolderHome.open(context.applicationContext) ?: throw HandsException("Colour sets are kept in the Joy Creator folder, and there is none yet.")) })
            latch.countDown()
        }
        if (!latch.await(30, TimeUnit.SECONDS)) throw HandsException("The Joy Creator folder is busy; try again in a moment.")
        return out.get()!!.getOrElse { throw it as? HandsException ?: HandsException("The colour sets couldn't be changed: ${it.message ?: "the folder said no"}.") }
    }

    private fun offMain() = check(Looper.myLooper() != Looper.getMainLooper()) { "not on the main thread" }

    private fun hex(argb: Int) = String.format(Locale.US, "#%06X", 0xFFFFFF and argb)
}
