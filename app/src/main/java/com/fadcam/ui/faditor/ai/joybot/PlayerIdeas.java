package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;

import com.fadcam.ui.player.LookPart;
import com.fadcam.ui.player.PlayerHands;

import java.util.ArrayList;
import java.util.List;

/**
 * Joybot's buttons over the video player (REB-REC, owner's picks 12-10): the old ⋮ sheet's actions, each one app
 * action ({@code com.fadcam.ui.faditor.ai.actions.PlayerActions}) that runs with no AI connected. Typing the button's
 * words works offline too (the chat matches them); anything else he is asked about the video goes to the AI.
 */
public final class PlayerIdeas {

    /** Every button shows (they scroll), plus "Something else?". */
    public static final int MAX = 30;   // PTK-1: the quick edits come first (up to 11), then the old menu (16 with LIB-m's Save the sound)

    /** The row that sets how the player looks (PLAY-g4). */
    public static final String LOOK = "player_look";

    private PlayerIdeas() {}

    /** Each part of the look as the button that changes it from what it is now. */
    @NonNull
    static List<Idea> lookRow() {
        List<Idea> out = new ArrayList<>();
        PlayerHands.Video v = PlayerHands.open();
        if (v == null) return out;
        if (v.hasPicture()) look(out, v, LookPart.AMBIENT, "Light around the film", "No light around it", "The film's own colours glow on the wall", 50);
        look(out, v, LookPart.GRAFFITI, "Graffiti around it", "Black around it", "What is behind the film", 49);
        if (!v.look(LookPart.MIDDLE)) look(out, v, LookPart.SLANTED, "Slanted play buttons", "Round play button", "The buttons at the foot", 48);
        look(out, v, LookPart.OLD_WAVE, "Old sound wave", "Coloured sound wave", "The sound as the bar", 47);
        look(out, v, LookPart.SCISSORS, "Scissors on the player", "Hide the scissors", "The edit tools, one tap away", 46);
        look(out, v, LookPart.MIDDLE, "The earlier look", "The new look", "Play in the middle, black around it, the old wave", 45);
        return out;
    }

    private static void look(List<Idea> out, PlayerHands.Video v, LookPart p, String on, String off, String hint, int priority) {
        boolean to = !v.look(p);
        out.add(Idea.of("player_look_" + p.word, Idea.Kind.DIRECT, to ? on : off).say(to ? on : off).hint(hint)
                .step(Idea.Step.of(LOOK, "part", p.word, "on", to ? "on" : "off")).priority(priority).build());
    }

    static void add(@NonNull List<Idea> out) {
        PlayerEditIdeas.add(out);   // PTK-1 (owner 12-17): quick edits as new copies, served a la carte
        out.add(direct("player_share", "Share", "Share this", "Send it to an app or a person", 60));
        out.add(direct("player_edit_in_studio", "Edit in Studio", "Edit this in Studio", "A new Studio project with it", 58));
        // LIB-v3/v5 (owner 12-17): rename it, move it, see where it lives
        out.add(direct("player_rename", "Rename", "Rename this", "A new name; it stays where it is", 57));
        out.add(direct("player_move", "Move", "Move this to another folder", "Pick a folder of your Joy Creator folder", 57));
        out.add(direct("player_show_in_library", "Show in Library", "Show this in the Library", "Where it lives, lit up", 57));
        // LIB-m1 / LIB-m2 (owner 12-17): keep the exact frame or the sound, as a file beside the video
        out.add(direct("player_save_frame", "Save this frame", "Save this frame as a picture", "The exact frame, full size, beside the video", 56));
        out.add(direct("player_save_sound", "Save the sound", "Save this video's sound as its own file", "An M4A beside the video; or ask for MP3", 55));
        out.add(direct("player_info", "Details", "Show this video's details", "Size, length, codec, where it is", 54));
        out.add(Idea.of("player_screen_off", Idea.Kind.DIRECT, "Play with screen off")
                .say("Keep playing with the screen off").hint("Sound carries on with the screen off or in another app")
                .step(Idea.Step.of("player_screen_off", "on", "toggle")).priority(52).build());
        out.add(Idea.of("player_sleep_30", Idea.Kind.DIRECT, "Sleep in 30 min")
                .say("Stop playing in 30 minutes").hint("Pauses the video in half an hour")
                .step(Idea.Step.of("player_sleep_timer", "minutes", 30)).priority(50).build());
        out.add(speed(0.5f, 48));
        out.add(speed(1f, 47));
        out.add(speed(1.5f, 46));
        out.add(speed(2f, 45));
        out.add(direct("player_look", "Player look…", "Change how the player looks", "Light or graffiti around the film, the buttons, the sound wave", 44));
        out.add(Idea.of("player_trash", Idea.Kind.DIRECT, "Delete")
                .say("Move this video to Trash").hint("Asks first; you can bring it back")
                .step(Idea.Step.of("player_trash")).priority(40).build());
        out.add(direct("player_undo", com.fadcam.ui.player.PlayerHands.undoWords(), "Undo that", "Takes back the last change I made here", 30));
    }

    private static Idea direct(String tool, String label, String say, String hint, int priority) {
        return Idea.of(tool, Idea.Kind.DIRECT, label).say(say).hint(hint).step(Idea.Step.of(tool)).priority(priority).build();
    }

    private static Idea speed(float s, int priority) {
        String words = s == Math.round(s) ? String.valueOf(Math.round(s)) : String.valueOf(s);
        return Idea.of("player_speed_" + words, Idea.Kind.DIRECT, words + "× speed")
                .say("Play at " + words + "× speed").hint(s == 1f ? "Normal speed" : "Changes how fast it plays")
                .step(Idea.Step.of("player_speed", "speed", (double) s)).priority(priority).build();
    }
}
