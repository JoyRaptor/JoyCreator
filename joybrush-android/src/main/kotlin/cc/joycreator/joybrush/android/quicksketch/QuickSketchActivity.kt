package cc.joycreator.joybrush.android.quicksketch

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import cc.joycreator.joybrush.android.JoyBrushLaunch
import cc.joycreator.joybrush.android.library.DrawingLibrary

/**
 * W1-P032: the door for "Quick sketch". A thin shell: it makes the new drawing, hands it to JoyBrush and leaves.
 *
 * It is declared showWhenLocked + turnScreenOn and never asks the lock screen to go away, so the phone stays locked.
 * When the phone is locked, JoyBrush opens in its drawing-only mode ([QuickSketchPolicy.EXTRA_LOCKED]).
 * Nothing is shown to the person if something goes wrong: the screen just closes.
 */
class QuickSketchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = applicationContext
        val locked = QuickSketchPolicy.lockedMode(
            (getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true)
        Thread {
            val go = try { newSketch(app, locked) } catch (e: Exception) { null }
            runOnUiThread {
                if (go != null && !isFinishing) startActivity(go)
                finish()
            }
        }.start()
    }

    private fun newSketch(context: Context, locked: Boolean): Intent? {
        val file = DrawingLibrary.create(context) ?: return null
        val name = QuickSketchName.of(System.currentTimeMillis())
        DrawingLibrary.rename(context, file, name)
        val preset = JoyBrushLaunch.Preset(board = "image", aspect = QuickSketchPolicy.BOARD_ASPECT, name = name)
        return JoyBrushLaunch.put(DrawingLibrary.openIntent(context, file), preset.usable())
            .putExtra(QuickSketchPolicy.EXTRA_LOCKED, locked)
            .also { if (locked) it.setClass(context, LockedJoyBrushActivity::class.java) }
    }
}
