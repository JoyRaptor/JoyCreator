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
         * The looks as picture chips the person picks from, previewing [sample]. With [inUse], the key of the look the
         * words are in, that look is marked and [onPick] hears only what the person taps. Without it the first look is
         * chosen when the list arrives, and [onPick] hears it.
         */
        fun picker(context: Context, sample: String, inUse: String?, onPick: (String?) -> Unit): View

        /** The words are being drawn and the pop-up closes after: nothing in [picker], one this host made, moves any more. */
        fun still(picker: View) {}

        /**
         * [words] drawn in the look [lookKey], see-through, at [letterPx] px to the em, as the look stands once its
         * letters have arrived. [done] gets the picture (the caller owns it) or null when it could not be drawn, and the
         * px to the em it was really drawn at (a picture has a largest size, so long words come back smaller). A slow
         * phone can take a minute over it: [wanted] is asked now and then, from any thread, and false gives it up.
         */
        fun render(context: Context, lookKey: String, words: String, letterPx: Double, wanted: () -> Boolean, done: (Bitmap?, Double) -> Unit)

        /**
         * The room a picture from [render] has round its letters for this look's shadow and sparkles, in letter sizes: left,
         * top, right, bottom. Null when the look is not one a [picker] has offered.
         */
        fun room(lookKey: String): DoubleArray?

        /**
         * W1-P037 ink as letters: [ink] (the selected paint, straight alpha, as it stands) dressed in the look [lookKey]
         * as the letters, its marks drawn the size they are in [ink]. [done] gets the picture and where its top-left goes
         * in [ink]'s pixels, or null when it could not be drawn. The caller leaves [ink] alone after. [wanted] as in [render].
         */
        fun dressInk(context: Context, lookKey: String, ink: Bitmap, wanted: () -> Boolean, done: (Dressed?) -> Unit)
    }

    /** A dressed drawing: [picture] (the caller owns it) with its top-left at ([x], [y]) in the drawing's pixels. */
    class Dressed(val picture: Bitmap, val x: Int, val y: Int)

    @Volatile private var host: Host? = null

    @JvmStatic fun install(h: Host?) { host = h }
    @JvmStatic fun installed(): Boolean = host != null
    internal fun host(): Host? = host
}
