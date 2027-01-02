package cc.joycreator.textlab;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

/**
 * When the text looks' moving pictures must wait (12-22): a film playing, a finger down, an Undo being drawn, an export.
 * Making one keeps the graphics chip busy for a second or more, and whatever the person is doing comes first. The look
 * being drawn is dropped between two frames and drawn again later. Safe from any thread.
 */
public final class LookQuiet {

    public static final String FINGER = "finger", PLAYING = "playing";

    private static final Set<String> HELD = ConcurrentHashMap.newKeySet();
    private static volatile long untilNs = System.nanoTime();
    @Nullable private static volatile BooleanSupplier exporting;

    private LookQuiet() {}

    /** {@code why} has started or stopped. */
    public static void hold(@NonNull String why, boolean on) {
        if (on) HELD.add(why);
        else HELD.remove(why);
    }

    /** A finger is down in Studio. */
    public static boolean finger() {
        return HELD.contains(FINGER);
    }

    /** Quiet for the next {@code ms}: a step whose result is about to be drawn. */
    public static void forMs(long ms) {
        untilNs = System.nanoTime() + ms * 1_000_000L;
    }

    /** Studio's own "an export is running", asked each time. */
    public static void exporting(@NonNull BooleanSupplier s) {
        exporting = s;
    }

    /** That Studio is gone (a newer one may have taken its place already, and keeps it). */
    public static void exportingGone(@Nullable BooleanSupplier s) {
        if (exporting == s) exporting = null;
    }

    /** Studio left the screen: nothing it held counts any more (an export still does). */
    public static void left() {
        HELD.clear();
    }

    /** Pictures must wait now. */
    public static boolean now() {
        if (!HELD.isEmpty() || untilNs - System.nanoTime() > 0) return true;
        BooleanSupplier e = exporting;
        return e != null && e.getAsBoolean();
    }
}
