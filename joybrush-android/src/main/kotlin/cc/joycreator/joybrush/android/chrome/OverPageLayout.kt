package cc.joycreator.joybrush.android.chrome

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.widget.FrameLayout
import cc.joycreator.joybrush.androidkit.input.RestingHand

/**
 * What lies on the page and can be taken hold of there: the pinned reference, the guides, the symmetry widget, the boards'
 * handles. A finger landing while the pen hovers or has just lifted is the pen's hand and takes hold of none of them (12-23);
 * it goes on to the canvas, which knows a palm too.
 */
@SuppressLint("ViewConstructor")
class OverPageLayout(context: Context, private val hand: RestingHand) : FrameLayout(context) {
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ev.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER && hand.isHandNow()) return false
        return super.dispatchTouchEvent(ev)
    }
}
