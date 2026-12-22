package cc.joycreator.joybrush.android

/** What the person reads when the autosave fails, and when it works again. */
class WorkingSaveNotice {
    /** The words to show for this failure, or null to stay quiet. [nowMs] is a clock that never goes back. */
    fun failed(problem: String, nowMs: Long): String? = "The autosave did not work: $problem"

    /** The words to show when a save lands, or null. */
    fun saved(): String? = null
}
