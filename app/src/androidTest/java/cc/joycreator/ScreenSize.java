package cc.joycreator;

import android.os.Build;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every test's shell helper passes its command through here. `wm size` and `wm density` are for emulators only:
 * a Samsung phone keeps its owner's chosen resolution as an override, so a test's "reset" changes their phone.
 * On an emulator, "reset" puts back the override that was there before the tests' first change.
 */
public final class ScreenSize {
    public interface Shell { String run(String cmd); }

    private static final Pattern CHANGE = Pattern.compile("\\s*wm\\s+(size|density)\\s+(\\S+)\\s*");
    private static final Map<String, String> was = new HashMap<>();

    public static boolean emulator() {
        return Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish") || Build.PRODUCT.startsWith("sdk");
    }

    /**
     * The command to run in place of {@code cmd}, or null to run nothing. A change asked of a real phone throws,
     * which skips the test; a "reset" there does nothing (it is what every clean-up sends).
     */
    public static synchronized String filter(String cmd, boolean emulator, Shell raw) {
        Matcher m = CHANGE.matcher(cmd);
        if (!m.matches()) return cmd;
        String what = m.group(1), to = m.group(2);
        boolean back = to.equals("reset");
        if (!emulator) {
            if (back) return null;
            throw new org.junit.AssumptionViolatedException("SKIPPED: not on a real phone: " + cmd);
        }
        if (back) {
            String old = was.remove(what);
            return old == null ? null : "wm " + what + " " + old;
        }
        if (!was.containsKey(what)) {
            Matcher o = Pattern.compile("Override [a-z]+: (\\S+)").matcher(raw.run("wm " + what));
            was.put(what, o.find() ? o.group(1) : "reset");
        }
        return cmd;
    }
}
