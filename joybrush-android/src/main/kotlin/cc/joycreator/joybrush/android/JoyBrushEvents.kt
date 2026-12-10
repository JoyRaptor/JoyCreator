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
}
