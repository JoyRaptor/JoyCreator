package cc.joycreator.joybrush.android.text

import android.content.Context
import android.content.DialogInterface
import android.graphics.Bitmap
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.android.chrome.JbAsk
import cc.joycreator.joybrush.android.chrome.JbPopups
import cc.joycreator.joybrush.android.chrome.JbShown
import cc.joycreator.joybrush.core.text.TextStamp

/**
 * JB-TEXT (W1-P037): the Text tool's pop-up. Type the words, pick a TextLab look by its picture, Place. The words are
 * drawn by TextLab ([JbTextLooks.Host.render]) and the picture handed to [place]; the pop-up stays open, its Place
 * button saying "Drawing…", until the picture is back, so a slow first look never looks like a dead button.
 */
internal class TextToolDialog(
    private val context: Context,
    private val looks: JbTextLooks.Host,
    /** The letter size to ask for, px to the em (what is on screen now). */
    private val letterPx: () -> Double,
    /** The finished picture (the caller owns it). Main thread. */
    private val place: (Bitmap) -> Unit,
    /** Tell the person something, in words. */
    private val say: (String) -> Unit,
) {
    private var lookKey: String? = null
    private var drawing = false

    fun show() {
        val dp = context.resources.displayMetrics.density
        val field = EditText(context).apply {
            hint = context.getString(R.string.jb_text_words_hint)
            contentDescription = context.getString(R.string.jb_text_words_label)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine(true)
            setText(lastWords)
            setSelectAllOnFocus(true)
            textSize = 18f
        }
        val lookTitle = TextView(context).apply {
            text = context.getString(R.string.jb_text_look_label)
            textSize = 12f
            setPadding(0, (12 * dp).toInt(), 0, (4 * dp).toInt())
        }
        val sample = lastWords.ifBlank { context.getString(R.string.jb_text_sample) }
        val picker = looks.picker(context, sample) { key -> lookKey = key }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            val side = (4 * dp).toInt()
            setPadding(side, 0, side, 0)
            addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(lookTitle)
            addView(picker, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        lateinit var shown: JbShown
        shown = JbPopups.ask(context, JbAsk.Kind.WORDS)
            .title(R.string.jb_text_title)
            .view(column)
            .negative(android.R.string.cancel)
            .positiveChecked(context.getText(R.string.jb_text_place)) go@{
                if (drawing) return@go false
                val words = TextStamp.words(field.text.toString())
                if (words == null) { field.error = context.getString(R.string.jb_text_need_words); return@go false }
                val key = lookKey
                if (key == null) { say(context.getString(R.string.jb_text_need_look)); return@go false }
                lastWords = words
                drawing = true
                val button = shown.button(DialogInterface.BUTTON_POSITIVE)
                button?.isEnabled = false
                button?.text = context.getString(R.string.jb_text_drawing)
                looks.render(context, key, words, letterPx()) { picture ->
                    drawing = false
                    if (shown.isShowing) shown.dismiss()
                    if (picture == null) say(context.getString(R.string.jb_text_not_drawn)) else place(picture)
                }
                false   // closed by the answer above, once the picture is back
            }
            .show()
    }

    companion object {
        /** The last words placed, offered again next time (this app session only). */
        private var lastWords = ""
    }
}
