package cc.joycreator.joybrush.android.quicksketch

import cc.joycreator.joybrush.android.JoyBrushActivity

/**
 * W1-P032: JoyBrush for a sketch over the lock screen. The same screen; only its entry in the manifest differs: Android
 * knows before it starts that it may show over the lock screen. JoyBrush takes a few seconds to start in an app that was
 * not running, and a screen that says so only once it is up counts as hidden until then: the lock screen came back over it
 * and the sketch, which ends when it is hidden, closed itself (12-24). The full editor never gets this right.
 */
class LockedJoyBrushActivity : JoyBrushActivity()
