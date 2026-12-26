package cc.joycreator.portal;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The choices behind "Send my copies by themselves", without Android. Android refuses the clipboard to an app that is
 * not in front, and says so in its log: that line, naming us, is the sign that something was copied.
 */
final class PortalAutoRules {

    /** Readers are not opened closer together than this. */
    static final long APART_MS = 1000;
    /** A refusal this soon after Portal set the clipboard itself is about Portal's own clip. */
    static final long OWN_MS = 3000;

    /** "neither is" up to Android 12, "nor is it" later. */
    private static final Pattern REFUSAL = Pattern.compile("^E/ClipboardService *\\( *\\d+\\): Denying clipboard access to "
            + "([A-Za-z0-9._]+), application is not in focus (?:neither is|nor is it) a system service for user \\d+\\s*$");

    private long opened = -APART_MS;
    private long own = -OWN_MS;
    private boolean waiting;
    private long taken;

    static boolean refusal(String line, String ours) {
        if (line == null) return false;
        Matcher m = REFUSAL.matcher(line);
        return m.matches() && m.group(1).equals(ours);
    }

    /**
     * Android 10 to 12. Before 10 there is no such line; from 13 Android asks the owner before each reading of the
     * log, and refuses without asking while the app is not in front.
     */
    static boolean supported(int sdk) {
        return sdk >= 29 && sdk <= 32;
    }

    /** Portal put something on the clipboard. */
    synchronized void ours(long now) {
        own = now;
    }

    /** A refusal was seen. -1: do nothing. Otherwise how long to wait before opening the reader. */
    synchronized long signal(long now, boolean locked) {
        if (locked || waiting || now - own < OWN_MS) return -1;
        waiting = true;
        return Math.max(0, opened + APART_MS - now);
    }

    /** The wait is over, whether or not a reader could be opened. */
    synchronized void opened(long now) {
        waiting = false;
        opened = now;
    }

    /** Once per copy. {@code stamp}: when it was copied, 0 if unknown. */
    synchronized boolean take(long stamp) {
        if (stamp != 0 && stamp == taken) return false;
        taken = stamp;
        return true;
    }
}
