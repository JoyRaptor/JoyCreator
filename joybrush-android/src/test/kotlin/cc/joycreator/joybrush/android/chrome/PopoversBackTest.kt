package cc.joycreator.joybrush.android.chrome

import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * 12-10 (tablet, Android 13+): Back with a JoyBrush menu open ended JoyBrush, which can lose an unsaved drawing. The app
 * opts into Android 13's back callbacks, so `onBackPressed` never runs there; a Back step must be held while a menu is
 * open, close only the menu, and let go once nothing is open (Back then leaves JoyBrush as usual).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PopoversBackTest {
    private val context = RuntimeEnvironment.getApplication()
    private val kit = ChromeKit(context)
    private val host = FrameLayout(context)

    init {
        host.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, 1080, 2000)
    }

    /** A stand-in for the window's back dispatcher: what is registered, and Back pressed on the newest step. */
    private class Window {
        val steps = mutableListOf<() -> Unit>()
        var leftJoyBrush = 0
        fun register(step: () -> Unit): Any { steps.add(step); return step }
        fun unregister(token: Any) { steps.remove(token) }
        fun pressBack() { if (steps.isEmpty()) leftJoyBrush++ else steps.last().invoke() }
    }

    private fun watch(popovers: Popovers, window: Window, chat: BooleanArray = booleanArrayOf(false)): BackWatch {
        val w = BackWatch(
            anyOpen = { chat[0] || popovers.isOpen },
            closeOne = { if (chat[0]) { chat[0] = false; true } else if (popovers.isOpen) { popovers.close(); true } else false },
            register = window::register,
            unregister = window::unregister)
        popovers.onOpenChanged = { w.sync() }
        return w
    }

    @Test fun backWithAMenuOpenClosesOnlyTheMenu() {
        val popovers = Popovers(kit, host)
        val window = Window()
        val w = watch(popovers, window)
        val anchor = View(context).also { host.addView(it, FrameLayout.LayoutParams(40, 40)) }

        popovers.show(TextView(context).apply { text = "Layers" }, anchor)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue("a Back step is held while the menu is open", w.watching)

        window.pressBack()
        assertFalse("Back closed the menu", popovers.isOpen)
        assertEquals("Back did not leave JoyBrush", 0, window.leftJoyBrush)
        assertTrue("nothing open: the step is let go", window.steps.isEmpty())

        window.pressBack()
        assertEquals("with nothing open, Back leaves JoyBrush as usual", 1, window.leftJoyBrush)
    }

    @Test fun aSheetIsHeldToo_andATapOutsideLetsGo() {
        val popovers = Popovers(kit, host)
        val window = Window()
        val w = watch(popovers, window)

        popovers.showSheet(TextView(context).apply { text = "Brushes" }, maxWidthDp = 600f, alignEnd = false)
        assertTrue(w.watching)
        popovers.close()                                   // a tap outside, or a row that closes it
        assertFalse("closing any way lets the step go", w.watching)
        assertTrue(window.steps.isEmpty())
    }

    @Test fun theChatClosesFirstThenTheMenu() {
        val popovers = Popovers(kit, host)
        val window = Window()
        val chat = booleanArrayOf(false)
        val w = watch(popovers, window, chat)
        val anchor = View(context).also { host.addView(it, FrameLayout.LayoutParams(40, 40)) }

        popovers.show(TextView(context).apply { text = "More" }, anchor)
        chat[0] = true; w.sync()
        assertEquals("one step for everything open", 1, window.steps.size)

        window.pressBack()
        assertFalse("the chat closed first", chat[0])
        assertTrue("the menu stays for the next Back", popovers.isOpen)
        window.pressBack()
        assertFalse(popovers.isOpen)
        assertEquals(0, window.leftJoyBrush)
        assertTrue(window.steps.isEmpty())
    }

    @Test fun openingOneMenuOverAnotherKeepsOneStep() {
        val popovers = Popovers(kit, host)
        val window = Window()
        watch(popovers, window)
        val anchor = View(context).also { host.addView(it, FrameLayout.LayoutParams(40, 40)) }

        popovers.show(TextView(context), anchor)
        popovers.show(TextView(context), anchor)          // closes the first, opens the second
        assertEquals(1, window.steps.size)
        window.pressBack()
        assertFalse(popovers.isOpen)
        assertEquals(0, window.leftJoyBrush)
    }
}
