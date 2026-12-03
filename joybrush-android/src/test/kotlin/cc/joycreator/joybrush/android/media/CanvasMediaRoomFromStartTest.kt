package cc.joycreator.joybrush.android.media

import android.app.ActivityManager
import android.content.Context
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.androidkit.gl.GlPaintEngine
import cc.joycreator.joybrush.core.layers.LayerBudget
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Cloud job 01 (the owner's Note 20, 11-28): pencil's media room grew to 1116 MB and never let anything go. The room is only
 * enforced when the engine has a budget, and the screen set it only when the layer stack changed (a layer action, an undo, or
 * the Layers column open). Opening a drawing and shading with the column shut left the engine unlimited. The canvas now has
 * the phone's room from the moment it exists.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CanvasMediaRoomFromStartTest {
    @Test fun aNewCanvasHasThePhonesMediaRoomBeforeAnyLayerAction() {
        val context = RuntimeEnvironment.getApplication()
        val ram = 8L shl 30   // a Note 20
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        shadowOf(am).setMemoryInfo(ActivityManager.MemoryInfo().apply { totalMem = ram })
        val canvas = JbCanvasView(context)
        try {
            val engine = JbCanvasView::class.java.getDeclaredField("engine").also { it.isAccessible = true }.get(canvas) as GlPaintEngine
            val room = LayerBudget.mediaBudgetBytes(ram)
            assertEquals("the canvas's own idea of the room", room, canvas.mediaBudgetBytes)
            assertEquals("the engine that lets old paint go when the room is full", room, engine.mediaBudgetBytes)
        } finally {
            canvas.onPause()
        }
    }
}
