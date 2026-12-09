package cc.joycreator.joybrush.android.select

import android.view.MotionEvent

/**
 * G15 (K11): how many fingers rest on the screen, from the window's whole touch stream (the root sees every pointer,
 * pen and fingers together, before any child splits them). A pen scrubbing Select's count while a thumb rests anywhere
 * ADDS to the selection, as the ＋ chip does.
 */
class RestingFingers {
    var count = 0
        private set

    fun seen(event: MotionEvent) {
        count = after(event.actionMasked, event.actionIndex, List(event.pointerCount) { event.getToolType(it) })
    }

    companion object {
        /** Fingers still down once an event with these pointers ([toolTypes]) and this action has happened. */
        fun after(actionMasked: Int, actionIndex: Int, toolTypes: List<Int>): Int = when (actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 0
            MotionEvent.ACTION_POINTER_UP -> toolTypes.indices.count { it != actionIndex && toolTypes[it] == MotionEvent.TOOL_TYPE_FINGER }
            else -> toolTypes.count { it == MotionEvent.TOOL_TYPE_FINGER }
        }
    }
}
