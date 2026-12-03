import com.fadcam.ui.faditor.ai.joybot.StepRouter;
import com.fadcam.ui.faditor.ai.joybot.StepRouter.Role;

/** BOT-4 per-step model routing. Run: bash tools/jvm-harness/run-steprouter.sh */
public class StepRouterTest {
    static int pass = 0, fail = 0;
    static void eq(String what, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   want=" + want + " got=" + got); }
    }
    public static void main(String[] a) {
        eq("first step plans", Role.PLAN, StepRouter.roleOf(0, false));
        eq("later step is quick", Role.QUICK, StepRouter.roleOf(3, false));
        eq("picture on first step looks", Role.LOOK, StepRouter.roleOf(0, true));
        eq("picture on later step looks", Role.LOOK, StepRouter.roleOf(2, true));
        eq("nothing chosen keeps own", "own/m", StepRouter.pick(null, "own/m", false));
        eq("blank chosen keeps own", "own/m", StepRouter.pick("  ", "own/m", false));
        eq("chosen is used", "big/m", StepRouter.pick("big/m", "own/m", false));
        eq("chosen is trimmed", "big/m", StepRouter.pick(" big/m ", "own/m", false));
        eq("after a fallback own is kept (never dearer)", "own/m", StepRouter.pick("big/m", "own/m", true));
        eq("summary none", "One model for every step", StepRouter.summary(null, "", null));
        eq("summary one", "1 step uses a model of your choice", StepRouter.summary("x", null, null));
        eq("summary three", "3 steps use a model of your choice", StepRouter.summary("x", "y", "z"));
        eq("every role has a label and hint", true, allText());
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
    static boolean allText() {
        for (Role r : Role.values()) if (r.label.isEmpty() || r.hint.isEmpty()) return false;
        return true;
    }
}
