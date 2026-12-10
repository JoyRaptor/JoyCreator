package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.AiAppStore;
import com.fadcam.ui.faditor.ai.joybot.AiApps;
import com.fadcam.ui.faditor.ai.joybot.AiLaunch;

import java.util.ArrayList;
import java.util.List;

/**
 * P067/P068: Joybot opens another AI app for the person (ChatGPT, Gemini, Claude, OpenArt, Copilot, or a button they
 * added) with a ready-made prompt already copied: their words, the project's size and shape, "no watermark". The same
 * {@link AiApps#pack} and {@link AiLaunch} as the chat's "AI apps" button; the installed app first, the browser second.
 */
final class AiAppActions {
    private AiAppActions() { }

    private static final String FAMILY = "ai apps";

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("open_ai_app", "Open another AI app with a prompt copied")
                .help("Opens another AI app for the person, the installed app or else its website, with a ready-made prompt"
                        + " on the clipboard to paste: prompt, then the project's size and shape, then \"No watermark.\". Use it"
                        + " when they want a picture or answer from that app (\"make this in ChatGPT\"). app: ChatGPT, Gemini,"
                        + " Claude, OpenArt, Copilot, or the name of a button they added. Write the prompt as the person would"
                        + " want it pasted. The chosen app stays as a button in the chat's AI apps list. Nothing in the project changes.")
                .wing("APP", FAMILY).effect(Effect.READ)
                .where("Joybot chat › AI apps")
                .text("app", true, "ChatGPT, Gemini, Claude, OpenArt, Copilot, or a button the person added")
                .text("prompt", true, "What to ask that app, ready to paste")
                .build(), AiAppActions::open);
    }

    @NonNull
    private static ActionResult open(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String stored = AiAppStore.kept(ctx.app);
        AiApps.App app = AiApps.find(a.str("app"), stored);
        if (app == null) {
            List<String> names = new ArrayList<>();
            for (AiApps.App c : AiApps.CATALOG) names.add(c.name);
            for (AiApps.App k : AiApps.kept(stored)) if (k.pkg.isEmpty()) names.add(k.name);
            throw new ActionError("There's no AI app called \"" + a.str("app") + "\". These open: " + String.join(", ", names)
                    + ". Another one can be added in the chat's AI apps button (Add your own).");
        }
        String words = a.str("prompt");
        if (words == null || words.trim().isEmpty()) throw new ActionError("Write the prompt to copy for " + app.name + ".");
        int w = 0, h = 0;
        if (ctx.projectId != null && !ctx.projectId.isEmpty()) {
            try {
                com.fadcam.ui.faditor.model.FaditorProject proj =
                        new com.fadcam.ui.faditor.project.ProjectStorage(ctx.app).load(ctx.projectId);
                if (proj != null) {
                    int[] wh = com.fadcam.ui.faditor.slides.SlideFiles.dimensionsFor(proj);
                    w = wh[0]; h = wh[1];
                }
            } catch (RuntimeException ignored) { }
        }
        String packed = AiApps.pack(words, w, h);
        if (!app.pkg.isEmpty()) AiAppStore.setKept(ctx.app, AiApps.keep(stored, app.id));
        if (!AiLaunch.open(ctx.app, app, packed)) throw new ActionError("Couldn't open " + app.name + " on this phone.");
        return ActionResult.unchanged("Opened " + app.name + " with the prompt copied" + (w > 0 ? " (sized " + w + "×" + h + ")" : "")
                + ": the person pastes it there (long-press the text box › Paste). Pictures made there come back by sharing"
                + " them to Joy Creator.");
    }
}
