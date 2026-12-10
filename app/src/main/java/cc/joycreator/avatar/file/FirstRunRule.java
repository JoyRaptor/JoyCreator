package cc.joycreator.avatar.file;

/**
 * AVA-i (owner 12-10, door C): when the room shows its first-run door. Topps comes first, ready to play, with the hero card of three
 * ways to make your own; only on the person's FIRST visit: no character of their own yet and the door never shown before. Every
 * later visit, and a door that asked for something (a character, a scene, a new one), opens as it always has.
 *
 * <p>Pure Java (no Android), so the rule is checked on the PC (tools/jvm-harness/FirstRunWalkTest).</p>
 */
public final class FirstRunRule {
    /** The room's own prefs file and the one-time flag in it. */
    public static final String PREFS = "avatar_room", SHOWN = "first_run_door_shown";

    private FirstRunRule() {}

    /**
     * @param plainDoor    the room was opened with nothing asked for (RoomDoor.Kind.TOPPS)
     * @param launcherDoor it was started as a launcher entry (ACTION_MAIN + CATEGORY_LAUNCHER). The room is no launcher entry, so no
     *                     person arrives that way: only an instrumented test's plain {@code ActivityScenario.launch(Class)} does, and
     *                     the room's many older emulator tests expect Topps with nothing over him
     * @param shownBefore  the one-time flag is set
     * @param ownCount     characters of the person's own (in the folder, and classic ones not yet copied)
     */
    public static boolean showDoor(boolean plainDoor, boolean launcherDoor, boolean shownBefore, int ownCount) {
        return plainDoor && !launcherDoor && !shownBefore && ownCount == 0;
    }
}
