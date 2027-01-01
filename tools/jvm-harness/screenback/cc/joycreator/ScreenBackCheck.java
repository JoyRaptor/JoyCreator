package cc.joycreator;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** What a class of phone tests does to the screen before it starts: on a real phone nothing, whatever it finds. */
public final class ScreenBackCheck {
    private static int bad, seen;

    private static void check(boolean ok, String what) {
        seen++;
        if (!ok) { bad++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        // every mix of notes and of what is changed: 3 things, each noted or not, each changed or not
        for (int n = 0; n < 8; n++) for (int c = 0; c < 8; c++) {
            Map<String, String> noted = new HashMap<>(), now = new HashMap<>();
            int notes = 0, changed = 0, both = 0;
            for (int i = 0; i < 3; i++) {
                boolean is = (n >> i & 1) == 1, ch = (c >> i & 1) == 1;
                if (is) { noted.put(ScreenSize.NOTED[i], i == 2 ? "free" : "reset"); notes++; }
                if (ch) { now.put(ScreenSize.NOTED[i], "changed"); changed++; }
                if (is && ch) both++;
            }
            ScreenSize.Start phone = ScreenSize.atStart(false, noted, now), emu = ScreenSize.atStart(true, noted, now);
            check(phone.run.isEmpty(), "a real phone is given no command (" + noted + ", " + now + "): " + phone.run);
            check(phone.say.size() == changed, "a real phone: each change is said: " + phone.say);
            for (int i = 0; i < 3; i++) {
                String what = ScreenSize.NOTED[i], del = "settings delete global " + ScreenSize.note(what);
                check(emu.run.contains(del) == noted.containsKey(what), "an emulator: only what a test noted is put back: " + what + " " + emu.run);
                int at = emu.run.indexOf(i == 2 ? "wm user-rotation free" : "wm " + what + " reset");
                check(!noted.containsKey(what) || at >= 0 && at < emu.run.indexOf(del), "an emulator: put back first, the note taken away after: " + emu.run);
            }
            check(emu.say.size() == notes + changed - both, "an emulator: all of it is said: " + emu.say);
        }
        // what the tests' own commands note, and where
        List<String> ran = new ArrayList<>();
        ScreenSize.Shell sh = cmd -> { ran.add(cmd); return "Physical size: 1080x2280\n"; };
        for (String cmd : new String[]{"wm size 960x540", "wm density 240"}) {
            try { ScreenSize.filter(cmd, false, sh); check(false, "a real phone refuses " + cmd); } catch (org.junit.AssumptionViolatedException ok) { seen++; }
        }
        for (String cmd : new String[]{"wm size reset", "wm density reset", "wm user-rotation lock 1", "wm set-user-rotation free", "wm size"}) ScreenSize.filter(cmd, false, sh);
        check(ran.isEmpty(), "a real phone gets no note: " + ran);
        ScreenSize.filter("wm size 960x540", true, sh);
        check(ran.toString().equals("[wm size, settings put global joy_tests_was_size reset]"), "an emulator: noted before the change: " + ran);
        ran.clear();
        check("wm size reset".equals(ScreenSize.filter("wm size reset", true, sh)) && ran.toString().equals("[settings delete global joy_tests_was_size]"),
                "an emulator: the test's own clean-up takes the note away: " + ran);
        System.out.println("screenback: " + seen + " looked at, " + bad + " wrong");
        if (bad > 0) System.exit(1);
    }
}
