package cc.joycreator.joybrush.android.board

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardNames
import cc.joycreator.joybrush.core.puppet.PuppetBoardMath
import cc.joycreator.joybrush.core.puppet.PuppetBoards
import cc.joycreator.joybrush.core.puppet.PuppetSlots

/**
 * W1-P026 character board, the puppet-pin bar's lower half: the drawing's other boards as chips, and for the chosen one
 * what it is in the character: not used, a face button (named for the board), or one of Avatar Studio's mouth shapes.
 * Hidden when the drawing has no other board. [chip] is the bar's own chip maker (chosen = solid cyan, every chip
 * labelled); [changed] gets every new assignment, to save it beside the pins.
 */
internal class PuppetBoardsBar(
    private val activity: Activity,
    private val kit: ChromeKit,
    private val chip: (row: LinearLayout, text: String, on: Boolean, label: String, tap: () -> Unit) -> Unit,
    private val changed: (PuppetBoards) -> Unit,
) {
    val view = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
    private val boardRow = row()
    private val slotRow = row()
    private var list: List<Board> = emptyList()
    private var set = PuppetBoards()
    private var chosen: String? = null
    /** Board id to what it is called here: same-named boards are numbered. */
    private var names: Map<String, String> = emptyMap()

    init {
        view.addView(TextView(activity).apply {
            text = activity.getString(R.string.jb_puppet_boards_hint)
            textSize = 12f
            setTextColor(kit.p.drawerInk)
            kit.words(this)
            setPadding(kit.dpi(4f), kit.dpi(8f), kit.dpi(4f), kit.dpi(6f))
        })
        view.addView(scroll(boardRow))
        view.addView(scroll(slotRow).apply { setPadding(0, kit.dpi(6f), 0, 0) })
    }

    /** Show [boards] (the drawing's other boards) with [assigned] (from the sidecar). */
    fun show(boards: List<Board>, assigned: PuppetBoards) {
        list = boards
        names = BoardNames.distinct(boards.map { it.id to it.name })
        set = assigned
        if (list.none { it.id == chosen }) chosen = list.firstOrNull()?.id
        view.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        rebuild()
    }

    private fun nameOf(b: Board): String = names[b.id] ?: b.name

    private fun slotWord(slot: String): String =
        if (slot == PuppetSlots.BUTTON) activity.getString(R.string.jb_puppet_slot_button) else slot

    private fun rebuild() {
        boardRow.removeAllViews()
        slotRow.removeAllViews()
        for (b in list) {
            val on = b.id == chosen
            val part = set.of(b.id)?.slot
            chip(boardRow, if (part == null) nameOf(b) else activity.getString(R.string.jb_puppet_board_as, nameOf(b), slotWord(part)), on,
                activity.getString(if (on) R.string.jb_puppet_board_label_on else R.string.jb_puppet_board_label, nameOf(b))) {
                chosen = b.id; rebuild()
            }
        }
        val board = list.firstOrNull { it.id == chosen } ?: return
        val now = set.of(board.id)?.slot
        chip(slotRow, activity.getString(R.string.jb_puppet_slot_none), now == null,
            activity.getString(R.string.jb_puppet_slot_none_label, nameOf(board))) { give(board.id, null) }
        chip(slotRow, activity.getString(R.string.jb_puppet_slot_button), now == PuppetSlots.BUTTON,
            activity.getString(R.string.jb_puppet_slot_button_label, nameOf(board))) { give(board.id, PuppetSlots.BUTTON) }
        for (sound in PuppetSlots.SOUNDS) {
            chip(slotRow, sound, now == sound, activity.getString(R.string.jb_puppet_slot_sound_label, nameOf(board), sound)) {
                give(board.id, sound)
            }
        }
    }

    private fun give(boardId: String, slot: String?) {
        val next = PuppetBoardMath.assign(set, boardId, slot)
        if (next == set) return
        set = next
        changed(next)
        rebuild()
    }

    private fun row() = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    private fun scroll(row: LinearLayout) = HorizontalScrollView(activity).apply {
        isHorizontalScrollBarEnabled = false
        addView(row)
    }
}
