package cc.joycreator.joybrush.android.text

import android.content.Context
import android.content.DialogInterface
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import cc.joycreator.joybrush.android.R
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.CutoutPill
import cc.joycreator.joybrush.android.chrome.JbAsk
import cc.joycreator.joybrush.android.chrome.JbPopups
import cc.joycreator.joybrush.android.chrome.JbShown
import cc.joycreator.joybrush.core.text.TextRecipe
import cc.joycreator.joybrush.core.text.TextStamp

/**
 * JB-TEXT (W1-P037), GOTO-d (12-17): the Text tool's pop-up. Type the words; pick Plain letters (a font, the colour) or
 * a TextLab look by its picture; set the size; Place. "Keep the words editable" (on by default) puts them on a text layer
 * of their own that the Text button opens again; off is the old way (painted onto this layer, plain paint at once).
 * [editing] opens it on a text layer's words, to change them ([done] then redraws that layer).
 *
 * The picture is handed to [done] with what it was drawn from; the pop-up stays open, its button saying "Drawing…", until
 * a TextLab look's picture is back, so a slow first look never looks like a dead button.
 */
internal class TextToolDialog(
    private val context: Context,
    private val kit: ChromeKit,
    private val looks: JbTextLooks.Host?,
    /** The letter size the size slider's middle stands for, px to the em. */
    private val baseLetterPx: Double,
    /** The brush colour now. */
    private val brush: Int,
    private val editing: TextRecipe?,
    /** How wide lines of plain letters may run before they wrap, document px. */
    private val wrapPx: Double,
    /**
     * The finished picture (the caller owns it), its recipe ([TextRecipe.w]/[h] filled in, [TextRecipe.letterPx] the size it
     * was drawn at), the size its letters should show at, whether to keep it editable, and what takes the finished words'
     * putting down once they are shaped (main thread, once): the pop-up stays until that closes it, so the page is never without them.
     */
    private val done: (Bitmap, TextRecipe, Double, Boolean, ready: (put: (close: () -> Unit) -> Unit) -> Unit) -> Unit,
    private val say: (String) -> Unit,
) {
    private var plain = editing?.plain ?: (lastPlain || looks == null)
    private var family = editing?.font ?: lastFamily
    private var lookKey: String? = editing?.look
    private var colour = editing?.argb ?: brush
    private var scale = 1.0
    private var drawing = false

    fun show() {
        val field = EditText(context).apply {
            hint = context.getString(R.string.jb_text_words_hint)
            contentDescription = context.getString(R.string.jb_text_words_label)
            // several lines: Enter starts a new one, as on the page (one long line ran off it)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 4
            setText(editing?.words ?: lastWords)
            setSelectAllOnFocus(true)
            textSize = 18f
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(kit.dpi(4f), 0, kit.dpi(4f), 0)
        }
        column.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val plainPart = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        plainPart.addView(heading(R.string.jb_text_font_label))
        plainPart.addView(fontChips())
        plainPart.addView(colourRow())
        val lookPart = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        // TextLab's picker draws a preview of every look, which is slow GPU work: built only once the person chooses
        // "TextLab look", so plain words never wait for it (on a slow phone the drawing waited behind the previews)
        var picker: View? = null
        fun makePicker() {
            if (picker != null || looks == null) return
            lookPart.addView(heading(R.string.jb_text_look_label))
            val sample = (editing?.words ?: lastWords).ifBlank { context.getString(R.string.jb_text_sample) }
            val made = looks.picker(context, sample, editing?.look) { key -> lookKey = key }
            picker = made
            lookPart.addView(made, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        fun showPart() {
            if (!plain) makePicker()
            plainPart.visibility = if (plain) View.VISIBLE else View.GONE; lookPart.visibility = if (plain) View.GONE else View.VISIBLE
        }
        if (looks != null) {
            column.addView(heading(R.string.jb_text_letters_label))
            column.addView(choices(listOf(context.getString(R.string.jb_text_plain), context.getString(R.string.jb_text_looks)),
                if (plain) 0 else 1, listOf(context.getString(R.string.jb_text_plain_label), context.getString(R.string.jb_text_looks_label))) {
                plain = it == 0; showPart()
            })
        }
        column.addView(plainPart); column.addView(lookPart); showPart()
        column.addView(sizeRow())
        val keep = CheckBox(context).apply {
            textAlignment = android.view.View.TEXT_ALIGNMENT_VIEW_START   // right to left, an English name stood beside the next box
            text = context.getString(R.string.jb_text_keep_editable)
            isChecked = lastEditable
            kit.label(this, context.getString(R.string.jb_text_keep_editable_label))
        }
        if (editing == null) column.addView(keep) else column.addView(hint(R.string.jb_text_editing_hint))

        lateinit var shown: JbShown
        shown = JbPopups.ask(context, JbAsk.Kind.WORDS)
            .title(if (editing == null) R.string.jb_text_title else R.string.jb_text_edit_title)
            .view(column)
            .negative(android.R.string.cancel)
            .positiveChecked(context.getText(if (editing == null) R.string.jb_text_place else R.string.jb_text_change)) go@{
                if (drawing) return@go false
                val words = TextStamp.words(field.text.toString())
                if (words == null) { field.error = context.getString(R.string.jb_text_need_words); return@go false }
                val most = if (plain) TextStamp.MAX_CHARS else TextStamp.MAX_LOOK_CHARS
                if (words.length > most) {
                    field.error = context.getString(if (plain) R.string.jb_text_too_long else R.string.jb_text_too_long_look, words.length, most)
                    return@go false
                }
                val px = (baseLetterPx * scale).coerceAtLeast(2.0)
                fun wait() {
                    drawing = true
                    picker?.let { looks?.still(it) }
                    shown.button(DialogInterface.BUTTON_POSITIVE)?.apply { isEnabled = false; text = context.getString(R.string.jb_text_drawing) }
                }
                // Cancel while they were drawn or shaped: nothing is placed
                fun ready(put: (close: () -> Unit) -> Unit) {
                    if (!shown.isShowing) return
                    shown.button(DialogInterface.BUTTON_NEGATIVE)?.isEnabled = false   // too late to cancel: they are going in
                    put { if (shown.isShowing) shown.dismiss() }
                }
                lastWords = words; lastPlain = plain; lastFamily = family
                val editable = editing != null || keep.isChecked
                if (editing == null) lastEditable = keep.isChecked
                if (plain) {
                    val wrap = wrapPx / px
                    val drawn = PlainLetters.fit(words, family, colour, px, wrap)
                    if (drawn == null) { say(context.getString(R.string.jb_text_too_big)); return@go false }
                    wait()
                    done(drawn.picture, TextRecipe(words, font = PlainLetters.family(family).key, argb = colour, letterPx = drawn.letterPx,
                        w = drawn.picture.width, h = drawn.picture.height, wrapEm = wrap), px, editable, ::ready)
                    return@go false   // closed by [ready]
                }
                val key = lookKey
                val host = looks
                if (key == null || host == null) { say(context.getString(R.string.jb_text_need_look)); return@go false }
                wait()
                host.render(context, key, words, px.coerceIn(TextRecipe.MIN_PX, TextRecipe.MAX_PX), { shown.isShowing }) { picture, drawnPx ->
                    if (picture == null) ready { close -> close(); say(context.getString(R.string.jb_text_not_drawn)) }
                    else if (!shown.isShowing) picture.recycle()
                    else done(picture, TextRecipe(words, look = key, letterPx = drawnPx, w = picture.width, h = picture.height), px, editable, ::ready)
                }
                false   // closed by the answer above, once the picture is back
            }
            .show()
    }

    private fun heading(id: Int) = TextView(context).apply {
        text = context.getString(id)
        textSize = 12f
        setPadding(0, kit.dpi(12f), 0, kit.dpi(4f))
    }

    private fun hint(id: Int) = TextView(context).apply {
        text = context.getString(id)
        textSize = 11f
        alpha = 0.7f
        setPadding(0, kit.dpi(10f), 0, 0)
    }

    private fun choices(words: List<String>, chosen: Int, labels: List<String>, picked: (Int) -> Unit): View {
        val group = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val pills = words.mapIndexed { i, w -> CutoutPill(kit, w, i == chosen).also { kit.label(it, labels[i]) } }
        pills.forEachIndexed { i, p ->
            p.setOnClickListener { if (!p.chosen) { pills.forEach { it.chosen = it === p }; picked(i) } }
            group.addView(p, LinearLayout.LayoutParams(0, kit.dpi(40f), 1f).apply { if (i > 0) marginStart = kit.dpi(4f) })
        }
        return group
    }

    /** The phone's font families, each chip in its own letters; two rows of three. */
    private fun fontChips(): View {
        val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val chips = PlainLetters.families.map { f ->
            CutoutPill(kit, f.name, f.key == PlainLetters.family(family).key, PlainLetters.typeface(f.key)).also { kit.label(it, f.label) }
        }
        chips.chunked(3).forEachIndexed { r, line ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for ((i, chip) in line.withIndex()) {
                val f = PlainLetters.families[r * 3 + i]
                chip.setOnClickListener { chips.forEach { it.chosen = it === chip }; family = f.key }
                row.addView(chip, LinearLayout.LayoutParams(0, kit.dpi(40f), 1f).apply { if (i > 0) marginStart = kit.dpi(4f) })
            }
            rows.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { if (r > 0) topMargin = kit.dpi(4f) })
        }
        return rows
    }

    /** The letters' colour: the brush colour; on a text layer, its own colour, with a way to take the brush colour. */
    private fun colourRow(): View {
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, kit.dpi(10f), 0, 0) }
        val dot = object : View(context) {
            private val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                val r = minOf(width, height) / 2f
                p.color = kit.ink(0.5f); c.drawCircle(width / 2f, height / 2f, r, p)
                p.color = colour or 0xFF000000.toInt(); c.drawCircle(width / 2f, height / 2f, r - kit.dp(2f), p)
            }
        }
        val words = TextView(context).apply {
            textSize = 13f
            setPadding(kit.dpi(8f), 0, 0, 0)
            gravity = android.view.Gravity.CENTER_VERTICAL
        }
        fun refresh() {
            words.text = context.getString(if (colour == brush) R.string.jb_text_colour_brush else R.string.jb_text_colour_own)
            dot.invalidate()
        }
        kit.label(dot, context.getString(R.string.jb_text_colour_label))
        row.addView(dot, LinearLayout.LayoutParams(kit.dpi(28f), kit.dpi(28f)))
        row.addView(words, LinearLayout.LayoutParams(0, kit.dpi(28f), 1f))
        if (editing != null && editing.argb != brush) {
            val take = CutoutPill(kit, context.getString(R.string.jb_text_use_brush), false)
            kit.label(take, context.getString(R.string.jb_text_use_brush_label))
            take.setOnClickListener { colour = brush; refresh(); take.visibility = View.GONE }
            row.addView(take, LinearLayout.LayoutParams(kit.dpi(120f), kit.dpi(32f)))
        }
        refresh()
        return row
    }

    /** Size: a quarter to three times the starting size; the Select box's corners size the words further. */
    private fun sizeRow(): View {
        val part = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val title = heading(R.string.jb_text_size_label)
        val seek = SeekBar(context).apply { max = 275; progress = 75 }
        fun refresh() { title.text = context.getString(R.string.jb_text_size_value, (scale * 100).toInt()) }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(b: SeekBar, p: Int, fromUser: Boolean) { scale = (p + 25) / 100.0; refresh() }
            override fun onStartTrackingTouch(b: SeekBar) {}
            override fun onStopTrackingTouch(b: SeekBar) {}
        })
        kit.label(seek, context.getString(R.string.jb_text_size_slider_label))
        refresh()
        part.addView(title); part.addView(seek)
        return part
    }

    companion object {
        /** What was used last, offered again next time (this app session only). */
        private var lastWords = ""
        private var lastPlain = true
        private var lastFamily: String? = null
        private var lastEditable = true
    }
}
