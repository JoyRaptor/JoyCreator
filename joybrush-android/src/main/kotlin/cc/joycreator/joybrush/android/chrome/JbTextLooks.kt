package cc.joycreator.joybrush.android.chrome

import android.app.Activity
import android.graphics.Bitmap

/**
 * W1-P037: JoyBrush's door to TextLab's looks, for words in a drawing.
 *
 * TextLab lives in the app (`cc.joycreator.textlab`) and JoyBrush is its own module, so, as with [JbPopups], the app
 * hands JoyBrush a [Host] at start-up (`FadCamApplication`). The host asks for the words and a look and draws them;
 * JoyBrush puts the picture down as paint on a new layer (Select's own Paste: one Undo, still selected to move or scale).
 *
 * Without a host (JoyBrush's unit tests, a bench) there is no Words row: a dead button is worse than a missing one.
 */
object JbTextLooks {

    /** What the app provides. Main thread in, main thread out. */
    interface Host {
        /**
         * Ask for words and a look, draw them, and call [done] once on the main thread: the picture (see-through,
         * the caller's to recycle) and a short name for its layer, or a null picture and the reason in plain words
         * (null reason = the person backed out).
         */
        fun ask(activity: Activity, done: (picture: Bitmap?, name: String?, why: String?) -> Unit)
    }

    @Volatile private var host: Host? = null

    @JvmStatic fun install(h: Host?) { host = h }
    @JvmStatic fun installed(): Boolean = host != null
    @JvmStatic fun host(): Host? = host
}
