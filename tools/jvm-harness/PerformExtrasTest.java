import cc.joycreator.avatar.perform.Inputs;
import cc.joycreator.avatar.perform.Take;

import java.util.List;
import java.util.Map;

/** PARITY rows 35-36: Turn right round, Show-off loop and the voice meter. Run: bash tools/jvm-harness/run-avatar-perform.sh */
public class PerformExtrasTest {
    static int pass, fail;
    static final double DT = 0.0334;
    static long now;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    static Map<String, Object> tick(Inputs in) {
        now += 33;
        return in.frame(DT, now);
    }

    static double d(Map<String, Object> f, String k) {
        Object o = f.get(k);
        return o instanceof Number ? ((Number) o).doubleValue() : 0;
    }

    public static void main(String[] a) {
        Inputs in = new Inputs();
        in.setSettings(new org.json.JSONObject());

        // Turn right round: a slider -1..1 that is the spin signal, eased, kept until let go
        Map<String, Object> f = tick(in);
        ok(f.get("spin") == null, "no spin lane until the slider is used");
        in.spin(0.5);
        for (int i = 0; i < 60; i++) f = tick(in);
        ok(Math.abs(d(f, "spin") - 0.5) < 0.02, "spin eases to the slider");
        in.spin(9);
        ok(in.spinNow() == 1.0, "spin stops at the edge");
        in.letGoOfEverything();
        for (int i = 0; i < 90; i++) f = tick(in);
        ok(Math.abs(d(f, "spin")) < 0.02, "let go of everything turns it back to the front");

        // a pass records the spin while the slider is held, and a take plays it back
        in.record();
        in.spinHeld(true);
        for (int i = 0; i < 30; i++) { in.spin(i / 30.0); tick(in); }
        in.spinHeld(false);
        Take t = in.recorder.take();
        ok(t != null && t.ch.containsKey("spin"), "a pass writes the spin lane");

        // Show-off loop: looks around, talks, changes mood by itself; anything held is yours
        Inputs s = new Inputs();
        s.setSettings(new org.json.JSONObject());
        ok(!s.showingOff(), "show-off starts off");
        s.showOff(true);
        ok(s.showingOff(), "show-off turns on");
        double minX = 9, maxX = -9, maxMouth = 0;
        java.util.Set<Object> vis = new java.util.HashSet<>();
        for (int i = 0; i < 900; i++) {
            Map<String, Object> g = tick(s);
            minX = Math.min(minX, d(g, "turnX"));
            maxX = Math.max(maxX, d(g, "turnX"));
            maxMouth = Math.max(maxMouth, d(g, "mouth"));
            vis.add(g.get("vis"));
        }
        ok(maxX - minX > 0.4, "show-off looks around");
        ok(maxMouth > 0.3, "show-off talks");
        ok(vis.size() > 1, "show-off changes mouth shape");
        s.head(-1, 0);
        double tx = 0;
        for (int i = 0; i < 60; i++) tx = d(tick(s), "turnX");
        ok(tx < -0.8, "a finger on the head pad beats show-off");
        s.releaseHead();
        s.letGoOfEverything();
        ok(!s.showingOff(), "let go of everything ends show-off");
        for (int i = 0; i < 60; i++) f = tick(s);
        ok(Math.abs(d(f, "turnX")) < 0.1, "and the head comes back to the middle");

        // voice meter: the mic's openness, 0 when the mic is off
        Inputs v = new Inputs();
        ok(v.voiceLevel() == 0, "no mic, no level");
        v.mic(true);
        v.micHeard(0.6, "Ah");
        ok(Math.abs(v.voiceLevel() - 0.6) < 1e-9, "the meter shows what the mic hears");
        v.mic(false);
        ok(v.voiceLevel() == 0, "mic off, level 0");

        System.out.println((fail == 0 ? "ALL OK: " : "FAILED: ") + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
