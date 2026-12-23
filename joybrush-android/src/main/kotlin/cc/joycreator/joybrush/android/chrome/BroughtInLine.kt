package cc.joycreator.joybrush.android.chrome

import android.view.View
import android.widget.TextView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.imports.ImportNotes

/** JBR-1: at the top of a brush's settings, where it came from and what could not come along. Words to read, never a button. */
object BroughtInLine {
    const val TAG = "brush-brought-in"

    /** Null for a brush that is ours. */
    fun of(kit: ChromeKit, p: BrushPreset): View? {
        val words = ImportNotes.line(p).ifEmpty { return null }
        return TextView(kit.context).apply {
            tag = TAG
            text = words
            textSize = 11.5f
            setTextColor(kit.p.drawerDim)
            setPadding(kit.dpi(6f), kit.dpi(6f), kit.dpi(6f), kit.dpi(6f))
        }
    }
}
