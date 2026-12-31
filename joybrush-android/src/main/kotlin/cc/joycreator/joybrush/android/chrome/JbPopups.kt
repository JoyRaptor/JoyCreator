package cc.joycreator.joybrush.android.chrome

import android.app.Dialog
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast

/**
 * JoyBrush's door to the app's pop-up kit (UI-DIALOGS step 7, "the JoyBrush bridge").
 *
 * The kit lives in the app (`com.fadcam.ui.dialogkit`): the glass card with its tab, the slanted buttons and Joybot in
 * his seat. JoyBrush is its own module and cannot reach `JoybotView`, so the app hands it a [Host] at start-up
 * (`FadCamApplication`). Every JoyBrush message ([note]) and every JoyBrush question ([ask]) goes through here; the
 * module never builds a stock toast or a stock dialog of its own (`JbPopupsRoutingTest` holds that).
 *
 * Without a host (JoyBrush's own unit tests, a bench) the stock Android toast and dialog stand in, so nothing breaks.
 * Every message is first made plain ([PlainWords]): no technical errors are ever shown (JoyBrush's three bars).
 */
object JbPopups {

    /** What the app provides: its banner and its pop-up card. Main thread. */
    interface Host {
        /** Show [words] as the app's banner. [liftDp] raises it above a bar the room keeps along the bottom. */
        fun note(context: Context, words: CharSequence, kind: JbNoteKind, long: Boolean, action: CharSequence?, onAction: Runnable?, liftDp: Float)

        /** [words] with a button, for as long as [goesOn] says so: the banner has no time of its own. */
        fun noteWhile(context: Context, words: CharSequence, kind: JbNoteKind, action: CharSequence, onAction: Runnable, liftDp: Float, goesOn: () -> Boolean) =
            note(context, words, kind, true, action, onAction, liftDp)

        /** Take away the banner showing, if any (a hover label when the pen moves off). */
        fun cancelNote()

        /** Draw [ask] through the kit and show it; null when it cannot (no screen showing), and the stock dialog is used. */
        fun show(context: Context, ask: JbAsk): JbShown?
    }

    @Volatile private var host: Host? = null
    private val main = Handler(Looper.getMainLooper())

    @JvmStatic fun install(h: Host?) { host = h }
    @JvmStatic fun installed(): Boolean = host != null

    /**
     * Tell the person something. Any thread. [kind] defaults to what the sentence reads as ([JbNoteKind.guess]).
     * An action (Undo, Paste) is the banner's black pill and runs once.
     */
    @JvmStatic @JvmOverloads
    fun note(
        context: Context,
        message: CharSequence,
        kind: JbNoteKind? = null,
        long: Boolean = true,
        action: CharSequence? = null,
        onAction: Runnable? = null,
        liftDp: Float = 0f,
    ) {
        val raw = message.toString()
        val shown = PlainWords.forPerson(raw)
        if (shown != raw) Log.w("JoyBrush", "shown as plain words: $raw")
        val k = kind ?: JbNoteKind.guess(shown)
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { deliver(context, shown, k, long, action, onAction, liftDp) }
        } else {
            deliver(context, shown, k, long, action, onAction, liftDp)
        }
    }

    /**
     * A note about something that is going on, with the button that ends it: it stays as long as [goesOn] and then goes by
     * itself. Main thread.
     */
    fun noteWhile(context: Context, message: String, action: String, liftDp: Float = 0f, goesOn: () -> Boolean, onAction: () -> Unit) {
        val shown = PlainWords.forPerson(message)
        val h = host
        if (h == null) deliver(context, shown, JbNoteKind.guess(shown), true, action, Runnable(onAction), liftDp)
        else h.noteWhile(context, shown, JbNoteKind.guess(shown), action, Runnable(onAction), liftDp, goesOn)
    }

    private fun deliver(context: Context, words: String, kind: JbNoteKind, long: Boolean, action: CharSequence?, onAction: Runnable?, liftDp: Float) {
        val h = host
        if (h != null) {
            try {
                h.note(context, words, kind, long, action, onAction, liftDp)
                return
            } catch (e: RuntimeException) {
                Log.w("JoyBrush", "banner failed; stock toast instead", e)
            }
        }
        Toast.makeText(context.applicationContext ?: context, words, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }

    /** Take away the banner showing (main thread). */
    @JvmStatic
    fun cancelNote() {
        try { host?.cancelNote() } catch (e: RuntimeException) { Log.w("JoyBrush", "banner would not close", e) }
    }

    /** Start a question. Fill it in, then [JbAsk.show]. */
    @JvmStatic @JvmOverloads
    fun ask(context: Context, kind: JbAsk.Kind, danger: Boolean = false): JbAsk = JbAsk(context, kind, danger)

    internal fun show(ask: JbAsk): JbShown {
        val h = host
        if (h != null) {
            try {
                h.show(ask.context, ask)?.let { return it }
            } catch (e: RuntimeException) {
                Log.w("JoyBrush", "kit pop-up failed; stock dialog instead", e)
            }
        }
        return StockAsk.show(ask)
    }
}

