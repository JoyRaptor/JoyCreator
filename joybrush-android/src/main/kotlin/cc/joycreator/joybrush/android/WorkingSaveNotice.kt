package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.io.ArchivePlain

/** What the person reads when the autosave fails, and when it works again. */
class WorkingSaveNotice {
    private var toldAt: Long? = null

    /** The words to show for this failure, or null to stay quiet. [nowMs] is a clock that never goes back. */
    fun failed(problem: String, nowMs: Long): String? {
        // The save is retried every few seconds; the same news that often is noise.
        toldAt?.let { if (nowMs - it < AGAIN_MS) return null }
        toldAt = nowMs
        return if (problem.startsWith(ArchivePlain.NO_SPACE)) FULL else "The autosave did not work: $problem"
    }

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
