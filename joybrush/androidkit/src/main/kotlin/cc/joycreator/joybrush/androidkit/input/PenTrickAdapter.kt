package cc.joycreator.joybrush.androidkit.input

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import cc.joycreator.joybrush.core.input.ClickResolver
import cc.joycreator.joybrush.core.input.PenSlot
import cc.joycreator.joybrush.core.input.PenTrick
import cc.joycreator.joybrush.core.input.PenTrickMapper
import cc.joycreator.joybrush.core.input.PenTricksSettings

/**
 * The Android end of the pen's side button and remote button (W1-P030, W1-P031). It reads motion and key events, lets
 * [PenTrickMapper] decide, and hands each resulting [PenTrick] to [onTrick]. It never draws, never consumes a motion
 * event, and does nothing while a stroke is in flight, so it cannot break a line.
 *
 * Feed it from the canvas's raw-event tap ([onMotion]) and from the screen's key events ([onKey]). Main thread only.
 * Needs a real S Pen on the Note 9 to be proved: the button bit and the remote's keycodes are what Android documents,
 * not something a PC test can see.
 */
class PenTrickAdapter(
    settings: () -> PenTricksSettings,
    private val onTrick: (PenTrick) -> Unit,
    private val handler: Handler = Handler(Looper.getMainLooper()),
) {
    /** When the event being read happened, by Android's own word: a busy screen hears of a press late. */
    private var stamp: Long? = null
    private val mapper = PenTrickMapper(settings, { stamp ?: SystemClock.uptimeMillis() })
    private val tricks = settings

    /** True while the pen is touching the screen: a stroke may be in flight, so buttons wait. */
    private var touching = false
    private var heldKey = 0

    private val pollNow = object : Runnable {
        override fun run() {
            for (t in mapper.poll()) fire(t)
            reschedulePoll()
        }
    }

    private val holdCheck = Runnable {
        if (heldKey != 0) fire(mapper.onKey(heldKey, true, 0, touching))
    }

    /** A hover or touch event from the canvas. Only the pen's events count; fingers and mice are ignored. */
    fun onMotion(ev: MotionEvent) {
        val tool = ev.getToolType(0)
        if (tool != MotionEvent.TOOL_TYPE_STYLUS && tool != MotionEvent.TOOL_TYPE_ERASER) return
        val a = ev.actionMasked
        when (a) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> touching = true
            // A hover means the tip is off the glass, so no stroke can be in flight (also heals a missed UP).
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL,
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> touching = false
            MotionEvent.ACTION_HOVER_EXIT -> { mapper.onPenGone(); return }
        }
        val down = (ev.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY) != 0
        stamp = ev.eventTime
        val trick = try { mapper.onSideButton(down, strokeActive = touching) } finally { stamp = null }
        fire(trick)
        reschedulePoll()
    }

    /** A key event from the screen. True when it was the remote button and a trick is assigned to it, so the system leaves it alone. */
    fun onKey(ev: KeyEvent): Boolean {
        if (!mapper.handles(ev.keyCode) || PenTrickMapper.isHeadset(ev.device?.name)) return false
        val assigned = REMOTE_SLOTS.any { tricks().of(it) != PenTrick.NONE }
        if (!assigned) return false
        val down = ev.action == KeyEvent.ACTION_DOWN
        if (down) { if (heldKey == 0) handler.postDelayed(holdCheck, PenTrickMapper.REMOTE_HOLD_MS + 20) ; heldKey = ev.keyCode }
        else { heldKey = 0; handler.removeCallbacks(holdCheck) }
        stamp = ev.eventTime
        val trick = try { mapper.onKey(ev.keyCode, down, ev.repeatCount, touching) } finally { stamp = null }
        fire(trick)
        reschedulePoll()
        return true
    }

    /** Stop any waiting timers (the screen is going away). */
    fun stop() {
        handler.removeCallbacks(pollNow)
        handler.removeCallbacks(holdCheck)
        heldKey = 0
        mapper.onPenGone()
    }

    private fun fire(t: PenTrick?) {
        if (t == null || t == PenTrick.NONE) return
        try { onTrick(t) } catch (e: RuntimeException) {
            // A button must never take the screen down; the trick simply does not happen.
            android.util.Log.w("JoyBrushPenTrick", "trick $t failed", e)
        }
    }

    private fun reschedulePoll() {
        handler.removeCallbacks(pollNow)
        if (mapper.waiting) handler.postDelayed(pollNow, ClickResolver.DEFAULT_WINDOW_MS + 30)
    }

    private companion object {
        val REMOTE_SLOTS = listOf(PenSlot.REMOTE_PRESS, PenSlot.REMOTE_HOLD, PenSlot.REMOTE_DOUBLE)
    }
}
