package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.io.ArchivePlain

/** What the person reads when the autosave fails, and when it works again. */
class WorkingSaveNotice {
    private var toldAt: Long? = null
    private var tooBig = false

    /** The words to show for this failure, or null to stay quiet. [nowMs] is a clock that never goes back. */
    fun failed(problem: String, nowMs: Long): String? {
        // The save is retried every few seconds; the same news that often is noise.
        toldAt?.let { if (nowMs - it < AGAIN_MS) return null }
        toldAt = nowMs
        tooBig = problem.startsWith(ArchivePlain.TOO_BIG)
        return when {
            problem.startsWith(ArchivePlain.NO_SPACE) -> FULL
            tooBig -> "Not saved: ${ArchivePlain.TOO_BIG}"
            else -> "The autosave did not work: $problem"
        }
    }

    /** What would let a failed save work again, for the question asked before leaving. */
    val remedy: String
        get() = if (tooBig) "Stay, delete or flatten some layers, and it saves by itself."
                else "Stay, free some room or close other apps, and it saves by itself."

    /** A save failed and none has landed since: what is on the screen is not all on disk. */
    val unsaved: Boolean get() = toldAt != null

    /** The words to show when a save lands, or null. */
    fun saved(): String? = if (toldAt == null) null else SAVED.also { toldAt = null }

    companion object {
        private const val AGAIN_MS = 60_000L
        private const val FULL =
            "Not saved: the phone is out of space. Keep this drawing open and free some room; it saves by itself."
        private const val SAVED = "Your drawing is saved again."
    }
}
