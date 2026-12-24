package cc.joycreator.joybrush.android.hand

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.input.PenTrickAdapter
import cc.joycreator.joybrush.core.input.PenSlot
import cc.joycreator.joybrush.core.input.PenTrick
import cc.joycreator.joybrush.core.input.PenTricksSettings
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The pen's side button is timed by when Android says it was pressed: a busy screen hears of it late and all at once. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class PenTrickAdapterTest {
    private val got = ArrayList<PenTrick>()
    private val slots = PenTricksSettings(PenTricksSettings.DEFAULTS + (PenSlot.SIDE_DOUBLE to PenTrick.NEXT_COLOUR))

    private fun PenTrickAdapter.hover(at: Long, button: Boolean) {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_STYLUS })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { x = 50f; y = 50f })
        val e = MotionEvent.obtain(at, at, MotionEvent.ACTION_HOVER_MOVE, 1, props, coords, 0, if (button) MotionEvent.BUTTON_STYLUS_PRIMARY else 0,
            1f, 1f, 0, 0, InputDevice.SOURCE_STYLUS, 0)
        onMotion(e); e.recycle()
    }

    @Test fun aLongHoldHeardAllAtOnceIsStillAHold() {
        val a = PenTrickAdapter({ PenTricksSettings() }, { got += it }); val t = SystemClock.uptimeMillis()
        a.hover(t, false); a.hover(t + 10, true); a.hover(t + 1010, false)
        assertEquals(emptyList<PenTrick>(), got)
    }

    @Test fun twoPressesFarApartHeardAllAtOnceAreNotADouble() {
        val a = PenTrickAdapter({ slots }, { got += it }); val t = SystemClock.uptimeMillis()
        a.hover(t, true); a.hover(t + 80, false); a.hover(t + 900, true); a.hover(t + 980, false)
        assertEquals(false, PenTrick.NEXT_COLOUR in got)
    }

    @Test fun twoQuickPressesAreADouble() {
        val a = PenTrickAdapter({ slots }, { got += it }); val t = SystemClock.uptimeMillis()
        a.hover(t, true); a.hover(t + 80, false); a.hover(t + 180, true); a.hover(t + 260, false)
        assertEquals(listOf(PenTrick.NEXT_COLOUR), got)
    }
}
