package cc.joycreator.joybrush.android.text

import android.content.Context
import android.graphics.Bitmap
import android.view.View

/**
 * JB-TEXT (W1-P037): JoyBrush's door to TextLab. The looks, their picture chips and the engine that draws them live in
 * the app (`cc.joycreator.textlab`); JoyBrush is its own module and cannot reach them, so the app hands it a [Host] at
 * start-up (`FadCamApplication`), as it does for [cc.joycreator.joybrush.android.chrome.JbPopups]. Without a host (unit
 * tests, a bench) there is no Text button.
 */
object JbTextLooks {

    /** What the app provides. Every member is called on the main thread; [render] answers on the main thread. */
    interface Host {
        /**
         * The looks as picture chips the person picks from, previewing [sample]. [onPick] hears the chosen look's key
         * (the first look is chosen when the list arrives; null while there is none).
         */
        fun picker(context: Context, sample: String, onPick: (String?) -> Unit): View

        /**
         * [words] drawn in the look [lookKey], see-through, at [letterPx] px to the em, as the look stands once its
         * letters have arrived. [done] gets the picture (the caller owns it) or null when it could not be drawn.
         */
        fun render(context: Context, lookKey: String, words: String, letterPx: Double, done: (Bitmap?) -> Unit)
    }

    @Volatile private var host: Host? = null

    @JvmStatic fun install(h: Host?) { host = h }
    @JvmStatic fun installed(): Boolean = host != null
    internal fun host(): Host? = host
}
