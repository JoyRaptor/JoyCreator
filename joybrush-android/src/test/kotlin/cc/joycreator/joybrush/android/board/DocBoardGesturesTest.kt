package cc.joycreator.joybrush.android.board

import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.CanvasGestures
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * DOC-1h/1i: the finger's part of document boards and hidden-UI taps, through the real gesture machine.
 * D1: a one-finger drag goes to the document first and the page takes only what is left. G1: before a pen has been seen
 * (fingers draw) a finger tap reaches nothing; once one has, the tap is reported where it landed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DocBoardGesturesTest {
    private val view = ViewTransform()
    private val taps = mutableListOf<Pair<Float, Float>>()
    private val gestures = CanvasGestures(view, {}, {}, {}, {}).apply { onFingerTap = { x, y -> taps += x to y } }

    private fun ev(action: Int, x: Float, y: Float, t: Long) = MotionEvent.obtain(0L, t, action, x, y, 0)

    @Test fun beforeAPenIsSeenAFingerTapReachesNoBoard() {
        gestures.fingersNavigate = false
        gestures.onEvent(ev(MotionEvent.ACTION_DOWN, 100f, 200f, 0)); gestures.onEvent(ev(MotionEvent.ACTION_UP, 100f, 200f, 50))
        assertTrue(taps.isEmpty())
    }

    @Test fun afterAPenAFingerTapIsReportedWhereItLanded() {
        gestures.fingersNavigate = true
        gestures.onEvent(ev(MotionEvent.ACTION_DOWN, 100f, 200f, 0)); gestures.onEvent(ev(MotionEvent.ACTION_UP, 101f, 201f, 50))
        assertEquals(listOf(100f to 200f), taps)
    }

    // E1 play-while-held: the press starts it where the finger lands, the lift ends it; a second finger ends it too;
    // before a pen has been seen nothing is pressed (G1).
    @Test fun aHoldIsReportedFromDownToUp() {
        val log = mutableListOf<String>()
        gestures.onFingerPress = { x, y -> log += "press $x,$y" }
        gestures.onFingerRelease = { log += "release" }
        gestures.fingersNavigate = false
        gestures.onEvent(ev(MotionEvent.ACTION_DOWN, 10f, 20f, 0)); gestures.onEvent(ev(MotionEvent.ACTION_UP, 10f, 20f, 900))
        assertEquals(emptyList<String>(), log)
        gestures.fingersNavigate = true
        gestures.onEvent(ev(MotionEvent.ACTION_DOWN, 10f, 20f, 1000))
        assertEquals(listOf("press 10.0,20.0"), log)
        gestures.onEvent(ev(MotionEvent.ACTION_UP, 10f, 20f, 1900))
        assertEquals(listOf("press 10.0,20.0", "release"), log)
    }

    @Test fun aDragGoesToTheDocumentFirstThenThePagePansByTheRest() {
        gestures.fingersNavigate = true
        var ended = 0
        gestures.fingerScroll = object : CanvasGestures.FingerScroll {
            // The document takes all of every vertical move and none of the sideways one.
            override fun move(startX: Float, startY: Float, dx: Float, dy: Float) = floatArrayOf(dx, 0f)
            override fun end() { ended++ }
        }
        gestures.onEvent(ev(MotionEvent.ACTION_DOWN, 100f, 200f, 0))
        gestures.onEvent(ev(MotionEvent.ACTION_MOVE, 130f, 120f, 16))
        gestures.onEvent(ev(MotionEvent.ACTION_UP, 130f, 120f, 400))
        assertEquals(30f, view.panX, 0.001f)
        assertEquals(0f, view.panY, 0.001f)
        assertEquals(1, ended)
        assertTrue("a drag is not a tap", taps.isEmpty())
    }
}
