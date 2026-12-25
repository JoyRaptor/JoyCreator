package cc.joycreator.joybrush.android

import android.content.Context
import cc.joycreator.joybrush.androidkit.io.PackagedAssets

/**
 * Lets JoyBrush read its papers, grains and watercolour pictures from the app's Android assets when the Play bundle
 * ships them in the install-time asset pack instead of inside the library jar (SHOW-1, Play's 200 MB limit).
 * Called once from the Application; the jar is still asked first, so side-loaded and debug builds are unchanged.
 */
object JoyBrushAssets {
    @JvmStatic
    fun install(context: Context) {
        val assets = context.applicationContext.assets
        PackagedAssets.fallback = { path -> try { assets.open(path) } catch (_: java.io.IOException) { null } }
    }
}
