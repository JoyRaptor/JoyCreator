package cc.joycreator.joybrush.android.chrome

import android.app.Dialog
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import cc.joycreator.joybrush.core.brush.TipProfileSpec

/** Supplies UnibrushSettingsView.editProfilePoints: the falloff point editor, a draft with Cancel and Done. */
object UnibrushProfileDialogs {
    /**
     * Requires the host Activity's themed ChromeKit context. Caller may retain/close the Dialog.
     *
     * UI-JBRAND "X / Cancel / Done": a tap outside the draft is Cancel, and [say] (the room's message bar) offers Undo,
     * which opens the editor again holding the edits just thrown away. Without [say] the tap outside simply cancels.
     */
    fun show(
        kit: ChromeKit,
        profile: TipProfileSpec,
        result: (TipProfileSpec?) -> Unit,
        say: ((String, String, () -> Unit) -> Unit)? = null,
    ): Dialog {
        val dialog = Dialog(kit.context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        var returned = false
        fun complete(value: TipProfileSpec?) {
            if (returned) return
            returned = true
            try { result(value) } catch (e: Exception) { returned = false; throw e }
            dialog.dismiss()
        }
        val editor = TipProfilePointEditorView(kit, profile,
            onDone = { complete(it) }, onCancel = { complete(null) })
        dialog.setContentView(editor)
        dialog.setCanceledOnTouchOutside(true)
        dialog.setOnCancelListener {
            // The draft as it stood, read before Cancel puts the points back.
            val draft = editor.currentProfile()
            editor.cancelEditing()
            if (say != null && draft != editor.currentProfile()) {
                say("Point edits cancelled", "Undo") { show(kit, draft, result, say) }
            }
        }
        dialog.setOnDismissListener { if (!returned) editor.cancelEditing() }
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.show()
        dialog.window?.apply {
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        return dialog
    }
}
