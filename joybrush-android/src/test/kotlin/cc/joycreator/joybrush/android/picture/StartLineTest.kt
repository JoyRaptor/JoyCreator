package cc.joycreator.joybrush.android.picture

import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** JBF-a: "Draw, or start from a photo" on an empty page. It opens the photos on a tap and never costs a stroke a point. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class StartLineTest {
    private val screen = org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
    private val context = screen
    private var photos = 0
    private val host = FrameLayout(context)
    private val line = StartLine(context, -1, 0) { photos++ }
    /** What reached the page: action, x, time. */
    private val page = ArrayList<Triple<Int, Float, Long>>()
    private fun note(e: MotionEvent) {
        for (h in 0 until e.historySize) page += Triple(MotionEvent.ACTION_MOVE, e.getHistoricalX(0, h), e.getHistoricalEventTime(h))
        page += Triple(e.actionMasked, e.x, e.eventTime)
    }
    private val touch = StartTouch(context, { line.takesTouchAt(it.x, it.y) }, ::note) { photos++ }

    init {
        host.addView(line, FrameLayout.LayoutParams(300, 60, android.view.Gravity.CENTER))
        screen.setContentView(host, FrameLayout.LayoutParams(1000, 2000))   // on a screen, or its fades never run
        settle()
        layout()
        line.allow(true)
        line.pageIs(true, line.question())
        settle()
    }
    private fun layout() {
        host.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, 1000, 2000)
    }
    private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))

    private fun event(action: Int, x: Float, at: Long, tool: Int = MotionEvent.TOOL_TYPE_FINGER, second: Int? = null): MotionEvent {
        val tools = listOfNotNull(tool, second)
        return MotionEvent.obtain(100L, 100L + at, action, tools.size,
            Array(tools.size) { i -> MotionEvent.PointerProperties().apply { id = i; toolType = tools[i] } },
            Array(tools.size) { i -> MotionEvent.PointerCoords().apply { this.x = x + 200 * i; y = 1000f; pressure = .5f } }, 0, 0, 1f, 1f, 0, 0, 0, 0)
    }
    /** As the drawing screen's root does it. */
    private fun send(e: MotionEvent) { if (!touch.seen(e)) note(e) }

    @Test fun aQuickTapOpensThePhotosAndLeavesNoMark() {
        for (tool in listOf(MotionEvent.TOOL_TYPE_FINGER, MotionEvent.TOOL_TYPE_STYLUS)) {
            send(event(MotionEvent.ACTION_DOWN, 500f, 0, tool))
            send(event(MotionEvent.ACTION_MOVE, 501f, 40, tool))
            send(event(MotionEvent.ACTION_UP, 501f, 90, tool))
        }
        settle()
        assertEquals(2, photos)
        assertTrue("$page", page.isEmpty())
    }

    @Test fun aStrokeFromTheLineReachesThePageWholeWithItsOwnTimes() {
        for (tool in listOf(MotionEvent.TOOL_TYPE_FINGER, MotionEvent.TOOL_TYPE_STYLUS)) {
            page.clear()
            send(event(MotionEvent.ACTION_DOWN, 500f, 0, tool))
            for (i in 1..6) send(event(MotionEvent.ACTION_MOVE, 500f + 2 * i * i, 8L * i, tool))
            send(event(MotionEvent.ACTION_UP, 580f, 60, tool))
            assertEquals(listOf(500f, 502f, 508f, 518f, 532f, 550f, 572f, 580f), page.map { it.second })
            assertEquals(listOf(100L, 108L, 116L, 124L, 132L, 140L, 148L, 160L), page.map { it.third })
            assertEquals(MotionEvent.ACTION_DOWN, page.first().first)
            assertEquals(MotionEvent.ACTION_UP, page.last().first)
        }
        assertEquals(0, photos)
    }

    @Test fun aTouchThatStaysDownIsGivenToThePageWithoutWaitingForItToMove() {
        send(event(MotionEvent.ACTION_DOWN, 500f, 0))
        assertTrue(page.isEmpty())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(StartTouch.TAP_MS + 1))
        assertEquals(1, page.size)
        send(event(MotionEvent.ACTION_UP, 500f, 400))
        assertEquals(2, page.size)
        assertEquals(0, photos)
    }

    @Test fun aLateLiftIsNoTapEvenWhenThePhoneWasBusy() {
        send(event(MotionEvent.ACTION_DOWN, 500f, 0))
        send(event(MotionEvent.ACTION_UP, 500f, 400))
        assertEquals(0, photos)
        assertEquals(2, page.size)
    }

    @Test fun aSecondFingerOrThePenJoiningIsThePages() {
        for (second in listOf(MotionEvent.TOOL_TYPE_FINGER, MotionEvent.TOOL_TYPE_STYLUS)) {
            page.clear()
            send(event(MotionEvent.ACTION_DOWN, 500f, 0))
            send(event(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 500f, 20, second = second))
            assertEquals(listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN), page.map { it.first })
        }
        assertEquals(0, photos)
    }

    @Test fun aTouchThePhoneTakesBackDoesNothing() {
        send(event(MotionEvent.ACTION_DOWN, 500f, 0))
        send(event(MotionEvent.ACTION_CANCEL, 500f, 30))
        settle()
        assertEquals(0, photos)
        assertTrue(page.isEmpty())
    }

    @Test fun besideTheLineNothingIsHeld() {
        assertFalse(touch.seen(event(MotionEvent.ACTION_DOWN, 100f, 0)))
        assertFalse(touch.seen(event(MotionEvent.ACTION_UP, 100f, 20)))
    }

    @Test fun itGoesWithTheStrokeAndAnOldAnswerDoesNotBringItBack() {
        val asked = line.question()
        line.strokeBegins()
        assertFalse(line.showing)
        assertFalse(line.takesTouchAt(500f, 1000f))
        line.pageIs(true, asked)
        assertFalse("asked before the stroke", line.showing)
        settle()
        line.pageIs(false, line.question())
        line.pageIs(true, line.question())   // the stroke undone
        assertTrue(line.showing)
        assertEquals("it comes back slowly, not at once", 0f, line.alpha, .01f)
        assertFalse("and is no button until it can be seen", line.takesTouchAt(500f, 1000f))
        settle()
        assertEquals(1f, line.alpha, .01f)
        assertTrue(line.takesTouchAt(500f, 1000f))
    }

    @Test fun neverOnAPageWithSomethingOnItOrWhereTheScreenSaysNo() {
        line.pageIs(false, line.question()); settle()
        assertEquals(View.GONE, line.visibility)
        line.pageIs(true, line.question()); line.allow(false); settle()   // Kids, hidden buttons, an open panel
        assertEquals(View.GONE, line.visibility)
        assertFalse(line.takesTouchAt(500f, 1000f))
    }

    @Test fun whatLiesOverTheLineKeepsItsTouches() {
        val readout = View(context)
        host.addView(readout, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)); layout()
        assertTrue("a see-through layer takes no touches", line.takesTouchAt(500f, 1000f))
        host.setPadding(0, 60, 0, 95); layout()   // a phone's status and navigation bars: the layers are shorter than the screen
        assertTrue("nor beside the phone's own bars", line.takesTouchAt(line.x + 150f, line.y + 30f))
        host.setPadding(0, 0, 0, 0); layout()
        host.addView(View(context), FrameLayout.LayoutParams(400, 400, android.view.Gravity.CENTER)); layout()
        assertFalse(line.takesTouchAt(500f, 1000f))
    }

    @Test fun aScreenReadersClickOpensThePhotos() {
        assertTrue(line.performClick())
        assertEquals(1, photos)
        assertEquals("Draw, or start from a photo", line.contentDescription)
    }
}
