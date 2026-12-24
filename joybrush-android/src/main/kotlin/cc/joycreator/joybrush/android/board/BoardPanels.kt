package cc.joycreator.joybrush.android.board

import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import cc.joycreator.joybrush.android.chrome.ChromeKit
import cc.joycreator.joybrush.android.chrome.JbAsk
import cc.joycreator.joybrush.android.chrome.JbPopups
import cc.joycreator.joybrush.android.chrome.JbShown
import com.fadcam.ui.type.Type

/**
 * The board's menus, confirms and forms. They are pop-ups, so they draw through the app's pop-up kit (UI-DIALOGS step
 * 7, via [JbPopups]): the glass card, slanted buttons and Joybot in his seat for the kind (a menu, a yes/no, a delete,
 * typing a name or a number). A form keeps a wrong value in its field, says what is wrong and stays open.
 */
class BoardPanels(private val context: Context) {
    private val kit = ChromeKit(context)
    private var current: JbShown? = null

    fun close() { current?.dismiss(); current = null }

    /** [ticks]: per row, null for a plain row, else the state of its tick box (an on/off the menu flips). */
    fun menu(title: String, labels: List<String>, ticks: List<Boolean?>? = null,
             pictures: ((Int) -> android.graphics.drawable.Drawable)? = null, choose: (Int) -> Unit) {
        close()
        current = JbPopups.ask(context, JbAsk.Kind.MENU).title(title)
            .items(labels) { index -> current = null; choose(index) }
            .ticks(ticks)
            .pictures(pictures)
            .negative("Cancel")
            .show()
    }

    fun confirm(title: String, message: String, action: String, danger: Boolean = false, done: () -> Unit) {
        close()
        current = JbPopups.ask(context, if (danger) JbAsk.Kind.DELETE else JbAsk.Kind.YES_NO, danger).title(title).message(message)
            .positive(action) { current = null; done() }
            .negative("Cancel")
            .show()
    }

    fun form(title: String, fields: List<Pair<String, String>>, done: (List<String>) -> Unit) {
        formValidated(title,fields,{ null },done)
    }

    fun formValidated(title: String,fields: List<Pair<String,String>>,validate: (List<String>) -> String?,done: (List<String>) -> Unit) {
        close()
        val content = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val inputs = fields.map { (name, initial) ->
            content.addView(label(name).apply { setPadding(0, kit.dpi(8f), 0, 0) })
            EditText(context).apply {
                contentDescription = name
                hint = name
                setSingleLine()
                setSelectAllOnFocus(true)
                setTextColor(kit.p.drawerInk)
                setHintTextColor(kit.ink(.6f))
                textSize = 16f
                typeface = if(name == "Name") Type.body(context,500) else Type.mono(context,500)
                inputType = if (name == "Name") InputType.TYPE_CLASS_TEXT else
                    InputType.TYPE_CLASS_NUMBER or if (name == "X" || name == "Y") InputType.TYPE_NUMBER_FLAG_SIGNED else 0
                backgroundTintList = android.content.res.ColorStateList.valueOf(kit.ink(.7f))
                minimumHeight = kit.dpi(44f)
                setText(initial)
                content.addView(this, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
        val kind = if (fields.any { it.first == "Name" }) JbAsk.Kind.NAME else JbAsk.Kind.NUMBER
        current = JbPopups.ask(context, kind).title(title).view(content)
            .positiveChecked("Apply") {
                val values = inputs.map { it.text.toString().trim() }
                var firstInvalid: EditText? = null
                fields.forEachIndexed { index, (name, _) ->
                    val error = FormRules.error(name, values[index])
                    inputs[index].error = error
                    if (error != null && firstInvalid == null) firstInvalid = inputs[index]
                }
                val customError = if (firstInvalid == null) validate(values) else null
                when {
                    firstInvalid != null -> { firstInvalid!!.requestFocus(); false }
                    customError != null -> { inputs.firstOrNull()?.let { it.error = customError; it.requestFocus() }; false }
                    else -> { current?.dismiss(); current = null; done(values); true }   // closed before the answer is used
                }
            }
            .negative("Cancel")
            .show()
    }

    private fun label(text: String) = TextView(context).apply {
        this.text = text; textSize = 12f; setTextColor(kit.p.drawerInk)
        typeface = Type.body(context, 500)
    }
}

/** What a board form says about one field's value, or null when it is fine. */
internal object FormRules {
    fun error(name: String, value: String): String? {
        val number = value.toIntOrNull()
        return when {
            name == "Name" && value.isEmpty() -> "Enter a name"
            name == "Name" -> null
            number == null -> "Enter a whole number"
            name != "X" && name != "Y" && number <= 0 -> "Enter a number greater than zero"
            else -> null
        }
    }
}
