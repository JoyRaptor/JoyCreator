package cc.joycreator.joybrush.core.anim

import cc.joycreator.joybrush.core.doc.Board
import cc.joycreator.joybrush.core.doc.RegionDocumentOps
import kotlin.math.min

/**
 * What the player shows at one moment (TWEEN-LIVE): the frame of every playing board, the tween sample of each board
 * that is between two frames right now, and the wall time to wake up next.
 */
data class TweenPlaybackStep(
    /** Board id to frame id, or [RegionDocumentOps.BLANK_PREVIEW] once a blank clip has ended. */
    val frames: Map<String, String>,
    /** Only boards showing an in-between (tick 1..n-1 of a tweening hold). Tick 0 is the frame itself. */
    val tweens: Map<String, TweenFrameSample>,
    /** Wall ms of the next change, or infinity once every board has settled. */
    val nextMs: Double,
)

object TweenPlayback {
    /** A board draws in-betweens only when some frame is set to tween and is held for more than one tick. */
    fun hasTween(board: Board): Boolean = board.frames.any { it.tween && it.holdFrames > 1 }

    /**
     * One player step for every clock, from one shared origin. A board with no tweening frame keeps the frame clock
     * exactly as it was ([PlaybackClock.frameIndexAt] / [PlaybackClock.nextChangeMs]); a board with one uses the
     * tick-quantized [PlaybackClock.exposureAt] for all its frames, so one board never mixes two roundings.
     */
    fun step(clips: List<Pair<Board, PlaybackClock>>, elapsedMs: Double): TweenPlaybackStep {
        val frames = LinkedHashMap<String, String>()
        val tweens = LinkedHashMap<String, TweenFrameSample>()
        var next = Double.POSITIVE_INFINITY
        for ((board, clock) in clips) {
            if (board.frames.isEmpty()) continue
            if (clock.isBlank(elapsedMs)) {
                frames[board.id] = RegionDocumentOps.BLANK_PREVIEW
                next = min(next, clock.nextChangeMs(elapsedMs))
                continue
            }
            if (!hasTween(board)) {
                frames[board.id] = board.frames[clock.frameIndexAt(elapsedMs)].id
                next = min(next, clock.nextChangeMs(elapsedMs))
                continue
            }
            val exposure = clock.exposureAt(elapsedMs)
            val sample = exposure.sample
            if (sample == null) {
                frames[board.id] = RegionDocumentOps.BLANK_PREVIEW
            } else {
                frames[board.id] = sample.frameId
                if (sample.nextFrameId != null && sample.tickOffset > 0L) tweens[board.id] = sample
            }
            next = min(next, exposure.nextWakeupMs)
        }
        return TweenPlaybackStep(frames, tweens, next)
    }
}
