import cc.joycreator.avatar.solve.Signals;
import cc.joycreator.avatar.ui.SignalMap;

import java.util.HashMap;
import java.util.Map;

/** A take from the pilot stores the mouth shape as a number, the phone as a name: both must read. */
public class SignalMapTest {
    static int pass, fail;

    static void ok(boolean c, String what) {
        if (c) pass++;
        else {
            fail++;
            System.out.println("FAIL " + what);
        }
    }

    public static void main(String[] a) {
        Map<String, Object> m = new HashMap<>();
        m.put("vis", "Oh");
        ok("Oh".equals(SignalMap.toSignals(m, 0, 0).viseme), "a shape by name reads as itself");
        m.put("vis", 3.0);
        ok("Oh".equals(SignalMap.toSignals(m, 0, 0).viseme), "the pilot's shape number 3 is Oh");
        m.put("vis", 99.0);
        ok("Neutral".equals(SignalMap.toSignals(m, 0, 0).viseme), "a number out of range is neutral");
        // Turn right round (spin) and the extra turn pads (dx:/dy: lanes, one pair per pad) must reach the solver
        Map<String, Object> w = new HashMap<>();
        w.put("spin", 0.5);
        w.put("dx:headB", 0.25);
        w.put("dy:headB", -0.75);
        Signals sw = SignalMap.toSignals(w, 0, 0);
        ok(sw.spin == 0.5, "the Turn right round lane becomes the spin signal");
        double[] dl = sw.dial.get("headB");
        ok(dl != null && dl[0] == 0.25 && dl[1] == -0.75, "an extra pad's dx:/dy: lanes become that pad's dial");
        Map<String, Object> half = new HashMap<>();
        half.put("dx:only", 0.4);
        ok(SignalMap.toSignals(half, 0, 0).dial.get("only")[1] == 0, "a pad with only an across lane rests up and down");
        // a walking (planted) hand: hLw / hRw say its place is on the stage (the pilot's al-inputs applySig; Codex X6 C5)
        Map<String, Object> hw = new HashMap<>();
        hw.put("hLx", 10.0);
        hw.put("hLy", 20.0);
        hw.put("hLw", 1.0);
        hw.put("hRx", 30.0);
        hw.put("hRy", 40.0);
        hw.put("hRw", 0.0);
        Signals sh = SignalMap.toSignals(hw, 0, 0);
        ok(sh.hand.get("L") != null && sh.hand.get("L").w, "hLw 1 makes the left hand a walking hand");
        ok(sh.hand.get("R") != null && !sh.hand.get("R").w, "hRw 0 leaves the right hand on the body");
        Map<String, Object> lone = new HashMap<>();
        lone.put("hLw", 1.0);
        ok(SignalMap.toSignals(lone, 0, 0).hand.get("L") == null, "hLw with no place for the hand puts no hand anywhere");
        System.out.println((fail > 0 ? "FAILED " : "PASSED ") + pass + " checks, " + fail + " failures");
        System.exit(fail > 0 ? 1 : 0);
    }
}
