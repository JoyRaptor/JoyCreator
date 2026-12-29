package cc.joycreator.takes;

/**
 * A film or photo was just made somewhere in the app. A list that is not on screen reads this when it comes back
 * and looks again; the Library looks again every time it is shown and does not need it.
 */
public final class FilmsChanged {
    private static volatile boolean changed;

    private FilmsChanged() { }

    /** Safe from any thread. */
    public static void say() { changed = true; }

    /** True once after each {@link #say}; asking takes the word away. */
    public static boolean heard() {
        if (!changed) return false;
        changed = false;
        return true;
    }
}
