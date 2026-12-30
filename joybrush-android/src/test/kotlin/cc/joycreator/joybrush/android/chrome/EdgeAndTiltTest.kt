package cc.joycreator.joybrush.android.chrome

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import cc.joycreator.joybrush.android.JoyBrushActivity
import cc.joycreator.joybrush.androidkit.JbCanvasView
import cc.joycreator.joybrush.core.brush.BrushPreset
import cc.joycreator.joybrush.core.brush.MEDIUM_DRY
import cc.joycreator.joybrush.core.brush.MEDIUM_PASTE
import cc.joycreator.joybrush.core.brush.MEDIUM_WET
import cc.joycreator.joybrush.core.brush.MediaPresets
import cc.joycreator.joybrush.core.chrome.ToolMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * Two reports of the owner's (12-27, a Note 20): the tool strip dragged to the right edge stood about a centimetre off it,
 * and the tilt pad showed for brushes nothing runs with. The whole JoyBrush screen, in that phone's shape: a hole for the
 * camera at the top, a gesture bar at the foot and gesture zones along both sides.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w412dp-h915dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeAndTiltTest {
    private val activity: JoyBrushActivity
    private val strip: ToolStripView
    private val column: LayerColumnView
    private val pad: TiltPadView
    private val over: FrameLayout
    private val wet = MediaPresets.ALL.filter { it.media!!.medium == MEDIUM_WET }
    private val neatOil = MediaPresets.ALL.first { it.media!!.medium == MEDIUM_PASTE && it.media!!.isHair && it.media!!.thinner == 0 }

    init {
        RuntimeEnvironment.getApplication().getSharedPreferences("joybrush_chrome", Context.MODE_PRIVATE).edit()
            .clear().putBoolean("tilt_pad", true).commit()
        activity = Robolectric.buildActivity(JoyBrushActivity::class.java).setup().get()
        strip = field("strip") as ToolStripView
        column = field("column") as LayerColumnView
        pad = field("tiltPad") as TiltPadView
        over = field("overlaysView") as FrameLayout
        idle(5000)
        val i = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, dp(30), 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, dp(16)))
            .setInsets(WindowInsetsCompat.Type.systemGestures(), Insets.of(dp(30), dp(30), dp(30), dp(32)))
            .build()
        ViewCompat.dispatchApplyWindowInsets(over, i)
        idle()
    }

    private fun member(name: String) = JoyBrushActivity::class.java.getDeclaredField(name).also { it.isAccessible = true }
    private fun field(name: String): Any? = member(name).get(activity)
    private fun idle(ms: Long = 500) { shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(ms)) }
    private fun dp(v: Int) = v * 3

    private fun layers(open: Boolean) {
        JoyBrushActivity::class.java.getDeclaredMethod("setColumnOpen", Boolean::class.java).also { it.isAccessible = true }.invoke(activity, open)
        idle()
    }

    /** The grip dragged to the right edge, so that the strip's top is [top] px down when it is let go of. */
    private fun dropOnTheRight(top: Int) {
        val grip = ToolStripView::class.java.getDeclaredField("grip").also { it.isAccessible = true }.get(strip) as View
        val at = IntArray(2); grip.getLocationInWindow(at)
        val x0 = at[0] + 10f; val x1 = over.width - 20f
        val y0 = at[1] + 10f; val y1 = y0 + top - strip.top
        fun say(action: Int, x: Float, y: Float) {
            val now = SystemClock.uptimeMillis()
            val e = MotionEvent.obtain(now, now, action, x, y, 0)
            grip.dispatchTouchEvent(e); e.recycle()
        }
        say(MotionEvent.ACTION_DOWN, x0, y0)
        for (k in 1..5) say(MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * k / 5, y0 + (y1 - y0) * k / 5)
        say(MotionEvent.ACTION_UP, x1, y1)
        idle()
    }

    private fun hugs(why: String) {
        assertTrue("the strip is laid out", strip.width > 0 && strip.height > 0)
        assertEquals("$why: the strip ends at the screen's edge", over.width, strip.right)
    }

    private fun clearOfLayers() = assertTrue("strip ${strip.top}..${strip.bottom}, layers ${column.top}..${column.bottom}",
        strip.top >= column.bottom || strip.bottom <= column.top || strip.right <= column.left)

    // ── the edge ──

    @Test fun onTheRightItHugsTheEdge() {
        layers(false)
        dropOnTheRight(dp(150))
        hugs("no layers open")
    }

    @Test fun belowTheOpenLayersItHugsTheEdgeToo() {
        layers(true)
        dropOnTheRight(dp(400))
        hugs("let go below the layers")
        clearOfLayers()
    }

    @Test fun letGoBesideTheLayersItGoesUnderThemAtTheEdge() {
        layers(true)
        dropOnTheRight(dp(90))
        hugs("there is room under the layers")
        clearOfLayers()
        assertTrue("and it is on the screen", strip.bottom <= over.height)
        val under = strip.top
        layers(false)
        hugs("layers shut")
        assertTrue("with the layers shut it is where it was let go of: ${strip.top}, was $under", strip.top < under)
    }

    @Test fun thePadOnTheLeftKeepsNoRoomForLayersOnTheRight() {
        take(wet.first())
        layers(true)
        dropOnTheRight(dp(400))
        assertEquals("as far from the left as from the foot", over.height - over.paddingBottom - pad.bottom, pad.left)
    }

    // ── the tilt pad ──

    private fun take(b: BrushPreset, tuned: Map<String, Float> = emptyMap()) {
        @Suppress("UNCHECKED_CAST")
        member("tuning").set(activity, (field("tuning") as Map<String, Map<String, Float>>) + (b.id to tuned))
        member("tools").set(activity, (field("tools") as ToolMemory).pick(b))
        JoyBrushActivity::class.java.getDeclaredMethod("applyTool").also { it.isAccessible = true }.invoke(activity)
        idle(50)
        assertEquals("the brush is in the hand", b.id, (field("canvas") as JbCanvasView).preset?.id)
    }

    @Test fun thePadAndItsDropShowWithEveryWatercolourBrush() {
        assertTrue(wet.size >= 3)
        for (b in wet) {
            take(b)
            assertTrue("${b.name}: the pad", pad.isShown)
            assertTrue("${b.name}: the water drop", pad.water.isShown && pad.water.width > 0)
        }
    }

    @Test fun thePadIsAwayWhileNothingCanRun() {
        @Suppress("UNCHECKED_CAST") val ink = (field("brushes") as List<BrushPreset>).first { it.media == null }
        val pencil = MediaPresets.ALL.first { it.media!!.medium == MEDIUM_DRY }
        for (b in listOf(ink, pencil, neatOil)) {
            take(wet.first()); assertTrue(pad.isShown)
            take(b)
            assertFalse("${b.name} has nothing that runs", pad.isShown)
        }
        take(wet.first())
        assertTrue("and back with the watercolour", pad.isShown)
    }

    /** Oil with thinner in it runs downhill as well; it has no water of its own to show. */
    @Test fun thinnedOilHasThePadWithoutTheDrop() {
        take(neatOil, mapOf("media.thinner" to 1f))
        assertTrue("thinned oil runs", pad.isShown)
        assertFalse("the drop is the watercolour brush's water", pad.water.isShown)
    }
}
