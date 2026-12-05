package cc.joycreator.joybrush.core.anim

import cc.joycreator.joybrush.core.doc.Board

/** STUB (failing-first): what the player shows at one moment. */
data class TweenPlaybackStep(
    val frames: Map<String, String>,
    val tweens: Map<String, TweenFrameSample>,
    val nextMs: Double,
)

object TweenPlayback {
    fun step(clips: List<Pair<Board, PlaybackClock>>, elapsedMs: Double): TweenPlaybackStep =
        TweenPlaybackStep(emptyMap(), emptyMap(), Double.POSITIVE_INFINITY)
}
