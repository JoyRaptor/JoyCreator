package com.fadcam.ui.faditor.ai.actions;

import java.util.HashMap;
import java.util.Map;

/**
 * help_topic (BOT2-b, HelpActions): the model reads a help topic it was not sent. Run by run-helppick.sh,
 * in the actions package so it can reach the family.
 */
public final class HelpActionsTest {
    private static int pass, fail;

    private static void check(String what, boolean ok, String detail) {
        if (ok) { pass++; System.out.println("PASS  " + what); }
        else { fail++; System.out.println("FAIL  " + what + "  [" + detail + "]"); }
    }

    public static void main(String[] argv) throws Exception {
        ActionRegistry<AppCtx> reg = new ActionRegistry<>();
        HelpActions.register(reg);
        ActionSpec spec = reg.spec("help_topic");
        check("help_topic is declared", spec != null, "");
        check("help_topic only reads", spec != null && spec.effect == ActionSpec.Effect.READ, "");
        check("help_topic is in a family sent with every request (navigate)", spec != null && "navigate".equals(spec.family),
                spec == null ? "" : spec.family);

        AppCtx ctx = new AppCtx(new android.content.Context(), null);
        Map<String, Object> args = new HashMap<>();
        args.put("id", "studio_pip_sound");
        ActionResult r = reg.run(ctx, "help_topic", args);
        check("help_topic reads a topic by id", r.toToolText().contains("studio_pip_sound: "), r.toToolText());
        check("help_topic changes nothing", !r.changed, "");
        check("help_topic opens nothing", ctx.route == null, String.valueOf(ctx.route));

        args.put("id", "nonsense-topic-zzqq");
        boolean threw = false;
        try { reg.run(ctx, "help_topic", args); } catch (ActionError e) { threw = e.getMessage().contains("OTHER HELP TOPICS"); }
        check("an unknown id is refused with where to look", threw, "");

        System.out.println();
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
