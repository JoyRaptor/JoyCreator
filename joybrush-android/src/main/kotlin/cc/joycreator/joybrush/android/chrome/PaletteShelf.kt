package cc.joycreator.joybrush.android.chrome

import android.app.Activity
import android.util.Log
import android.widget.EditText
import android.widget.FrameLayout
import cc.joycreator.joybrush.android.library.PaletteEdits
import cc.joycreator.joybrush.android.library.SuppliesPalettes
import com.fadcam.joyfolder.JoyFolder
import com.fadcam.joyfolder.android.JoyFolderHome

/**
 * CLR-a: the live colour sets in the wheel's panel. It draws [PaletteRows], writes each change on the folder thread,
 * draws the sets again, and offers one Undo for it. [inHand] is the colour to add; [onSets] keeps the screen's list.
 */
class PaletteShelf(
    private val activity: Activity,
    private val kit: ChromeKit,
    private val widthPx: Int,
    private val inHand: () -> Int,
    private val onPick: (Int) -> Unit,
    private val onSets: (List<SuppliesPalettes.Palette>) -> Unit,
) : PaletteRows.Actions {
    val view = FrameLayout(activity)

    fun draw(sets: List<SuppliesPalettes.Palette>) {
        view.removeAllViews()
        view.addView(PaletteRows.build(activity, kit, sets, widthPx, this))
    }

    override fun pick(colour: Int) = onPick(colour)

    override fun add(set: SuppliesPalettes.Palette) {
        val colour = inHand()
        change("Added to ${set.name}", "That colour is already in ${set.name}, or the set is full") {
            PaletteEdits.add(it, set.rel, colour)
        }
    }

    override fun remove(set: SuppliesPalettes.Palette, index: Int) {
        change(if (set.colours.size == 1) "${set.name} deleted" else "Taken out of ${set.name}", null) {
            PaletteEdits.remove(it, set.rel, index)
        }
    }

    override fun newSet() {
        val colour = inHand()
        change("New colour set made", null) { PaletteEdits.create(it, PaletteEdits.NEW_NAME, listOf(colour)) }
    }

    override fun choices(set: SuppliesPalettes.Palette) {
        if (set.from != null) {
            JbPopups.ask(activity, JbAsk.Kind.YES_NO)
                .title(set.name).message("This set came with ${set.from} and stays as it is. A copy of your own can be changed.")
                .positive("Copy to my sets") {
                    change("Copied to your sets", null) { PaletteEdits.create(it, set.name, set.colours) }
                }
                .negative("Cancel").show()
            return
        }
        JbPopups.ask(activity, JbAsk.Kind.YES_NO)
            .title(set.name)
            .positive("Rename") { askName(set) }
            .neutral("Delete set") { change("${set.name} deleted", null) { PaletteEdits.delete(it, set.rel) } }
            .negative("Cancel").show()
    }

    private fun askName(set: SuppliesPalettes.Palette) {
        val field = EditText(activity).apply {
            setText(set.name)
            setSingleLine()
            selectAll()
            kit.label(this, "Name of the colour set")
        }
        JbPopups.ask(activity, JbAsk.Kind.YES_NO)
            .title("Rename colour set").view(field)
            .positive("Rename") {
                val typed = field.text.toString()
                change("Renamed", null) { PaletteEdits.rename(it, set.rel, typed) }
            }
            .negative("Cancel").show()
    }

    /** [act] on the folder thread; then the sets drawn again and [done] said with its Undo, or [refused] when nothing changed. */
    private fun change(done: String, refused: String?, act: (JoyFolder) -> PaletteEdits.Done?) {
        JoyFolderHome.io().execute {
            var made: PaletteEdits.Done? = null
            var failed = false
            val jf = JoyFolderHome.open(activity)
            try {
                if (jf != null) made = act(jf)
            } catch (t: Throwable) {
                Log.w(TAG, "palette change failed", t); failed = true
            }
            reload(jf) {
                val said = made
                when {
                    jf == null -> JbPopups.note(activity, "Choose your Joy Creator folder first: colour sets are kept there.")
                    failed -> JbPopups.note(activity, "That colour set could not be saved.")
                    said == null -> refused?.let { JbPopups.note(activity, it) }
                    else -> JbPopups.note(activity, done, action = "Undo", onAction = Runnable { undo(said) })
                }
            }
        }
    }

    private fun undo(done: PaletteEdits.Done) {
        JoyFolderHome.io().execute {
            val failed = try { done.undo(); false } catch (t: Throwable) { Log.w(TAG, "palette undo failed", t); true }
            reload(JoyFolderHome.open(activity)) { if (failed) JbPopups.note(activity, "That could not be undone.") }
        }
    }

    /** On the folder thread: reads the sets, then on the screen's thread shows them and runs [then]. */
    private fun reload(jf: JoyFolder?, then: () -> Unit) {
        val sets = try { jf?.let { SuppliesPalettes.load(it) } ?: emptyList() } catch (t: Throwable) {
            Log.w(TAG, "palettes not read", t); emptyList()
        }
        activity.runOnUiThread {
            if (activity.isDestroyed) return@runOnUiThread
            onSets(sets)
            draw(sets)
            then()
        }
    }

    private companion object { const val TAG = "JoyBrushSupplies" }
}
