package cc.joycreator.joybrush.android.fingers

import android.view.InputDevice
import android.view.MotionEvent
import cc.joycreator.joybrush.androidkit.CanvasGestures
import cc.joycreator.joybrush.core.input.FingerJob
import cc.joycreator.joybrush.core.input.FingerMove
import cc.joycreator.joybrush.core.input.FingerSettings
import cc.joycreator.joybrush.core.view.ViewTransform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * JB-FINGERS: one touch means one thing. Taps, holds and drags of one to four fingers through the real gesture machine, with
 * the two-finger zoom and turn, the quick taps and the locks checked under every setting they could be broken by.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class FingerGesturesTest {
    private val log = mutableListOf<String>()
    private val view = ViewTransform()
    private var pending: Pair<Long, () -> Unit>? = null
    private val g = CanvasGestures(view, {}, { log += "undo" }, { log += "redo" }, { log += "hide" }).apply {
        fingersNavigate = true
        onJob = { job, _, _ -> log += job.word }
        onDragJob = { job, phase, _ -> if (phase != CanvasGestures.Phase.MOVE) log += "${job.word} $phase" }
        onLocked = { log += if (it) "locked turn" else "locked zoom" }
        later = { ms, run -> val p = ms to run; pending = p; { if (pending === p) pending = null } }
    }
    private var travel = 0f

    private fun send(action: Int, at: List<Pair<Float, Float>>, t: Long, index: Int = 0) {
        val props = Array(at.size) { MotionEvent.PointerProperties().apply { id = it; toolType = MotionEvent.TOOL_TYPE_FINGER } }
        val coords = Array(at.size) { MotionEvent.PointerCoords().apply { x = at[it].first; y = at[it].second; pressure = 1f; size = 1f } }
        val e = MotionEvent.obtain(0L, t, action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), at.size, props, coords, 0, 0, 1f, 1f, 0, 0,
            InputDevice.SOURCE_TOUCHSCREEN, 0)
        try { g.onEvent(e) } finally { e.recycle() }
    }

    private fun hand(n: Int) = List(n) { 300f + 150f * it to 500f + 10f * it }

    private fun land(n: Int): List<Pair<Float, Float>> {
        val h = hand(n)
        send(MotionEvent.ACTION_DOWN, h.take(1), 0)
        for (i in 1 until n) send(MotionEvent.ACTION_POINTER_DOWN, h.take(i + 1), 10L * i, i)
        return h
    }

    private fun lift(h: List<Pair<Float, Float>>, t: Long) {
        for (i in h.size - 1 downTo 1) send(MotionEvent.ACTION_POINTER_UP, h.take(i + 1), t, i)
        send(MotionEvent.ACTION_UP, h.take(1), t)
    }

    private fun tap(n: Int) = lift(land(n), 90)

    private fun drag(n: Int, dx: Float, dy: Float): List<Pair<Float, Float>> {
        val h = land(n)
        for (s in 1..10) send(MotionEvent.ACTION_MOVE, h.map { it.first + dx * s / 10 to it.second + dy * s / 10 }, 100L + 10 * s)
        return h.map { it.first + dx to it.second + dy }.also { lift(it, 300) }
    }

    private fun hold() { val p = pending ?: return; pending = null; p.second() }

    private fun allJobs(): FingerSettings = FingerMove.entries.fold(FingerSettings()) { s, m ->
        s.with(m, m.options.last { it != FingerJob.MOVE_PAGE }) }

    @Test fun theShippedTapsUndoRedoAndHide() {
        tap(2); tap(3); tap(4)
        assertEquals(listOf("undo", "redo", "hide"), log)
        assertEquals("a tap never moves the page", 0f, view.panX, 0f)
    }

    @Test fun everyTapDoesItsOwnJobAndNoOther() {
        for (n in 2..4) for (job in FingerMove.of(n, FingerMove.Kind.TAP)!!.options) {
            log.clear(); g.settings = allJobs().with(FingerMove.of(n, FingerMove.Kind.TAP)!!, job)
            tap(n)
            val word = when (job) { FingerJob.NOTHING -> null; FingerJob.UNDO -> "undo"; FingerJob.REDO -> "redo"; FingerJob.HIDE -> "hide"; else -> job.word }
            assertEquals("$n fingers, ${job.word}", listOfNotNull(word), log)
        }
    }

    @Test fun aHoldIsNotAlsoATapOrADrag() {
        g.settings = allJobs()
        for (n in 2..4) {
            log.clear()
            val h = land(n)
            hold()
            val once = log.toList()
            assertEquals("$n fingers held", 1, once.size)
            send(MotionEvent.ACTION_MOVE, h.map { it.first + 200 to it.second }, 700)
            lift(h, 900)
            assertEquals("held, then dragged and lifted: still the one job", once, log)
        }
    }

    @Test fun fingersThatMovedNeverFireAHold() {
        g.settings = allJobs()
        val h = land(4)
        send(MotionEvent.ACTION_MOVE, h.map { it.first to it.second - 60 }, 100)
        hold()
        lift(h, 700)
        assertEquals(1, log.count { it.endsWith("START") })
        assertEquals(1, log.count { it.endsWith("END") })
        assertEquals(2, log.size)
    }

    @Test fun aFourFingerDragIsOneJobEachWayAndLeavesThePageAlone() {
        drag(4, 0f, -300f)
        assertEquals(listOf("brush size START", "brush size END"), log)
        log.clear(); drag(4, 300f, 40f)
        assertEquals(listOf("history START", "history END"), log)
        assertEquals(0f, view.panX, 0f); assertEquals(0f, view.panY, 0f); assertEquals(1f, view.zoom, 0f)
    }

    @Test fun travelCountsUpAndRightAsMore() {
        g.onDragJob = { _, phase, t -> if (phase == CanvasGestures.Phase.MOVE) travel = t }
        drag(4, 0f, -300f); assertTrue("up: $travel", travel > 200)
        drag(4, -300f, 0f); assertTrue("left: $travel", travel < -200)
    }

    @Test fun aDragKeepsTheWayItChoseWhenItTurnsACorner() {
        val h = land(4)
        for (s in 1..5) send(MotionEvent.ACTION_MOVE, h.map { it.first to it.second - 20f * s }, 100L + s)
        for (s in 1..5) send(MotionEvent.ACTION_MOVE, h.map { it.first + 60f * s to it.second - 100f }, 200L + s)
        lift(h, 600)
        assertEquals(listOf("brush size START", "brush size END"), log)
    }

    @Test fun aFingerLiftedEndsTheJobAndWhatIsLeftMovesNothing() {
        val h = land(4)
        send(MotionEvent.ACTION_MOVE, h.map { it.first to it.second - 80 }, 100)
        send(MotionEvent.ACTION_POINTER_UP, h, 200, 3)
        send(MotionEvent.ACTION_MOVE, h.take(3).map { it.first + 400 to it.second }, 300)
        send(MotionEvent.ACTION_POINTER_UP, h.take(3), 310, 2)
        send(MotionEvent.ACTION_MOVE, h.take(2).map { it.first - 400 to it.second }, 320)
        lift(h.take(2), 400)
        assertEquals(listOf("brush size START", "brush size END"), log)
        assertEquals(0f, view.panX, 0f)
    }

    @Test fun twoFingersAlwaysMoveZoomAndTurnWhateverTheOthersDo() {
        for (s in listOf(FingerSettings(), allJobs(), FingerSettings().with(FingerMove.ONE_DRAG, FingerJob.NOTHING))) {
            log.clear(); g.settings = s; view.panX = 0f; view.panY = 0f; view.zoom = 1f; view.rotation = 0f
            send(MotionEvent.ACTION_DOWN, listOf(300f to 500f), 0)
            send(MotionEvent.ACTION_POINTER_DOWN, listOf(300f to 500f, 500f to 500f), 10, 1)
            for (i in 1..20) send(MotionEvent.ACTION_MOVE, listOf(300f - 5 * i to 500f, 500f + 5f * i to 500f + 10f * i), 100L + i)
            assertTrue("zoomed ${view.zoom}", view.zoom > 1.5f)
            assertNotEquals(0f, view.rotation)
            // A third finger joining a moving page stays with the page.
            val z = view.zoom
            send(MotionEvent.ACTION_POINTER_DOWN, listOf(200f to 500f, 600f to 700f, 400f to 900f), 200, 2)
            for (i in 1..5) send(MotionEvent.ACTION_MOVE, listOf(200f to 500f - 20 * i, 600f to 700f - 20 * i, 400f to 900f - 20 * i), 210L + i)
            assertEquals(z, view.zoom, 0.01f)
            send(MotionEvent.ACTION_CANCEL, listOf(200f to 400f), 300)
            assertEquals("no job ran", emptyList<String>(), log)
        }
    }

    @Test fun aLockedPageNeitherTurnsNorZoomsAndSaysSoOnce() {
        g.settings = FingerSettings(zoom = false, turn = false)
        send(MotionEvent.ACTION_DOWN, listOf(300f to 500f), 0)
        send(MotionEvent.ACTION_POINTER_DOWN, listOf(300f to 500f, 500f to 500f), 10, 1)
        for (i in 1..30) send(MotionEvent.ACTION_MOVE, listOf(300f to 500f, 500f to 500f + 8f * i), 100L + i)
        assertEquals(1f, view.zoom, 0f); assertEquals(0f, view.rotation, 0f)
        assertTrue("two fingers still move it", view.panY > 0f)
        send(MotionEvent.ACTION_POINTER_UP, listOf(300f to 500f, 500f to 740f), 200, 1)
        send(MotionEvent.ACTION_UP, listOf(300f to 500f), 210)
        assertEquals(0f, view.rotation, 0f)
        assertEquals(listOf("locked turn"), log)
    }

    @Test fun oneFingerMovesThePageOnlyWhenThatIsItsJob() {
        g.onePans = false
        drag(1, 200f, 0f); assertEquals(0f, view.panX, 0f)
        g.onePans = true
        drag(1, 200f, 0f); assertEquals(200f, view.panX, 1f)
    }

    @Test fun aOneFingerTapHasItsJobOnlyBesideAFingerThatMovesThePage() {
        val s = FingerSettings().with(FingerMove.ONE_TAP, FingerJob.PICK_COLOUR)
        g.settings = s; tap(1); assertEquals("a finger that selects uses its tap", emptyList<String>(), log)
        g.settings = s.with(FingerMove.ONE_DRAG, FingerJob.MOVE_PAGE); tap(1)
        assertEquals(listOf("pick colour"), log)
        g.oneIsHosts = true; tap(1)
        assertEquals("a tap on a document is the document's", 1, log.size)
    }
}
