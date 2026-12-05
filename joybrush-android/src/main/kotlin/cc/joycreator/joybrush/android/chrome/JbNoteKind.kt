package cc.joycreator.joybrush.android.chrome

/**
 * What a JoyBrush message says, which picks Joybot's still pose in the app's banner (UI-DIALOGS pose table,
 * "Banner:" rows): an error gets `oops` (`checking-errors` when a file or drawing would not open or save), a
 * limit gets `confused`, "do this first" gets a point, done gets a bow, and plain information goes without him.
 *
 * JoyBrush's messages are sentences built all over the screen and the engine (about 200 of them), most passed as
 * plain strings through one `toast(…)`. [guess] reads the sentence the way the Studio's routing script read its
 * call sites, so every message gets a kind without touching the engine's files. A call site that knows better
 * names its kind instead. Pure Kotlin, pinned by `JbNoteKindTest` against the app's real sentences.
 */
enum class JbNoteKind {
    INFO, DONE, WARN, SELECT_FIRST, ERROR, FILE_ERROR;

    companion object {
        private val FAILED_RE = Regex(
            """(?i)\b(could not|couldn't|didn't|did not|failed|was lost|were lost|interrupted|timed out|isn't a drawing|""" +
                """cannot be opened|can't be opened|not be (opened|restored|saved|changed|applied))\b"""
        )
        private val ABOUT_A_FILE_RE = Regex("""(?i)\b(open|opened|save|saved|file|drawing|picture|restor\w*|export\w*)\b""")
        private val LIMIT_RE = Regex(
            """(?i)(\bcan't\b|\bcannot\b|\bnot yet\b|\bonly\b|\bmust\b|^enter\b|\bno longer\b|\bnowhere\b|^lock\b|""" +
                """\btoo (big|large|small|many)\b|\bno brush\b|\bno longer exists\b|^no )"""
        )
        private val DO_FIRST_RE = Regex("""(?i)^(choose|select|drag|tap|pick|add|draw|open) """)
        private val DONE_RE = Regex(
            """(?i)(\bsaved\b|\bexported\b|^recovered\b|^reloaded\b|\bcopied\b|^moved to trash\b|\bcut\.|^done\b|\bimported\b|\bbrought in\b)"""
        )

        /** The kind a sentence reads as. Errors first: a sentence that failed and also names a limit is an error. */
        @JvmStatic
        fun guess(words: CharSequence?): JbNoteKind {
            val s = words?.toString()?.trim().orEmpty()
            if (s.isEmpty()) return INFO
            if (FAILED_RE.containsMatchIn(s)) return if (ABOUT_A_FILE_RE.containsMatchIn(s)) FILE_ERROR else ERROR
            if (LIMIT_RE.containsMatchIn(s)) return WARN
            if (DO_FIRST_RE.containsMatchIn(s)) return SELECT_FIRST
            if (DONE_RE.containsMatchIn(s)) return DONE
            return INFO
        }
    }
}
