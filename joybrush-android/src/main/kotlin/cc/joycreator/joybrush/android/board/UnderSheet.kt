package cc.joycreator.joybrush.android.board

import android.graphics.Rect
import android.view.View

/**
 * BRD-sheet: the export sheet is see-through glass (it never goes solid), so a tool strip it covers showed between its
 * rows. While the sheet is up, any of [tools] it touches is not shown; they come back when it closes.
 */
class UnderSheet(private val tools: () -> List<View>) {
    private val aside = ArrayList<View>()

    /** [sheet]: the parts of the sheet on screen, or none once it has closed. */
    fun covered(sheet: List<View>) {
        if (sheet.isEmpty()) { aside.forEach { it.visibility = View.VISIBLE }; aside.clear(); return }
        val over = sheet.filter { it.width > 0 && it.height > 0 }.map(::place)
        tools().filter { v -> v.visibility == View.VISIBLE && v.width > 0 && over.any { Rect.intersects(it, place(v)) } }
            .forEach { it.visibility = View.INVISIBLE; aside.add(it) }
    }

    private fun place(v: View): Rect {
        val at = IntArray(2).also { v.getLocationOnScreen(it) }
        return Rect(at[0], at[1], at[0] + v.width, at[1] + v.height)
    }
}
