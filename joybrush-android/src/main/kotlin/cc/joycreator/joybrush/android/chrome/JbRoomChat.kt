package cc.joycreator.joybrush.android.chrome

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.view.MotionEvent
import android.view.View

/**
 * JBR-d: Joybot's chat inside JoyBrush, as the other rooms have it (the app's RoomChat, TAB-1 K7b): on a window with
 * room for a panel the chat stands over the drawing as a see-through panel and JoyBrush stays resumed, so his changes
 * land live and your own strokes keep working beside it; on a phone held upright it is his own screen, as before (the
 * K7 rule decides). JoyBrush cannot reach the app's classes, so the app installs the [Host] at start (FadCamApplication);
 * without one JoyBrush opens the chat screen as it always did.
 */
object JbRoomChat {
    /** The chat as JoyBrush holds it: open it from Joybot's button, and forward the screen's life to it. */
    interface Chat {
        fun open(from: View?, intent: Intent)
        /** True while the chat stands inside JoyBrush (not its own screen). */
        fun isOpen(): Boolean
        /** Back closes the chat first; true when it did. */
        fun back(): Boolean
        fun onResume()
        fun onPause()
        fun onDestroy()
        fun onConfigurationChanged(c: Configuration)
        fun onTouch(ev: MotionEvent)
        fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?)
        fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray)
    }

    interface Host {
        /**
         * A chat for [activity]; [afterStep] runs when Joybot finished a step (JoyBrush never paused), [closed] when the
         * chat inside JoyBrush has gone.
         */
        fun attach(activity: Activity, afterStep: () -> Unit, closed: () -> Unit): Chat
    }

    @Volatile private var host: Host? = null

    @JvmStatic fun install(h: Host) { host = h }

    fun host(): Host? = host
}
