package cc.joycreator.joybrush.android.chrome

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import cc.joycreator.joybrush.android.JbScreenRecorder
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** EVD-i: the recording pill shows only while the screen records, counts the time, and a tap stops the recording. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "mdpi")
class RecordingPillTest {

    private class FakeRecorder : JbScreenRecorder.Host {
        var now = JbScreenRecorder.IDLE
        var began = 0L
        var stops = 0
        override fun pause(context: Context) { now = JbScreenRecorder.PAUSED; listener?.run() }
        override fun resume(context: Context) { now = JbScreenRecorder.RECORDING; listener?.run() }
        var listener: Runnable? = null
        override fun state(context: Context) = now
        override fun startedAt() = began
        override fun start(context: Context, withSound: Boolean) { }
        override fun stop(context: Context) { stops++ }
        override fun watch(context: Context, onChange: Runnable): AutoCloseable { listener = onChange; return AutoCloseable { listener = null } }
    }

    @After fun takeAway() = JbScreenRecorder.install(null)

    private fun attached(fake: FakeRecorder): RecordingPill {
        JbScreenRecorder.install(fake)
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val root = FrameLayout(activity)
        activity.setContentView(root)
        val pill = RecordingPill(ChromeKit(activity))
        root.addView(pill)
        ShadowLooper.idleMainLooper()
        return pill
    }

    @Test fun hiddenWhileNothingRecords() {
        val pill = attached(FakeRecorder())
        assertEquals(View.GONE, pill.visibility)
    }

    @Test fun recordingShowsTheTimeAndATapStopsIt() {
        // The test clock starts near zero: move it on so "65 s ago" is a real time.
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(120))
        val fake = FakeRecorder().apply { now = JbScreenRecorder.RECORDING; began = SystemClock.elapsedRealtime() - 65_000L }
        val pill = attached(fake)
        assertEquals(View.VISIBLE, pill.visibility)
        assertEquals("1:05  ·  Stop", pill.text.toString())
        assertTrue(pill.contentDescription.toString().contains("Stop recording"))
        pill.performClick()
        assertEquals(1, fake.stops)
    }

    @Test fun theRecordingEndingHidesThePill() {
        val fake = FakeRecorder().apply { now = JbScreenRecorder.RECORDING; began = SystemClock.elapsedRealtime() }
        val pill = attached(fake)
        fake.now = JbScreenRecorder.IDLE
        fake.listener!!.run()
        assertEquals(View.GONE, pill.visibility)
    }

    @Test fun itPausesAndGoesOnInTheSameVideo() {
        val fake = FakeRecorder()
        val pill = attached(fake)
        assertEquals(View.GONE, pill.pause.visibility)
        fake.now = JbScreenRecorder.RECORDING; fake.listener!!.run()
        assertEquals("Pause", pill.pause.text.toString())
        pill.pause.performClick()
        assertEquals(JbScreenRecorder.PAUSED, fake.now)
        assertEquals("Go on", pill.pause.text.toString())
        pill.pause.performClick()
        assertEquals(JbScreenRecorder.RECORDING, fake.now)
        assertEquals(0, fake.stops)
    }

    @Test fun pausedSaysSo() {
        val pill = attached(FakeRecorder().apply { now = JbScreenRecorder.PAUSED })
        assertEquals("Paused  ·  Stop", pill.text.toString())
    }
}
