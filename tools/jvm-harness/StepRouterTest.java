import com.fadcam.ui.faditor.ai.joybot.StepRouter;
import com.fadcam.ui.faditor.ai.joybot.StepRouter.Role;
import com.fadcam.ui.faditor.ai.joybot.StepRouter.Step;

/**
 * BOT-4 per-step model routing: cheap for simple steps, seeing for look, the person's own for plans.
 * Also covers the roles the "Models for each step" sheet shows.
 * Run: bash tools/jvm-harness/run-steprouter.sh
 */
public class StepRouterTest {
    static int pass = 0, fail = 0;
    static void eq(String what, Object want, Object got) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "   want=" + want + " got=" + got); }
    }
    static final String PAID = "anthropic/claude-sonnet-5-5", FREE = "openrouter/free", FREEM = "meta/llama:free";

    public static void main(String[] a) {
        // plans and first acting steps always keep the person's own model
        eq("plan keeps own", PAID, StepRouter.pick(PAID, Step.PLAN, true, false, FREE));
        eq("first act keeps own", PAID, StepRouter.pick(PAID, Step.ACT, true, false, FREE));
        // look: a text-only model borrows the free router's eyes; one that sees keeps its own
        eq("look, blind model borrows eyes", FREE, StepRouter.pick(PAID, Step.LOOK, true, true, null));
        eq("look, seeing model keeps own", PAID, StepRouter.pick(PAID, Step.LOOK, true, false, null));
        eq("look off OpenRouter keeps own", PAID, StepRouter.pick(PAID, Step.LOOK, false, true, null));
        eq("look already on router", FREE, StepRouter.pick(FREE, Step.LOOK, true, true, null));
        // wrap-up (everything worked, only words left) goes to the cheap pick when there is one
        eq("wrap-up uses cheap pick", FREEM, StepRouter.pick(PAID, Step.WRAP, true, false, FREEM));
        eq("wrap-up with no cheap pick keeps own", PAID, StepRouter.pick(PAID, Step.WRAP, true, false, null));
        eq("wrap-up off OpenRouter keeps own", PAID, StepRouter.pick(PAID, Step.WRAP, false, false, FREEM));
        // never dearer: a paid 'cheap' pick is refused, a free own model stays put
        eq("paid cheap pick refused", PAID, StepRouter.pick(PAID, Step.WRAP, true, false, "x/paid-model"));
        eq("own already free", FREEM, StepRouter.pick(FREEM, Step.WRAP, true, false, FREE));
        eq("isFree :free", true, StepRouter.isFree("a/b:free"));
        eq("isFree router", true, StepRouter.isFree(FREE));
        eq("isFree paid", false, StepRouter.isFree(PAID));
        eq("isFree null", false, StepRouter.isFree(null));

        // a model the person chose for a role is the "own" model for that step, so the same
        // never-dearer rules apply to it
        eq("a chosen quick model carries the wrap-up", FREEM,
                StepRouter.pick(FREEM, Step.WRAP, true, false, null));
        eq("a chosen blind look model still borrows eyes", FREE,
                StepRouter.pick(PAID, Step.LOOK, true, true, null));

        // roles: which sheet row a step uses
        eq("first step plans", Role.PLAN, StepRouter.roleOf(0, false));
        eq("later step is quick", Role.QUICK, StepRouter.roleOf(3, false));
        eq("picture on first step looks", Role.LOOK, StepRouter.roleOf(0, true));
        eq("picture on later step looks", Role.LOOK, StepRouter.roleOf(2, true));
        eq("plan step is the planning role", Role.PLAN, StepRouter.roleFor(Step.PLAN));
        eq("act step is a quick role", Role.QUICK, StepRouter.roleFor(Step.ACT));
        eq("wrap step is a quick role", Role.QUICK, StepRouter.roleFor(Step.WRAP));
        eq("look step is the looking role", Role.LOOK, StepRouter.roleFor(Step.LOOK));

        // which kind of step each round is (the agent asks this every round)
        eq("first round plans", Step.PLAN, StepRouter.stepOf(false, 0, false));
        eq("first round plans even if it could wrap", Step.PLAN, StepRouter.stepOf(false, 0, true));
        eq("later round acts", Step.ACT, StepRouter.stepOf(false, 2, false));
        eq("later round with nothing owed wraps", Step.WRAP, StepRouter.stepOf(false, 2, true));
        eq("a picture looks on the first round", Step.LOOK, StepRouter.stepOf(true, 0, false));
        eq("a picture looks later", Step.LOOK, StepRouter.stepOf(true, 3, true));

        // the sheet's one-line summary
        eq("summary none", "One model for every step", StepRouter.summary(null, "", null));
        eq("summary one", "1 step uses a model of your choice", StepRouter.summary("x", null, null));
        eq("summary three", "3 steps use a model of your choice", StepRouter.summary("x", "y", "z"));
        eq("every role has a label and hint", true, allText());

        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }

    static boolean allText() {
        for (Role r : Role.values()) if (r.label.isEmpty() || r.hint.isEmpty()) return false;
        return true;
    }
}
