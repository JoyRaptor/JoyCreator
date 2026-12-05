import com.fadcam.ui.faditor.ai.LiveSteps;

/**
 * TAB-1 K7b, every room: Joybot's changes land live in the room beside his chat, one undo press per request
 * (the owner's rule: one press, one step). A second write of the same request joins its step, unless the person
 * changed something in between; another request, or a forgotten one, is a step of its own.
 *
 * <p>Run: {@code bash tools/jvm-harness/run-livesteps.sh}
 */
public class LiveStepsTest {

    private static int passed = 0, failed = 0;

    public static void main(String[] args) {
        LiveSteps s = new LiveSteps();
        eq("first write of a request: its own step", true, s.opens("a", 3));
        s.landed("a", 4);
        eq("the same request again, nothing else between: joins it", false, s.opens("a", 4));
        s.landed("a", 4);
        eq("and again: still the one step", false, s.opens("a", 4));
        eq("the same request after the person made a step: a new step", true, s.opens("a", 5));
        s.landed("a", 6);
        eq("after the person undid Joybot's step: a new step", true, s.opens("a", 5));
        eq("another request: its own step", true, s.opens("b", 6));
        s.landed("b", 7);
        s.forget();
        eq("forgotten (the room reloaded): its own step", true, s.opens("b", 7));
        eq("no request id: always its own step", true, s.opens(null, 7));
        s.landed(null, 8);
        eq("still none: never merges", true, s.opens(null, 8));
        eq("empty request id: its own step", true, s.opens("", 8));
        s.landed("", 9);
        eq("empty again: never merges", true, s.opens("", 9));
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    private static void eq(String what, Object want, Object got) {
        if (want.equals(got)) { passed++; return; }
        failed++;
        System.out.println("FAIL " + what + ": wanted " + want + ", got " + got);
    }
}
