package cc.joycreator.joybrush.androidkit.io

/**
 * The plain sentence in front of a save or open failure (PLAIN-ERRORS, 12-05). The archive's own messages are the whole
 * error report and stay exactly as they were, for the log and the tests; at the file's door (opening a `.joybrush`,
 * writing one) one sentence a person understands goes first. JoyBrush's screen rule (`PlainWords`) keeps the plain front
 * of a message and drops the technical rest, so the person reads "The phone is out of space. Free some room and save
 * again." where they used to read nothing useful at all.
 */
object ArchivePlain {
    /** The drawing's file is there but cannot be read as a drawing. */
    const val DAMAGED = "Part of this drawing's file is damaged, so it wasn't opened. Nothing in it was changed."

    /** The drawing was saved by an app newer than this one (JB-newerfile). */
    const val NEWER = "This drawing was saved by a newer Joy Creator. Update the app to open it. Your drawing is safe."

    /** The file to open is not there. */
    const val MISSING = "That drawing's file isn't there any more."

    /** The phone's storage is full. */
    const val NO_SPACE = "The phone is out of space. Free some room and save again."

    /** A file could not be moved into place (another app holds it, or the storage refused just then). */
    const val BUSY = "The phone wouldn't let the drawing's file be replaced just now. Try again in a moment."

    /** Anything else the storage refused while writing. */
    const val NOT_WRITTEN = "The drawing couldn't be written to the phone's storage just now. Try again in a moment."

    /** The drawing is over what one file can hold, so the last save stays as it is. */
    const val TOO_BIG = "This drawing is too big to save. Merge or delete some layers and it will save again."

    private val LEADS = listOf(DAMAGED, NEWER, MISSING, NO_SPACE, BUSY, NOT_WRITTEN, TOO_BIG)

    /** True when [message] already starts with one of these sentences (a wrapped failure is never led twice). */
    fun isLed(message: String?): Boolean = message != null && LEADS.any { message.startsWith(it) }

    /** [plain] then [technical], unless [technical] is already led. */
    fun lead(plain: String, technical: String): String = if (isLed(technical)) technical else "$plain $technical"

    /** [e] with [plain] in front of its message; the same exception when it is already led. */
    fun led(plain: String, e: JbArchiveException): JbArchiveException = when {
        isLed(e.message) -> e
        e is JbArchiveNeedsBytes -> e   // never shown: the caller reads everything and saves again
        plain == NEWER -> JbArchiveNewer(lead(plain, e.message.orEmpty())).also { it.initCause(e) }
        else -> JbArchiveException(lead(plain, e.message.orEmpty())).also { it.initCause(e) }
    }

    /** [e], met while opening [file], as a person should hear it: the file is from a newer app, or it is damaged. */
    fun opening(file: java.io.File, e: JbArchiveException): JbArchiveException =
        led(if (!isLed(e.message) && JbArchive.isNewer(file)) NEWER else DAMAGED, e)

    /** True when [t] or anything that caused it says the storage is full. */
    fun noSpace(t: Throwable?): Boolean {
        var c = t
        var hops = 0
        while (c != null && hops++ < 8) {
            val m = c.message.orEmpty()
            if ("ENOSPC" in m || m.contains("No space left", ignoreCase = true)) return true
            c = c.cause
        }
        return false
    }

    /** The plain sentence for a write that failed with [t]. */
    fun forWrite(t: Throwable): String = if (noSpace(t)) NO_SPACE else NOT_WRITTEN
}
