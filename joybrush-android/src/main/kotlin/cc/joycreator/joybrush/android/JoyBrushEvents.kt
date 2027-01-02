package cc.joycreator.joybrush.android

/**
 * What JoyBrush tells the app around it, without depending on it (this module cannot see the app's classes).
 * BOT5-d: [drew] when the person leaves the screen after drawing at least one stroke; the app turns the first one
 * ever into Joybot's "first drawing" show-off (FadCamApplication sets [onDrawn]). Never throws into JoyBrush.
 */
object JoyBrushEvents {
    @JvmStatic @Volatile var onDrawn: Runnable? = null

    @JvmStatic fun drew() {
        try { onDrawn?.run() } catch (_: RuntimeException) { }
    }

    /** A finger or the pen is down on JoyBrush's screen: what moves for its own sake rests until it lifts (JoybotRecords). */
    @JvmStatic @Volatile var touching: Boolean = false

    /** Asked for when the menu over the lock screen opens: how to stop what the app is recording now, null when nothing is. */
    @JvmStatic @Volatile var recording: java.util.concurrent.Callable<Runnable?>? = null

    @JvmStatic fun stopper(): Runnable? = try { recording?.call() } catch (_: Exception) { null }
}
