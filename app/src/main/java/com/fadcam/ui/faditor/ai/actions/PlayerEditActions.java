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
 * as the player's edit strip, so they work from Joybot's buttons with no AI and when asked in words. PTK-r (12-18):
 * each edit is a step on the file's recipe (the original is never changed, nothing is written per tweak) and
 * {@code player_undo} takes it off; Save as new video, Shrink to send and GIF write real files. Plus Back to original,
 * the group rows and the answer to the offer to tidy older saved versions.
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
                        + " upside down, straighten), crop (9:16, 1:1, 16:9), looks (auto fix, black and white, five grades, a MusicScape look), sound (even it out, add music, take it out), words (captions, title or logo, blur faces),"
                        + " gif (GIF or loop), speed (2x, slow motion, time-lapse, any speed).")
                .wing("APP", FAMILY).effect(Effect.READ).where("the video player › Joybot › quick edits")
                .choice("group", true, "Which group", Arrays.asList(QuickEditWords.GROUP_TURN, QuickEditWords.GROUP_CROP,
                        QuickEditWords.GROUP_LOOKS, QuickEditWords.GROUP_SOUND, QuickEditWords.GROUP_WORDS, QuickEditWords.GROUP_GIF, QuickEditWords.GROUP_SPEED))
                .build(), (c, a) -> {
                    String g = a.str("group");
                    PlayerActions.onMain(() -> { PlayerActions.video(); return Boolean.TRUE; });
                    PlayerHands.followUp(PlayerHands.FollowUp.group(g == null ? QuickEditWords.GROUP_LOOKS : g));
                    return ActionResult.unchanged("Which one?");
                });

        r.add(ActionSpec.of("player_save_new", "Save the edited video as a new video")
                .help("Writes what the player shows (the original with its quick edits) as its own video beside the"
                        + " original, named after what was done (\"<name> - B&W - trimmed\"). Only when the person asks to"
                        + " keep, export or save it: edits otherwise stay a recipe on the original and take no room."
                        + " Refused when it would leave the phone under 2 GB free. Undo moves the new file to Trash.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › Save as new video")
                .build(), (c, a) -> PlayerActions.done(PlayerActions.waitFor(t -> PlayerActions.video().saveAsNew(t), MAX_SECONDS), "new video"));

        r.add(ActionSpec.of("player_revert", "Back to the original, with every quick edit off")
                .help("Turns every quick edit on the open file off so the original plays (it was never changed). The edits"
                        + " are kept: Undo turns them all back on in one press.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › Back to original")
                .build(), (c, a) -> PlayerActions.done(PlayerActions.waitFor(t -> PlayerActions.video().revert(t), 600), "change back to the original"));

        r.add(ActionSpec.of("player_edit_tidy", "Tidy older saved versions of this video")
                .help("Answers the offer to tidy after several Save as new videos from one original. keep_original_and_final:"
                        + " the older saved versions go to Trash; only_final: the original too; dont_touch:"
                        + " nothing. Only versions saved with Save as new are ever touched (never a GIF or a copy to send),"
                        + " and nothing is deleted for good. Use it only with the person's own choice.")
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › Joybot › tidy the copies")
                .choice("choice", true, "What to keep", Arrays.asList("keep_original_and_final", "only_final", "dont_touch"))
                .build(), (c, a) -> {
                    EditTrail.Choice ch = choice(a.str("choice"));
                    return PlayerActions.done(PlayerActions.waitFor(t -> PlayerActions.video().tidy(ch, t), 120), "tidy-up");
                });
    }

    private static void add(@NonNull ActionRegistry<AppCtx> r, @NonNull QuickEdit e) {
        ActionSpec.Builder b = ActionSpec.of(e.action(), e.say)
                .help(e.hint + (QuickEdits.writesFile(e)
                        ? ". Writes a NEW file named \"<name> - " + e.tag + "\" beside the original, made from what the"
                        + " player shows (edits included). Undo moves it to Trash."
                        : ". Adds the edit to the open file's recipe: the player plays the edited version, the original"
                        + " is never changed and no file is written (Save as new video does that when asked). Undo takes"
                        + " the edit off.") + (e.forSound ? "" : " Videos only.")
                        + (e.asks() ? " Leave the values out to use where the playhead is or the usual amount; ask=true"
                        + " shows a slider in the chat for the person to pick instead." : ""))
                .wing("APP", FAMILY).effect(Effect.EDIT).where("the video player › quick edits › " + e.label);
        for (QuickEdit.Value v : e.values) {
            String unit = v.time ? "seconds from the start" : v.unit;
            b.number(v.arg, false, v.label + " (" + unit + ")", v.min, v.time ? null : v.max);
        }
        for (QuickEdit.Text t : e.texts) {
            b.text(t.arg, false, t.isFile() ? t.label + ": only the person can pick a file, in the card ask=true shows; never make one up"
                    : t.kind == QuickEdit.Text.Kind.WORDS ? t.label : t.label + ": a look's id, as the card gives it; ask=true shows them all");
            if (t.isFile()) b.text(t.arg + "_name", false, "The picked file's name");
        }
        if (e.asks()) b.flag("ask", false, "true: show the slider in the chat instead of doing it now");
        r.add(b.build(), (c, a) -> {
            PlayerActions.onMain(() -> { PlayerActions.video(); return Boolean.TRUE; });   // "No video is playing" first
            if (e.asks() && Boolean.TRUE.equals(a.bool("ask"))) {
                PlayerHands.followUp(PlayerHands.FollowUp.slider(e.id));
                return ActionResult.unchanged(!e.texts.isEmpty() ? "Pick what you want, then Do it." : e.values.size() > 1 ? "Drag the sliders to pick, then Do it."
                        : "Drag the slider to pick, then Do it.");
            }
            Map<String, String> texts = new HashMap<>();
            for (QuickEdit.Text t : e.texts) {
                String said = a.has(t.arg) ? a.str(t.arg) : null;
                if (said == null || said.trim().isEmpty()) continue;
                if (t.isFile()) {
                    if (!said.startsWith("content://")) continue;            // only a file the person picked
                    String name = a.has(t.arg + "_name") ? a.str(t.arg + "_name") : null;
                    if (name != null) texts.put(t.arg + "_name", name);
                }
                texts.put(t.arg, said.trim());
            }
            if (!e.texts.isEmpty() && texts.isEmpty()) {                     // nothing chosen: the card asks for it
                PlayerHands.followUp(PlayerHands.FollowUp.slider(e.id));
                return ActionResult.unchanged("Pick it here, then Do it.");
            }
            Map<String, Double> values = new HashMap<>();
            for (QuickEdit.Value v : e.values) if (a.has(v.arg) && a.num(v.arg) != null) values.put(v.arg, a.num(v.arg));
            return PlayerActions.done(PlayerActions.waitFor(t -> PlayerActions.video().quickEdit(e, values, texts, t), MAX_SECONDS), "“" + e.label + "”");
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
