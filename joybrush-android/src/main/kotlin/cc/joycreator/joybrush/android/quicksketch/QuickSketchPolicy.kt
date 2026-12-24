package cc.joycreator.joybrush.android.quicksketch

/**
 * W1-P032: Quick sketch from the lock screen. The decisions, with no Android in them (so they are unit tested).
 *
 * The phone stays locked the whole time: the sketch screen never asks the lock screen to go away, so all a person
 * can reach from it is the drawing itself.
 */
object QuickSketchPolicy {
    /** The Intent action Android sends to the default notes app (a pen tap on a locked screen, a "new note" shortcut). */
    const val ACTION_CREATE_NOTE = "android.intent.action.CREATE_NOTE"

    /** Carried on the Intent that opens JoyBrush: this drawing is being made over the lock screen. */
    const val EXTRA_LOCKED = "cc.joycreator.joybrush.extra.QUICK_SKETCH_LOCKED"

    /** The shape of the small board: upright, like a note pad held in one hand. */
    const val BOARD_ASPECT = "3:4"

    /** What the person can try to do inside the editor. */
    enum class Action { DRAW, UNDO, ZOOM, CHANGE_BRUSH, LIBRARY, OPEN_FILE, EXPORT, SHARE, STUDIO }

    private val DRAWING_ONLY = setOf(Action.DRAW, Action.UNDO, Action.ZOOM, Action.CHANGE_BRUSH)

    /** The setting's whole effect: the "new note" entry exists only while the person has switched it on. */
    fun aliasShouldBeEnabled(settingOn: Boolean): Boolean = settingOn

    /** Locked mode applies only while the phone really is locked; opened from an unlocked phone it is the normal editor. */
    fun lockedMode(keyguardLocked: Boolean): Boolean = keyguardLocked

    /** While locked: drawing, undo, zoom and brush changes; nothing that leaves the drawing. */
    fun isAllowed(action: Action, locked: Boolean): Boolean = !locked || action in DRAWING_ONLY

    /** Any other screen (Library, a file picker, a share sheet, Studio) is refused while locked. */
    fun mayStartAnotherScreen(locked: Boolean): Boolean = !locked

    /** The screen turning off, or Back, ends the locked sketch (it is saved on the way out). */
    fun shouldFinishOnStop(locked: Boolean, changingConfiguration: Boolean): Boolean = locked && !changingConfiguration

    /** Android asks another app for a note, the pen's tap on a locked screen included, only from version 14 on (the notes role). */
    fun lockScreenCanAsk(sdk: Int): Boolean = sdk >= 34

    /** The menu row's name and what it says, honest about what this phone can do. */
    fun rowTitle(sdk: Int): String = if (lockScreenCanAsk(sdk)) "Quick sketch from the lock screen" else "Quick sketch shortcut"
    fun rowAbout(sdk: Int, on: Boolean): String = (if (lockScreenCanAsk(sdk))
        "Start a sketch with the pen while the phone is locked. The phone stays locked and only the drawing opens; it is saved as \"Quick sketch\" with the date. Also choose Joy Creator as your Notes app in Android settings."
        else "Hold Joy Creator's icon and choose Quick sketch: a small page opens at once, saved as \"Quick sketch\" with the date. Starting one from the lock screen needs Android 14; this phone's Android is older.") +
        " Tap to turn " + if (on) "off" else "on"

    /** True for the Intent actions this feature answers. */
    fun isNoteRequest(action: String?): Boolean = action == ACTION_CREATE_NOTE
}
