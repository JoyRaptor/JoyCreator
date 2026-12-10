package cc.joycreator.joybrush.android.select

import android.view.MotionEvent.ACTION_CANCEL
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.ACTION_POINTER_DOWN
import android.view.MotionEvent.ACTION_POINTER_UP
import android.view.MotionEvent.ACTION_UP
import android.view.MotionEvent.TOOL_TYPE_FINGER
import android.view.MotionEvent.TOOL_TYPE_STYLUS
import org.junit.Test
import org.junit.Assert.assertEquals

class RestingFingersTest {
    private val f = TOOL_TYPE_FINGER
    private val pen = TOOL_TYPE_STYLUS

    @Test fun aThumbDownThenThePenLeavesOneRestingFinger() {
        assertEquals(1, RestingFingers.after(ACTION_DOWN, 0, listOf(f)))
        assertEquals(1, RestingFingers.after(ACTION_POINTER_DOWN, 1, listOf(f, pen)))
        assertEquals(1, RestingFingers.after(ACTION_MOVE, 0, listOf(f, pen)))
    }

    @Test fun thePenAloneIsNoRestingFinger() {
        assertEquals(0, RestingFingers.after(ACTION_DOWN, 0, listOf(pen)))
        assertEquals(0, RestingFingers.after(ACTION_MOVE, 0, listOf(pen)))
    }

    @Test fun liftingTheThumbWhileThePenStaysLeavesNone() {
        assertEquals(0, RestingFingers.after(ACTION_POINTER_UP, 0, listOf(f, pen)))
    }

    @Test fun liftingThePenKeepsTheThumb() {
        assertEquals(1, RestingFingers.after(ACTION_POINTER_UP, 1, listOf(f, pen)))
    }

    @Test fun theLastUpOrACancelClearsEverything() {
        assertEquals(0, RestingFingers.after(ACTION_UP, 0, listOf(f)))
        assertEquals(0, RestingFingers.after(ACTION_CANCEL, 0, listOf(f, f, pen)))
    }
}
