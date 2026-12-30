package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.player.PlayerHands;
import com.fadcam.ui.player.edit.QuickEdit;
import com.fadcam.ui.player.edit.QuickEditWords;
import com.fadcam.ui.player.edit.QuickEdits;

import java.util.ArrayList;
import java.util.List;

/**
 * Joybot's quick-edit buttons over the player (PTK-1, owner 12-17: "Joybot is serving you up the tools a la carte").
 * Each is one app action ({@code PlayerEditActions}) that runs with no AI connected. A tool with a value asks first:
 * its button brings a slider into the chat. Groups (looks, crops, turns, GIF, speed) open a row to pick from.
 */
public final class PlayerEditIdeas {

    private PlayerEditIdeas() {}

    /** The first row's quick edits, before the player's other buttons. */
    static void add(@NonNull List<Idea> out) {
        boolean picture = hasPicture();
        PlayerHands.Video v = PlayerHands.open();
        if (v != null && v.edited()) {                        // PTK-r: keep it as its own video, or go back
            out.add(Idea.of("ptk_save_new", Idea.Kind.DIRECT, "Save as new video").say("Save it as a new video")
                    .hint("Writes the edited version beside the original").step(Idea.Step.of("player_save_new"))
                    .priority(82).build());
            out.add(Idea.of("ptk_revert", Idea.Kind.DIRECT, "Back to original").say("Back to the original")
                    .hint("Every edit off; Undo brings them back").step(Idea.Step.of("player_revert"))
                    .priority(81).build());
        }
        int p = 80;
        for (String entry : QuickEdits.chatRow(picture, hasSound())) {
            if (entry.startsWith("group:")) out.add(group(entry.substring(6), p--));
            else out.add(tool(QuickEdits.byId(entry), p--));
        }
    }

    /** The tools of one group, as buttons. */
    @NonNull
    public static List<Idea> groupRow(@NonNull String group) {
        if (PlayerIdeas.LOOK.equals(group)) return PlayerIdeas.lookRow();
        List<Idea> out = new ArrayList<>();
        int p = 50;
        for (QuickEdit e : QuickEdits.group(group, hasPicture(), hasSound())) out.add(tool(e, p--));
        return out;
    }

    /** The three answers to the offer to tidy older saved versions (owner's words, 12-17; PTK-r 12-18). */
    @NonNull
    public static List<Idea> tidyRow() {
        List<Idea> out = new ArrayList<>();
        out.add(tidy("keep_original_and_final", "Keep original + newest", "Keep my original and the newest",
                "The older saved versions go to Trash", 30));
        out.add(tidy("only_final", "Only the newest", "Keep only the newest",
                "The original and the older saved versions go to Trash", 29));
        out.add(tidy("dont_touch", "Don't touch anything", "Don't touch anything", "Every version stays", 28));
        return out;
    }

    /** The words "ask a quick edit" with no AI connected: its button, or null. */
    @Nullable
    public static Idea typed(@NonNull String text) {
        String m = QuickEditWords.match(text);
        if (m == null) return null;
        if (m.startsWith("group:")) return group(m.substring(6), 50);
        QuickEdit e = QuickEdits.byId(m);
        if (e == null || (e.needsPicture && !hasPicture())) return null;
        return tool(e, 50);
    }

    @NonNull
    static Idea tool(@NonNull QuickEdit e, int priority) {
        Idea.Step step = e.asks() ? Idea.Step.of(e.action(), "ask", Boolean.TRUE) : Idea.Step.of(e.action());
        return Idea.of("ptk_" + e.id, Idea.Kind.DIRECT, e.label).say(e.say)
                .hint(e.hint + (QuickEdits.writesFile(e) ? " (a new file)" : " (the original stays as it is)"))
                .step(step).priority(priority).build();
    }

    @NonNull
    private static Idea group(@NonNull String g, int priority) {
        String label, say, hint;
        switch (g) {
            case QuickEditWords.GROUP_TURN: label = "Turn or straighten…"; say = "Turn it the right way"; hint = "A quarter turn, upside down, or level"; break;
            case QuickEditWords.GROUP_CROP: label = "Crop to a shape…"; say = "Crop it to a shape"; hint = "9:16, 1:1 or 16:9"; break;
            case QuickEditWords.GROUP_LOOKS: label = "Black & white, looks…"; say = "Give it a look"; hint = "Auto fix, Black and white, Warm, Cool, Film, Punchy, Faded, a MusicScape look"; break;
            case QuickEditWords.GROUP_WORDS: label = "Captions, title, blur…"; say = "Captions, a title or blurred faces"; hint = "Write what is said, put a title or logo on the start, or blur faces"; break;
            case QuickEditWords.GROUP_SOUND: label = "Sound…"; say = "Work on the sound"; hint = "Even it out, add music, or take the sound out"; break;
            case QuickEditWords.GROUP_GIF: label = "GIF or loop…"; say = "Make a GIF or a loop"; hint = "From a bit you pick"; break;
            default: label = "Speed, GIF, loop…"; say = "Change its speed"; hint = "2×, slow motion, time-lapse, any speed, a GIF or a loop"; break;
        }
        return Idea.of("ptk_group_" + g, Idea.Kind.DIRECT, label).say(say).hint(hint)
                .step(Idea.Step.of("player_edit_group", "group", g)).priority(priority).build();
    }

    @NonNull
    private static Idea tidy(@NonNull String choice, @NonNull String label, @NonNull String say, @NonNull String hint,
                             int priority) {
        return Idea.of("ptk_tidy_" + choice, Idea.Kind.DIRECT, label).say(say).hint(hint)
                .step(Idea.Step.of("player_edit_tidy", "choice", choice)).priority(priority).build();
    }

    private static boolean hasSound() {
        PlayerHands.Video v = PlayerHands.open();
        return v == null || v.hasSound();
    }

    private static boolean hasPicture() {
        PlayerHands.Video v = PlayerHands.open();
        return v == null || v.hasPicture();
    }
}
