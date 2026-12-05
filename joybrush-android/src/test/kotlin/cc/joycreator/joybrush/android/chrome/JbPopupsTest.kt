package cc.joycreator.joybrush.android.chrome

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** UI-DIALOGS step 7: JoyBrush's messages and questions reach the app's kit, made plain; without the app, stock stands in. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class JbPopupsTest {

    private val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()

    class FakeHost : JbPopups.Host {
        val notes = mutableListOf<Pair<String, JbNoteKind>>()
        var lastAction: Runnable? = null
        var lastLift = 0f
        val asks = mutableListOf<JbAsk>()
        override fun note(context: Context, words: CharSequence, kind: JbNoteKind, long: Boolean, action: CharSequence?, onAction: Runnable?, liftDp: Float) {
            notes += words.toString() to kind; lastAction = onAction; lastLift = liftDp
        }
        override fun cancelNote() = Unit
        override fun show(context: Context, ask: JbAsk): JbShown? {
            asks += ask
            val d = Dialog(context)
            return JbShown(d) { null }
        }
    }

    @After fun noHost() = JbPopups.install(null)

    @Test fun aMessageGoesToTheAppsBannerWithTheKindItReadsAs() {
        val host = FakeHost().also { JbPopups.install(it) }
        JbPopups.note(activity, "That picture could not be opened")
        assertEquals(listOf("That picture could not be opened" to JbNoteKind.FILE_ERROR), host.notes)
        assertNull("no stock toast when the app has a banner", ShadowToast.getLatestToast())
    }

    @Test fun aTechnicalTailIsNeverShown() {
        val host = FakeHost().also { JbPopups.install(it) }
        JbPopups.note(activity, "Couldn't export. Your drawing is safe. this PNG renderer supports raster layers only")
        assertEquals("Couldn't export. Your drawing is safe.", host.notes.single().first)
    }

    @Test fun aNamedKindWinsOverTheGuessAndTheActionAndLiftReachTheBanner() {
        val host = FakeHost().also { JbPopups.install(it) }
        var pasted = 0
        JbPopups.note(activity, "Lines cut.", JbNoteKind.DONE, action = "Paste", onAction = Runnable { pasted++ }, liftDp = 40f)
        host.lastAction!!.run()
        assertEquals(1, pasted)
        assertEquals(40f, host.lastLift)
    }

    @Test fun aMessageFromAnotherThreadArrivesOnTheMainThread() {
        val host = FakeHost().also { JbPopups.install(it) }
        val t = Thread { JbPopups.note(activity, "Copy saved") }
        t.start(); t.join()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(JbNoteKind.DONE, host.notes.single().second)
    }

    @Test fun withoutTheAppAStockToastStandsIn() {
        JbPopups.note(activity, "Copy saved")
        assertEquals("Copy saved", ShadowToast.getTextOfLatestToast())
    }

    @Test fun aQuestionGoesToTheKitWithItsKind() {
        val host = FakeHost().also { JbPopups.install(it) }
        JbPopups.ask(activity, JbAsk.Kind.DELETE, danger = true).title("Remove board?").positive("Remove").negative("Cancel").show()
        val a = host.asks.single()
        assertEquals(JbAsk.Kind.DELETE, a.kind)
        assertTrue(a.danger)
        assertEquals("Remove", a.positive)
    }

    @Test fun aQuestionsTechnicalTailIsNeverShown() {
        val host = FakeHost().also { JbPopups.install(it) }
        JbPopups.ask(activity, JbAsk.Kind.ERROR_FILE)
            .message("This drawing didn't open. Your saved copy is safe. entry \"document.json\" is missing").show()
        assertEquals("This drawing didn't open. Your saved copy is safe.", host.asks.single().message.toString())
    }

    @Test fun withoutTheAppTheStockDialogKeepsAFormOpenUntilItsValueIsRight() {
        var ok = false
        val shown = JbPopups.ask(activity, JbAsk.Kind.NAME).title("Name").positiveChecked("Save") { ok }.negative("Cancel").show()
        shadowOf(Looper.getMainLooper()).idle()
        val save = shown.button(DialogInterface.BUTTON_POSITIVE)
        assertNotNull(save)
        save!!.performClick()
        assertTrue("a wrong value keeps it open", shown.isShowing)
        ok = true
        save.performClick()
        assertFalse(shown.isShowing)
    }
}
