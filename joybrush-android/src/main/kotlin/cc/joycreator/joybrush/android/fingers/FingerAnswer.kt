package cc.joycreator.joybrush.android.fingers

/**
 * What JoyBrush answers when finger or pen settings are asked for in words (JB-FINGERS; Joybot shows it, from Java).
 * [changed] is false when it is so already, when it can't be done, and when [said] is a question.
 */
class FingerAnswer(
    @JvmField val said: String,
    @JvmField val changed: Boolean,
    /** For [cc.joycreator.joybrush.android.JoybotHands.fingersUndo]; 0 when nothing changed. */
    @JvmField val undoId: Long,
    /** They asked for the settings: the chat shows them (JoybotHands.menu, the "pen" group). */
    @JvmField val opens: Boolean,
    /** Buttons to offer under [said]; tapping one says its [Choice.words] to fingers(). */
    @JvmField val choices: List<Choice>,
) {
    class Choice(@JvmField val label: String, @JvmField val words: String)
}
