package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.HelpPick;

/**
 * help_topic (BOT2-b): a request carries only the help that fits its words ({@link HelpPick}) and the ids of
 * every other topic; this reads one of those. Its family is "navigate", so it is sent with every request.
 */
final class HelpActions {
    private HelpActions() { }

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("help_topic", "Read a help topic")
                .help("Read one of the app's help answers: the id from OTHER HELP TOPICS in your instructions, or"
                        + " the question in a few words. Read it before explaining how to do something whose answer"
                        + " you were not given, so you name the real buttons.")
                .wing("APP", "navigate").effect(Effect.READ)
                .where("Joybot › ask \"how do I…\"")
                .text("id", true, "The topic id (e.g. joybrush_export), or the question in a few words")
                .build(), HelpActions::read);
    }

    @NonNull
    private static ActionResult read(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String id = a.str("id");
        if (id == null) throw new ActionError("help_topic needs an id from OTHER HELP TOPICS.");
        String text = HelpPick.read(id);
        if (text == null) throw new ActionError("No help topic \"" + id + "\". Use an id from OTHER HELP TOPICS.");
        return ActionResult.unchanged(text);
    }
}
