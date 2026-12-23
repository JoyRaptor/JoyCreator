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
         * letters have arrived. [done] gets the picture (the caller owns it) or null when it could not be drawn, and the
         * px to the em it was really drawn at (a picture has a largest size, so long words come back smaller).
         */
        fun render(context: Context, lookKey: String, words: String, letterPx: Double, done: (Bitmap?, Double) -> Unit)

        /**
         * W1-P037 ink as letters: [ink] (the selected paint, straight alpha, as it stands) dressed in the look [lookKey]
         * as the letters, its marks drawn the size they are in [ink]. [done] gets the picture and where its top-left goes
         * in [ink]'s pixels, or null when it could not be drawn. The caller leaves [ink] alone after.
         */
        fun dressInk(context: Context, lookKey: String, ink: Bitmap, done: (Dressed?) -> Unit)
    }

    /** A dressed drawing: [picture] (the caller owns it) with its top-left at ([x], [y]) in the drawing's pixels. */
    class Dressed(val picture: Bitmap, val x: Int, val y: Int)

    @Volatile private var host: Host? = null

    @JvmStatic fun install(h: Host?) { host = h }
    @JvmStatic fun installed(): Boolean = host != null
    internal fun host(): Host? = host
}
