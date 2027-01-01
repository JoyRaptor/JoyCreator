package cc.joycreator;

import android.os.Build;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Every test's shell helper passes its command through here. `wm size` and `wm density` are for emulators only:
 * a Samsung phone keeps its owner's chosen resolution as an override, so a test's "reset" changes their phone.
 * On an emulator, "reset" puts back the override that was there before the tests' first change.
 *
 * What was there before is noted in the emulator's own settings as well. A test that Android ends leaves the screen as it
 * was then (1-1: a screen 540 px high, and two sound tests after it found no bar to tap): the next class finds the note as
 * it starts and puts the screen back ({@link ScreenBack}). A note is only ever written on an emulator.
 */
public final class ScreenSize {
    public interface Shell { String run(String cmd); }

    private static final Pattern CHANGE = Pattern.compile("\\s*wm\\s+(size|density)\\s+(\\S+)\\s*");
    private static final Pattern TURN = Pattern.compile("\\s*wm\\s+(?:set-)?user-rotation\\s+(lock|free)\\b.*");
    private static final Map<String, String> was = new HashMap<>();
    /** The notes, by what was changed: a key of the emulator's global settings each. */
    static final String[] NOTED = {"size", "density", "rotation"};

    static String note(String what) { return "joy_tests_was_" + what; }

    public static boolean emulator() {
        return Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish") || Build.PRODUCT.startsWith("sdk");
    }

    /**
     * The command to run in place of {@code cmd}, or null to run nothing. A change asked of a real phone throws,
     * which skips the test; a "reset" there does nothing (it is what every clean-up sends).
     */
    public static synchronized String filter(String cmd, boolean emulator, Shell raw) {
        Matcher turn = TURN.matcher(cmd);
        if (turn.matches()) {
            if (emulator) raw.run(turn.group(1).equals("lock") ? "settings put global " + note("rotation") + " free"
                    : "settings delete global " + note("rotation"));
            return cmd;
        }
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
            if (old == null) return null;
            raw.run("settings delete global " + note(what));
            return "wm " + what + " " + old;
        }
        if (!was.containsKey(what)) {
            Matcher o = Pattern.compile("Override [a-z]+: (\\S+)").matcher(raw.run("wm " + what));
            was.put(what, o.find() ? o.group(1) : "reset");
            raw.run("settings put global " + note(what) + " " + was.get(what));   // before the change: nothing is left unnoted
        }
        return cmd;
    }

    /** What a class does to the screen before its first test: the commands to run, and the words for the log. */
    static final class Start {
        final List<String> run = new ArrayList<>(), say = new ArrayList<>();
    }

    /**
     * Decided here, run by {@link ScreenBack}. {@code noted}: the note of each of {@link #NOTED}, or null. {@code now}: what
     * differs from the factory's screen as the class starts, or null.
     * A real phone gets no command whatever is found: its screen is its owner's, and what looks changed is only said.
     */
    static Start atStart(boolean emulator, Map<String, String> noted, Map<String, String> now) {
        Start s = new Start();
        for (String what : NOTED) {
            String back = noted.get(what), is = now.get(what);
            if (!emulator) {
                if (is != null) s.say.add("the phone's " + what + " is set to " + is + ": its owner's, left as it is");
            } else if (back != null && !back.isEmpty() && !back.equals("null")) {
                if (what.equals("rotation")) {
                    s.run.add("wm user-rotation free");
                    s.run.add("wm set-user-rotation free");          // (Android 11's older name)
                } else s.run.add("wm " + what + " " + back);
                s.run.add("settings delete global " + note(what));   // last: stopped in between, the next class does it again
                s.say.add("an earlier class left the " + what + " changed (" + (is == null ? "not seen now" : is) + "): put back to " + back);
            } else if (is != null) s.say.add("the " + what + " is set to " + is + ", not by an earlier class: left as it is");
        }
        return s;
    }
}