/**
 * A question for the person, as JoyBrush asks it: the words, the buttons and what each does. The app's kit draws it
 * (the kind picks Joybot's pose, seat and arrival); a stock dialog stands in where there is no kit.
 */
class JbAsk internal constructor(val context: Context, val kind: Kind, val danger: Boolean) {

    /** The kit's kinds JoyBrush uses (names match `com.fadcam.ui.dialogkit.DialogKind`). */
    enum class Kind { YES_NO, DELETE, OVERWRITE, RESET, FORK, PICK, SETTING_LIST, NAME, NUMBER, WORDS, MENU, NOTICE, WARN, ERROR_FILE, ERROR, HELP, WORKING }

    var title: CharSequence? = null; private set
    var message: CharSequence? = null; private set
    var view: android.view.View? = null; private set
    var items: Array<CharSequence>? = null; private set
    /** -1: a menu (a tap picks and closes). 0 or more: a single choice with that row picked. */
    var checked: Int = -1; private set
    var singleChoice: Boolean = false; private set
    /** A menu's on/off rows: null for a plain row, else its tick box's state. Null when no row has one. */
    var ticks: Array<Boolean?>? = null; private set
    /** A small picture before each row's words ("a look seen, not only named"); its row in use is lit. */
    var pictures: ((Int) -> android.graphics.drawable.Drawable)? = null; private set
    var onItem: ((Int) -> Unit)? = null; private set
    var positive: CharSequence? = null; private set
    var negative: CharSequence? = null; private set
    var neutral: CharSequence? = null; private set
    /** Runs on the positive button; returns false to keep the pop-up open (a form with a wrong value). */
    var onPositive: (() -> Boolean)? = null; private set
    var onNegative: (() -> Unit)? = null; private set
    var onNeutral: (() -> Unit)? = null; private set
    var cancelable: Boolean = true; private set
    var onCancel: (() -> Unit)? = null; private set
    var onDismiss: (() -> Unit)? = null; private set

    fun title(t: CharSequence?) = apply { title = t }
    fun title(res: Int) = apply { title = context.getText(res) }
    /** Made plain first, as messages are ([PlainWords]): a question never shows technical words. */
    fun message(m: CharSequence?) = apply {
        message = if (m == null) null else PlainWords.forPerson(m.toString()).let { if (it == m.toString()) m else it }
    }
    fun view(v: android.view.View?) = apply { view = v }
    fun items(labels: List<CharSequence>, pick: (Int) -> Unit) = apply { items = labels.toTypedArray(); singleChoice = false; checked = -1; onItem = pick }
    /**
     * Give menu rows a tick box (the house on/off): one entry per row, null for a plain row. The words stay the same
     * whether it is on or off; a tap still picks and closes, and the caller flips the setting.
     */
    fun ticks(rows: List<Boolean?>?) = apply { ticks = rows?.takeIf { r -> r.any { it != null } }?.toTypedArray() }
    /** Each row's picture, made when its row is drawn. The row whose tick is on is the one in use. */
    fun pictures(of: ((Int) -> android.graphics.drawable.Drawable)?) = apply { pictures = of }
    fun singleChoice(labels: List<CharSequence>, chosen: Int, pick: (Int) -> Unit) = apply { items = labels.toTypedArray(); singleChoice = true; checked = chosen; onItem = pick }
    fun positive(label: CharSequence, run: (() -> Unit)? = null) = apply { positive = label; onPositive = { run?.invoke(); true } }
    fun positive(res: Int, run: (() -> Unit)? = null) = positive(context.getText(res), run)
    /** A positive button that closes only when [check] says so (it shows its own error on a field otherwise). */
    fun positiveChecked(label: CharSequence, check: () -> Boolean) = apply { positive = label; onPositive = check }
    fun negative(label: CharSequence, run: (() -> Unit)? = null) = apply { negative = label; onNegative = run }
    fun negative(res: Int, run: (() -> Unit)? = null) = negative(context.getText(res), run)
    fun neutral(label: CharSequence, run: (() -> Unit)? = null) = apply { neutral = label; onNeutral = run }
    fun cancelable(c: Boolean) = apply { cancelable = c }
    fun onCancel(run: () -> Unit) = apply { onCancel = run }
    fun onDismiss(run: () -> Unit) = apply { onDismiss = run }

