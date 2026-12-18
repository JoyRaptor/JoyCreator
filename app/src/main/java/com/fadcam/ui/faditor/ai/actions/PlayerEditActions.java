package com.fadcam.ui.faditor.ai.actions;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.player.PlayerHands;
import com.fadcam.ui.player.edit.EditTrail;
import com.fadcam.ui.player.edit.QuickEdit;
import com.fadcam.ui.player.edit.QuickEditWords;
import com.fadcam.ui.player.edit.QuickEdits;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The player toolkit as actions (PTK-1, owner 12-17): one per quick edit ({@code player_edit_<tool>}), the same calls
 * as the player's edit strip, so they work from Joybot's buttons with no AI and when asked in words. Each makes a NEW
 * copy beside the original (never overwriting it), the player moves on to the copy, and {@code player_undo} moves the
 * copy to Recently deleted. Plus the group rows and the answer to the offer to tidy the copies.
 */
final class PlayerEditActions {
    private PlayerEditActions() { }

    private static final String FAMILY = "player";
    /** A long video's clean-up can take minutes on a phone. */
    private static final int MAX_SECONDS = 30 * 60;

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        for (QuickEdit e : QuickEdits.all()) add(r, e);

        r.add(ActionSpec.of("player_edit_group", "Show a group of quick edits to pick from")
                .help("Shows the buttons of one group of the player's quick edits in the chat: turn (quarter turns,"
                        + " upside down, straighten), crop (9:16, 1:1, 16:9), looks (black and white and five grades),"
                        + " gif (GIF or loop), speed (2x, slow motion, time-lapse, any speed).")
                .wing("APP", FAMILY).effect(Effect.READ).where("the video player › Joybot › quick edits")
                .choice("group", true, "Which group", Arrays.asList(QuickEditWords.GROUP_TURN, QuickEditWords.GROUP_CROP,
                        QuickEditWords.GROUP_LOOKS, QuickEditWords.GROUP_GIF, QuickEditWords.GROUP_SPEED))
                .build(), (c, a) -> {
                    String g = a.str("group");
                    PlayerActions.onMain(() -> { PlayerActions.video(); return Boolean.TRUE; });
                    PlayerHands.followUp(PlayerHands.FollowUp.group(g == null ? QuickEditWords.GROUP_LOOKS : g));
                    return ActionResult.unchanged("Which one?");
                });

        r.add(ActionSpec.of("player_edit_tidy", "Tidy the copies the quick edits made")
                .help("Answers the offer to tidy after several quick edits on one file. keep_original_and_final: the"
                        + " copies in between go to Recently deleted; only_final: the original too; dont_touch: nothing."
                        + " Only copies the quick edits made are ever touched, and nothing is deleted for good. Use it only"
                        + " with the person's own choice.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › tidy the copies")
                .choice("choice", true, "What to keep", Arrays.asList("keep_original_and_final", "only_final", "dont_touch"))
                .build(), (c, a) -> {
                    EditTrail.Choice ch = choice(a.str("choice"));
                    return PlayerActions.done(PlayerActions.waitFor(t -> PlayerActions.video().tidy(ch, t), 120));
                });
    }

    private static void add(@NonNull ActionRegistry<AppCtx> r, @NonNull QuickEdit e) {
        ActionSpec.Builder b = ActionSpec.of(e.action(), e.say)
                .help(e.hint + ". Makes a NEW copy named \"<name> - " + e.tag + "\" beside the original in the Library"
                        + " (the original is never changed); the player then plays the copy. Undo moves the copy to"
                        + " Recently deleted." + (e.forSound ? "" : " Videos only.")
                        + (e.asks() ? " Leave the values out to use where the playhead is or the usual amount; ask=true"
                        + " shows a slider in the chat for the person to pick instead." : ""))
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › quick edits › " + e.label);
        for (QuickEdit.Value v : e.values) {
            String unit = v.time ? "seconds from the start" : v.unit;
            b.number(v.arg, false, v.label + " (" + unit + ")", v.min, v.time ? null : v.max);
        }
        if (e.asks()) b.flag("ask", false, "true: show the slider in the chat instead of making the copy now");
        r.add(b.build(), (c, a) -> {
            PlayerActions.onMain(() -> { PlayerActions.video(); return Boolean.TRUE; });   // "No video is playing" first
            if (e.asks() && Boolean.TRUE.equals(a.bool("ask"))) {
                PlayerHands.followUp(PlayerHands.FollowUp.slider(e.id));
                return ActionResult.unchanged(e.values.size() > 1 ? "Drag the sliders to pick, then Do it."
                        : "Drag the slider to pick, then Do it.");
            }
            Map<String, Double> values = new HashMap<>();
            for (QuickEdit.Value v : e.values) if (a.has(v.arg) && a.num(v.arg) != null) values.put(v.arg, a.num(v.arg));
            return PlayerActions.done(PlayerActions.waitFor(t -> PlayerActions.video().quickEdit(e, values, t), MAX_SECONDS));
        });
    }

    @NonNull
    static EditTrail.Choice choice(String s) {
        String c = s == null ? "" : s.trim().toLowerCase(Locale.ROOT);
        if (c.startsWith("keep")) return EditTrail.Choice.KEEP_ORIGINAL_AND_FINAL;
        if (c.startsWith("only")) return EditTrail.Choice.ONLY_FINAL;
        return EditTrail.Choice.DONT_TOUCH;
    }
}
