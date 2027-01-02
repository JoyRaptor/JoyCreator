package cc.joycreator.joybrush.android

import cc.joycreator.joybrush.androidkit.io.ArchivePlain

/** What the person reads when the autosave fails, and when it works again. */
class WorkingSaveNotice {
    private var toldAt: Long? = null
    private var tooBig = false
    private var toldFull = false

    /** The words to show for this failure, or null to stay quiet. [nowMs] is a clock that never goes back. */
    fun failed(problem: String, nowMs: Long): String? {
        tooBig = problem.startsWith(ArchivePlain.TOO_BIG)
        val wasNewer = newer
        newer = problem.startsWith(ArchivePlain.NEWER)
        // The save is retried every few seconds; the same news that often is noise.
        toldAt?.let { if (nowMs - it < AGAIN_MS && newer == wasNewer) return null }
        toldAt = nowMs
        return when {
            newer -> "$NEWER_THERE Use \"Save a copy\" to keep it."
            problem.startsWith(ArchivePlain.NO_SPACE) -> FULL
            tooBig -> "Not saved: ${ArchivePlain.TOO_BIG}"
            problem == TOO_SLOW -> SLOW
            else -> NOT_YET
        }
    }

    /** What lies in the drawing's file is a newer app's: this drawing can never be saved there, only as a copy. */
    var newer = false
        private set

    /** What would let a failed save work again, for the question asked before leaving. */
    val remedy: String
        get() = if (newer) "$NEWER_THERE Save a copy, and nothing is lost."
                else if (tooBig) "Stay, merge or delete some layers, and it saves by itself."
                else "Stay, free some room or close other apps, and it saves by itself."

    /** A save failed and none has landed since: what is on the screen is not all on disk. */
    val unsaved: Boolean get() = toldAt != null

    /**
     * A save that only ran out of time when the file already holds every change owes nothing: saying it failed, and on
     * the next open "the last save didn't finish", alarms over marks that were never at risk.
     */
    fun nothingOwed(problem: String?, changes: Int, onDisk: Boolean): Boolean = problem == TOO_SLOW && changes == 0 && onDisk

    /** The words to show when a save lands, or null. [nearlyFull]: close to the biggest a file can be; said once. */
    fun saved(nearlyFull: Boolean = false): String? {
        val again = toldAt != null
        toldAt = null
        newer = false
        if (!nearlyFull) toldFull = false
        else if (!toldFull) { toldFull = true; return NEARLY }
        return if (again) SAVED else null
    }

    companion object {
        private const val AGAIN_MS = 60_000L
        /** What the save's watchdog answers when the drawing was not read back in time (the log's words, never a person's). */
        const val TOO_SLOW = "the drawing did not answer in time"
        /** Another device's drawing lay in this one's place and is kept. "Earlier versions" is the row's name in the drawing's menu. */
        const val OTHERS_KEPT = "Another device's version was kept under Earlier versions."
        // JBF-5: true because a failed save is asked for again after the usual quiet, for as long as the drawing is open.
        private const val SLOW =
            "Saving is taking longer than usual. Your drawing is still here: keep it open, and it tries again by itself."
        private const val NOT_YET =
            "Your latest marks aren't saved yet. Your drawing is still here: keep it open, and it tries again by itself."
        private const val FULL =
            "Not saved: the phone is out of space. Keep this drawing open and free some room; it saves by itself."
        private const val NEWER_THERE = "A newer Joy Creator saved this drawing, so what you draw now can't be saved in it."
        private const val SAVED = "Your drawing is saved again."
        private const val NEARLY =
            "Saved. This drawing is close to the biggest a file can be: merge or delete some layers, or start a new one."
    }
}
