package cc.joycreator.joybrush.core.anim

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.BoardKind
import cc.joycreator.joybrush.core.doc.Frame
import cc.joycreator.joybrush.core.doc.RectPx
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** TWEEN-LIVE piece 1: what the player shows and when it wakes, for tweening holds and plain ones. */
class TweenPlaybackTest {
    private fun board(id: String, vararg frames: Frame, end: String = "loop", fps: Float = 10f) = Board(
        id = id, name = id, kind = BoardKind.ANIMATION, rect = RectPx(0, 0, 8, 8), fps = fps, end = end,
        frames = frames.toList(),
    )

    @Test
    fun aTweeningHoldWakesOnEveryTickAndCarriesItsSample() {
        // A held 4 ticks at 10 fps tweening into B: ticks at 0, 100, 200, 300 ms, B at 400 ms.
        val b = board("clip", Frame("A", holdFrames = 4, tween = true), Frame("B", holdFrames = 2))
        val clock = PlaybackClock(b)
        val shown = (0 until 6).map { tick -> TweenPlayback.step(listOf(b to clock), tick * 100.0 + 1.0) }
        assertEquals(listOf("A", "A", "A", "A", "B", "B"), shown.map { it.frames.getValue("clip") })
        // Tick 0 is frame A itself (no in-between); ticks 1..3 carry k/4.
        assertEquals(listOf(null, 0.25, 0.5, 0.75, null, null), shown.map { it.tweens["clip"]?.fraction })
        assertEquals("B", shown[2].tweens.getValue("clip").nextFrameId)
        // Wakes at the next tick boundary, never at the next FRAME boundary while tweening.
        assertEquals(listOf(100.0, 200.0, 300.0, 400.0), shown.take(4).map { it.nextMs })
    }

    @Test
    fun aBoardWithoutTweensKeepsTheOldFrameClockExactly() {
        val b = board("plain", Frame("A", holdFrames = 3), Frame("B", holdFrames = 2), Frame("C"))
        val clock = PlaybackClock(b)
        for (ms in listOf(0.0, 1.0, 99.0, 299.0, 300.0, 451.0, 599.0, 777.0, 12_345.0)) {
            val step = TweenPlayback.step(listOf(b to clock), ms)
            assertEquals(b.frames[clock.frameIndexAt(ms)].id, step.frames.getValue("plain"), "frame at $ms")
            assertEquals(clock.nextChangeMs(ms), step.nextMs, "wake-up at $ms")
            assertTrue(step.tweens.isEmpty())
        }
    }

    @Test
    fun theLastFrameTweensIntoTheFirstOnlyWhenTheClipLoops() {
        val frames = arrayOf(Frame("A", holdFrames = 1), Frame("B", holdFrames = 2, tween = true))
        val looping = board("loop", *frames)
        val holding = board("hold", *frames, end = "hold")
        val inHold = 2 * 100.0 + 1.0 // B's second tick
        val loopStep = TweenPlayback.step(listOf(looping to PlaybackClock(looping)), inHold)
        assertEquals("A", loopStep.tweens.getValue("loop").nextFrameId)
        assertEquals(0.5, loopStep.tweens.getValue("loop").fraction)
        val holdStep = TweenPlayback.step(listOf(holding to PlaybackClock(holding)), inHold)
        assertEquals("B", holdStep.frames.getValue("hold"))
        assertTrue(holdStep.tweens.isEmpty(), "a clip that holds at its end has nothing to slide into")
    }

    @Test
    fun aPingPongReturnLegCountsTheTweenBackDown() {
        // A B(hold 3, tween) C, ping-pong: forward A B B B C, back B B B, then A again.
        val b = board("pp", Frame("A"), Frame("B", holdFrames = 3, tween = true), Frame("C"), end = "ping-pong")
        val clock = PlaybackClock(b)
        val back = (5 until 8).map { tick -> TweenPlayback.step(listOf(b to clock), tick * 100.0 + 1.0) }
        assertEquals(listOf("B", "B", "B"), back.map { it.frames.getValue("pp") })
        assertEquals(listOf(2.0 / 3.0, 1.0 / 3.0, null), back.map { it.tweens["pp"]?.fraction })
    }

    @Test
    fun aBlankEndShowsBlankAndStopsWaking() {
        val b = board("blank", Frame("A", holdFrames = 2, tween = true), Frame("B"), end = "blank")
        val step = TweenPlayback.step(listOf(b to PlaybackClock(b)), 10_000.0)
        assertEquals(RegionDocumentOps.BLANK_PREVIEW, step.frames.getValue("blank"))
        assertTrue(step.tweens.isEmpty())
        assertEquals(Double.POSITIVE_INFINITY, step.nextMs)
    }

    @Test
    fun playAllWakesForTheSoonestClipAndTweensOnlyItsOwnBoard() {
        val tween = board("t", Frame("A", holdFrames = 4, tween = true), Frame("B"), fps = 10f)
        val plain = board("p", Frame("X", holdFrames = 5), Frame("Y"), fps = 10f)
        val scheduler = ClipPlaybackScheduler(listOf(tween, plain))
        val step = scheduler.step(101.0)
        assertEquals(mapOf("t" to "A", "p" to "X"), step.frames)
        assertEquals(setOf("t"), step.tweens.keys)
        assertEquals(200.0, step.nextMs)
        // The old frame-only answers stay as they were for callers that do not draw tweens.
        assertEquals(mapOf("t" to "A", "p" to "X"), scheduler.framesAt(101.0))
    }
}