    /** Show it: through the app's kit when there is one. */
    fun show(): JbShown = JbPopups.show(this)
}

/** A pop-up on screen. */
class JbShown(val dialog: Dialog, private val button: (Int) -> android.widget.Button?) {
    /** `DialogInterface.BUTTON_POSITIVE` / `_NEGATIVE` / `_NEUTRAL`, or null when the pop-up has no such button. */
    fun button(which: Int): android.widget.Button? = button.invoke(which)
    val isShowing: Boolean get() = dialog.isShowing
    fun dismiss() = dialog.dismiss()
    fun cancel() = dialog.cancel()
}

/** The stock dialog, for a JoyBrush with no app around it (unit tests, benches). Never what a person sees in the app. */
internal object StockAsk {
    /** A ticked row's spoken name, as the kit's (`dialogkit_row_ticked`). */
    fun tickedName(label: CharSequence, on: Boolean): String = "$label: ${if (on) "on" else "off"}"

    fun show(a: JbAsk): JbShown {
        val b = android.app.AlertDialog.Builder(a.context)
        a.title?.let { b.setTitle(it) }
        a.message?.let { b.setMessage(it) }
        var holder: android.app.AlertDialog? = null
        val labels = a.items
        if (labels != null && !a.singleChoice) {
            // A menu as a column of buttons (what JoyBrush's own panels were), so a bench can press a row by its words.
            val column = android.widget.LinearLayout(a.context).apply { orientation = android.widget.LinearLayout.VERTICAL }
            labels.forEachIndexed { i, label ->
                column.addView(android.widget.Button(a.context).apply {
                    text = label; isAllCaps = false
                    a.ticks?.getOrNull(i)?.let { on -> contentDescription = tickedName(label, on) }
                    setOnClickListener { holder?.dismiss(); a.onItem?.invoke(i) }
                })
            }
            a.view?.let { column.addView(it) }
            b.setView(column)
        } else {
            a.view?.let { b.setView(it) }
            if (labels != null) b.setSingleChoiceItems(labels, a.checked) { _, i -> a.onItem?.invoke(i) }
        }
        a.positive?.let { b.setPositiveButton(it, null) }
        a.negative?.let { b.setNegativeButton(it) { _, _ -> a.onNegative?.invoke() } }
        a.neutral?.let { b.setNeutralButton(it) { _, _ -> a.onNeutral?.invoke() } }
        b.setCancelable(a.cancelable)
        a.onCancel?.let { run -> b.setOnCancelListener { run() } }
        a.onDismiss?.let { run -> b.setOnDismissListener { run() } }
        val d = b.create()
        holder = d
        d.show()
        // Set after show (the buttons exist from then on): the positive button decides whether the pop-up closes.
        d.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
            if (a.onPositive?.invoke() != false) d.dismiss()
        }
        // No and the third answer close at once (the stock dialog closes them through a posted message).
        d.getButton(android.content.DialogInterface.BUTTON_NEGATIVE)?.setOnClickListener { d.dismiss(); a.onNegative?.invoke() }
        d.getButton(android.content.DialogInterface.BUTTON_NEUTRAL)?.setOnClickListener { d.dismiss(); a.onNeutral?.invoke() }
        return JbShown(d) { d.getButton(it) }
    }
}
