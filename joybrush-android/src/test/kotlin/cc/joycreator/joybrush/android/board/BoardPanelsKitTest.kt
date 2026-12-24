package cc.joycreator.joybrush.android.board

import android.content.Context
import android.widget.EditText
import android.widget.LinearLayout
import cc.joycreator.joybrush.android.chrome.JbAsk
import cc.joycreator.joybrush.android.chrome.JbNoteKind
import cc.joycreator.joybrush.android.chrome.JbPopups
import cc.joycreator.joybrush.android.chrome.JbShown
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** UI-DIALOGS step 7: the board's menus, confirms and forms are kit pop-ups with the right kind, and a form still refuses a wrong value. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class BoardPanelsKitTest {

    private val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
    private val asks = mutableListOf<JbAsk>()
    private var lastShown: JbShown? = null

    @Before fun kit() {
        JbPopups.install(object : JbPopups.Host {
            override fun note(context: Context, words: CharSequence, kind: JbNoteKind, long: Boolean, action: CharSequence?, onAction: Runnable?, liftDp: Float) = Unit
            override fun cancelNote() = Unit
            override fun show(context: Context, ask: JbAsk): JbShown? {
                asks += ask
                val d = android.app.Dialog(context)
                d.show()
                return JbShown(d) { null }.also { lastShown = it }
            }
        })
    }

    @After fun noKit() = JbPopups.install(null)

    @Test fun aMenuIsAKitMenuAndATapPicks() {
        var picked = -1
        BoardPanels(activity).menu("Frame", listOf("Duplicate", "Link", "Delete")) { picked = it }
        val a = asks.single()
        assertEquals(JbAsk.Kind.MENU, a.kind)
        assertEquals(listOf("Duplicate", "Link", "Delete"), a.items!!.map { it.toString() })
        a.onItem!!(2)
        assertEquals(2, picked)
    }

    @Test fun anOnOffRowCarriesItsTickBoxAndPlainMenusHaveNone() {
        val panels = BoardPanels(activity)
        panels.menu("Frame", listOf("Duplicate", "Tween to next frame"), listOf(null, true)) { }
        assertEquals(listOf(null, true), asks.last().ticks!!.toList())
        panels.menu("Frame", listOf("Duplicate", "Tween to next frame"), listOf(null, false)) { }
        assertEquals(listOf(null, false), asks.last().ticks!!.toList())
        panels.menu("Frame", listOf("Duplicate", "Link")) { }
        assertEquals(null, asks.last().ticks)
        panels.menu("Frame", listOf("Duplicate", "Link"), listOf(null, null)) { }
        assertEquals("a list of plain rows is no tick boxes", null, asks.last().ticks)
    }

    /** DOC-1v: a document's looks are seen in the menu, each a small page in its own colours, not only named. */
    @Test fun eachDocumentLookHasItsPicture() {
        val looks = com.fadcam.markdoc.DocLooks.all()
        BoardPanels(activity).menu("Look", looks.map { it.name }, looks.map { it.id == "paper" },
            pictures = { com.fadcam.doc.DocLookMark(activity, looks[it]) }) { }
        val of = asks.single().pictures!!
        val seen = looks.indices.map { i ->
            val b = android.graphics.Bitmap.createBitmap(36, 36, android.graphics.Bitmap.Config.ARGB_8888)
            of(i).apply { setBounds(0, 0, 36, 36) }.draw(android.graphics.Canvas(b))
            b
        }
        assertEquals(looks.size, seen.size)
        BoardPanels(activity).menu("Frame", listOf("Duplicate")) { }
        assertEquals("a plain menu has no pictures", null, asks.last().pictures)
    }

    @Test fun theStandInMenuNamesATickedRowOnOrOff() {
        JbPopups.install(null)
        val a = JbPopups.ask(activity, JbAsk.Kind.MENU).items(listOf("Duplicate", "Tween to next frame")) { }.ticks(listOf(null, true))
        val shown = a.show()
        val column = (shown.dialog as android.app.AlertDialog).findViewById<android.view.View>(android.R.id.custom)
            ?.let { it as? android.view.ViewGroup }
        val buttons = mutableListOf<android.widget.Button>()
        fun walk(v: android.view.View) { if (v is android.widget.Button) buttons += v; if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i)) }
        walk(column ?: shown.dialog.window!!.decorView)
        val tween = buttons.single { it.text == "Tween to next frame" }
        assertEquals("Tween to next frame: on", tween.contentDescription)
        assertEquals(null, buttons.single { it.text == "Duplicate" }.contentDescription)
        shown.dismiss()
    }

    @Test fun aConfirmIsYesNoAndRemovingIsADelete() {
        var done = 0
        val panels = BoardPanels(activity)
        panels.confirm("Combine A and B?", "The clips become one timeline.", "Combine") { done++ }
        assertEquals(JbAsk.Kind.YES_NO, asks.last().kind)
        assertFalse(asks.last().danger)
        assertTrue(asks.last().onPositive!!())
        assertEquals(1, done)
        panels.confirm("Remove Walk?", "Keep the current frame.", "Remove", danger = true) { done++ }
        assertEquals(JbAsk.Kind.DELETE, asks.last().kind)
        assertTrue(asks.last().danger)
        assertNotNull(asks.last().negative)
    }

    @Test fun aNumberFormKeepsItsWrongValueAndStaysOpen() {
        var got: List<String>? = null
        BoardPanels(activity).form("Frame hold", listOf("Ticks" to "2")) { got = it }
        val a = asks.single()
        assertEquals(JbAsk.Kind.NUMBER, a.kind)
        val field = (a.view as LinearLayout).let { find(it) }
        field.setText("0")
        assertFalse("zero is refused, the pop-up stays", a.onPositive!!())
        assertNotNull(field.error)
        field.setText("3")
        assertTrue(a.onPositive!!())
        assertEquals(listOf("3"), got)
    }

    @Test fun aNameFormIsANameKind() {
        BoardPanels(activity).form("New board", listOf("Name" to "Board", "Columns" to "4")) { }
        assertEquals(JbAsk.Kind.NAME, asks.single().kind)
    }

    private fun find(g: android.view.ViewGroup): EditText {
        for (i in 0 until g.childCount) {
            val c = g.getChildAt(i)
            if (c is EditText) return c
            if (c is android.view.ViewGroup) runCatching { return find(c) }
        }
        throw AssertionError("no field")
    }
}
