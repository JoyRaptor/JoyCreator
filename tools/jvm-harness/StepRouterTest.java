import com.fadcam.ui.faditor.ai.joybot.StepRouter;
import com.fadcam.ui.faditor.ai.joybot.StepRouter.Step;

/** BOT-4 per-step model routing: cheap for simple steps, seeing for look, the person's own for plans. Run: bash tools/jvm-harness/run-steprouter.sh */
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
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
