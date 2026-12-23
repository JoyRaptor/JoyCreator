package com.fadcam.ui.player.edit;

import com.fadcam.ui.player.edit.QuickEdit.Preview;
import com.fadcam.ui.player.edit.QuickEdit.Value;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Every tool of the player toolkit, in the order the player's edit strip and Joybot's chips show them (PTK-1, owner
 * 12-17: "Let's get all the lowest hanging fruit first and then the rest!"). One list feeds the strip, the chips and
 * the app actions, so the three never disagree.
 */
public final class QuickEdits {

    public static final String CLEAN_VOICE = "clean_voice";
    public static final String CUT_BEFORE = "cut_before";
    public static final String CUT_AFTER = "cut_after";
    public static final String CUT_BIT = "cut_bit";
    public static final String SILENCES = "silences";
    public static final String TURN_RIGHT = "turn_right";
    public static final String TURN_LEFT = "turn_left";
    public static final String TURN_OVER = "turn_over";
    public static final String STRAIGHTEN = "straighten";
    public static final String STEADY = "steady";
    public static final String LOCK_EYES = "lock_eyes";
    public static final String FOLLOW_TALL = "follow_tall";
    public static final String FOLLOW_SQUARE = "follow_square";
    public static final String CROP_TALL = "crop_tall";
    public static final String CROP_SQUARE = "crop_square";
    public static final String CROP_WIDE = "crop_wide";
    public static final String AUTO_FIX = "auto_fix";
    public static final String CAPTIONS = "captions";
    public static final String EVEN_SOUND = "even_sound";
    public static final String MUTE = "mute";
    public static final String MUSIC = "music";
    public static final String TITLE = "title";
    public static final String SOUND_LOOK = "sound_look";
    public static final String BLUR_FACES = "blur_faces";
    public static final String LOOK_BW = "look_bw";
    public static final String LOOK_WARM = "look_warm";
    public static final String LOOK_COOL = "look_cool";
    public static final String LOOK_FILM = "look_film";
    public static final String LOOK_PUNCHY = "look_punchy";
    public static final String LOOK_FADED = "look_faded";
    public static final String SHRINK = "shrink";
    public static final String GIF = "gif";
    public static final String LOOP = "loop";
    public static final String FAST = "speed_fast";
    public static final String SLOW = "slow_mo";
    public static final String TIMELAPSE = "timelapse";
    public static final String SPEED = "speed";

    /** PTK-r: Shrink to send and GIF write a real file (on top of the edits); every other tool is a recipe step. */
    public static boolean writesFile(QuickEdit e) { return e != null && (SHRINK.equals(e.id) || GIF.equals(e.id)); }

    private static final List<QuickEdit> ALL;

    static {
        List<QuickEdit> a = new ArrayList<>();
        a.add(sound(CLEAN_VOICE, "Clean my voice", "record_voice_over", "Clean up my voice",
                "Noise, room echo, hum, a good-mic sound and even loudness, in one go", "clean voice"));
        a.add(sound(CUT_BEFORE, "Delete before here", "sports_score", "Delete everything before here",
                "Keeps from the playhead to the end", "trimmed", at("at", "Start at", -1)));
        a.add(sound(CUT_AFTER, "Delete after here", "sports_score", "Delete everything after here",
                "Keeps from the start to the playhead", "trimmed", at("at", "End at", -1)));
        a.add(sound(CUT_BIT, "Cut out this bit", "content_cut", "Cut out a bit in the middle",
                "Mark where it starts and ends; the rest closes up", "cut",
                at("from", "From", -1), at("to", "To", -4)));
        a.add(sound(SILENCES, "Remove the silences", "graphic_eq", "Remove the silences",
                "The quiet gaps close up, a little air kept around words", "no silences",
                new Value("strength", "How much", "%", 10, 100, 5, 50, false, Preview.NONE)));
        // PTK-16: Studio's own loudness pass, after quiet words are brought up to meet the loud ones
        a.add(sound(EVEN_SOUND, "Even out the sound", "volume_up", "Even out the loudness",
                "Quiet words come up, and it plays as loud as other videos", "evened",
                new Value("amount", "How much", "%", 20, 100, 10, 60, false, Preview.NONE)));
        a.add(picture(MUTE, "Take out the sound", "volume_off", "Take out the sound",
                "Only the picture is left", "no sound"));
        // PTK-16: Studio's Ducker finds the voice; the music steps back under it, loops if it is short, and fades at the end
        a.add(new QuickEdit(MUSIC, "Add music", "library_music", "Add music under it",
                "Pick a song; it goes quieter while someone talks", "music",
                Arrays.asList(new Value("level", "Music level", "%", 5, 100, 5, 40, false, Preview.NONE),
                        new Value("duck", "Quieter under the voice", "%", 0, 100, 10, 80, false, Preview.NONE)),
                Collections.singletonList(new QuickEdit.Text("file", "Choose the music", QuickEdit.Text.Kind.SOUND)), true, false, 2));
        a.add(picture(TURN_RIGHT, "Turn right", "rotate_right", "Turn it a quarter right",
                "A quarter turn clockwise", "turned"));
        a.add(picture(TURN_LEFT, "Turn left", "rotate_left", "Turn it a quarter left",
                "A quarter turn anticlockwise", "turned"));
        a.add(picture(TURN_OVER, "Upside down", "screen_rotation", "Turn it upside down",
                "Half a turn", "turned"));
        a.add(picture(STRAIGHTEN, "Straighten", "straighten", "Straighten it",
                "Tilt it level; the edges are trimmed so no corners show", "straightened",
                new Value("angle", "Tilt", "°", -15, 15, 0.5, 0, false, Preview.ROTATE)));
        // PTK-11: FFmpeg's deshake (the LGPL build has no vid.stab), then a slight zoom so the shaken edges never show
        a.add(picture(STEADY, "Steady it", "video_stable", "Steady a shaky video",
                "Smooths out the shaking; the edges are trimmed a little", "steady",
                new Value("amount", "How much", "%", 20, 100, 10, 60, false, Preview.NONE)));
        // PTK-12 (the owner's favourite): the Avatar room's face model finds the eyes in every frame; the picture moves
        // and turns around them so they stay on one spot
        a.add(picture(LOCK_EYES, "Lock on my eyes", "remove_red_eye", "Lock on my eyes",
                "Your eyes stay on one spot the whole way; the picture moves around them", "eyes locked",
                new Value("amount", "Room to move", "%", 0, 100, 10, 50, false, Preview.NONE)));
        a.add(picture(CROP_TALL, "Crop 9:16", "crop_portrait", "Crop it tall (9:16)",
                "For stories and shorts", "9x16"));
        a.add(picture(CROP_SQUARE, "Crop 1:1", "crop_square", "Crop it square (1:1)",
                "For a square post", "square"));
        a.add(picture(CROP_WIDE, "Crop 16:9", "crop_landscape", "Crop it wide (16:9)",
                "For a wide screen", "16x9"));
        // PTK-13: the same face model; the crop glides after the face like a calm camera operator
        a.add(picture(FOLLOW_TALL, "Follow face 9:16", "person_pin", "Crop it tall, following my face",
                "A 9:16 crop that keeps the face in frame as it moves", "9x16 follow"));
        a.add(picture(FOLLOW_SQUARE, "Follow face 1:1", "face", "Crop it square, following my face",
                "A square crop that keeps the face in frame as it moves", "square follow"));
        // PTK-14: reads a few frames, then sets the light and takes off a colour cast in one exact correction
        a.add(picture(AUTO_FIX, "Auto fix", "brightness_auto", "Fix the light and colour",
                "Brightens a dark shot and takes off a blue or orange cast", "fixed",
                new Value("amount", "How much", "%", 20, 100, 10, 80, false, Preview.NONE)));
        a.add(look(LOOK_BW, "Black & white", "filter_b_and_w", "Make it black and white", "B&W"));
        a.add(look(LOOK_WARM, "Warm", "wb_sunny", "Give it a warm look", "warm"));
        a.add(look(LOOK_COOL, "Cool", "ac_unit", "Give it a cool look", "cool"));
        a.add(look(LOOK_FILM, "Film", "theaters", "Give it a film look", "film"));
        a.add(look(LOOK_PUNCHY, "Punchy", "contrast", "Make the colours punchy", "punchy"));
        a.add(look(LOOK_FADED, "Faded", "filter_vintage", "Give it a faded look", "faded"));
        // PTK-15: any MusicScape look, drawn by the same engine as Studio's export and moving to this clip's own sound
        a.add(new QuickEdit(SOUND_LOOK, "Music look", "graphic_eq", "Put a MusicScape look over it",
                "Lights and shapes over the picture that move with its sound", "music look",
                Collections.singletonList(new Value("amount", "How strong", "%", 10, 100, 5, 80, false, Preview.NONE)),
                Collections.singletonList(new QuickEdit.Text("look", "Which look", QuickEdit.Text.Kind.SOUND_LOOK)), false, true, 2));
        // PTK-17: Studio's own offline speech models hear the words; they are burnt on as short lines in the app's font
        a.add(picture(CAPTIONS, "Captions", "closed_caption", "Add captions",
                "Writes what's said on the picture, heard offline on this phone", "captions"));
        // PTK-19: over the opening seconds, so the length and everything after it stay put
        a.add(new QuickEdit(TITLE, "Title or logo", "title", "Put a title or logo on the start",
                "Big words, a logo or both over the first seconds, then they fade away", "title",
                Collections.singletonList(new Value("seconds", "Stays for", "s", 1, 8, 0.5, 3, false, Preview.NONE)),
                Arrays.asList(new QuickEdit.Text("words", "The title", QuickEdit.Text.Kind.WORDS),
                        new QuickEdit.Text("logo", "Choose a logo or picture", QuickEdit.Text.Kind.PICTURE),
                        new QuickEdit.Text("style", "How the words look", QuickEdit.Text.Kind.TITLE_LOOK)), false, true, 2));
        // PTK-18: the Avatar room's face model finds every face (up to four); each gets a blur window that follows it
        a.add(picture(BLUR_FACES, "Blur faces", "blur_on", "Blur the faces",
                "Hides every face with a blur that follows it", "faces blurred",
                new Value("strength", "How much", "%", 30, 100, 10, 80, false, Preview.NONE)));
        a.add(sound(SHRINK, "Shrink to send", "compress", "Shrink it to send",
                "Fits it under a size, smaller picture only if it must", "small",
                new Value("mb", "Under", "MB", 5, 100, 1, 25, false, Preview.NONE)));
        a.add(picture(GIF, "Make a GIF", "gif", "Make a GIF of a bit",
                "A short moving picture of the part you pick", "GIF",
                at("from", "From", -1), at("to", "To", -4)));
        a.add(picture(LOOP, "Make a loop", "all_inclusive", "Make a loop of a bit",
                "The part you pick, forwards then backwards, twice", "loop",
                at("from", "From", -1), at("to", "To", -4)));
        a.add(sound(FAST, "2× speed", "fast_forward", "Make it twice as fast", "Half as long", "2x"));
        a.add(sound(SLOW, "Slow motion", "slow_motion_video", "Make it slow motion", "Half speed", "slow motion"));
        a.add(picture(TIMELAPSE, "Time-lapse", "timelapse", "Make it a time-lapse",
                "Much faster, without the sound", "time-lapse",
                new Value("times", "Faster by", "×", 4, 20, 1, 8, false, Preview.NONE)));
        a.add(sound(SPEED, "Any speed", "speed", "Change its speed",
                "Pick any speed; it plays that fast while you drag", "speed",
                new Value("times", "Speed", "×", 0.25, 4, 0.05, 1.5, false, Preview.SPEED)));
        ALL = Collections.unmodifiableList(a);
    }

    private QuickEdits() {}

    /** Every tool, in the strip's order. */
    public static List<QuickEdit> all() { return ALL; }

    /** The tools that make sense for this file. */
    public static List<QuickEdit> forFile(boolean hasPicture) { return forFile(hasPicture, true); }

    /** The tools that make sense for this file: a clip with no sound is not offered the ones that only work on sound. */
    public static List<QuickEdit> forFile(boolean hasPicture, boolean hasSound) {
        List<QuickEdit> out = new ArrayList<>();
        for (QuickEdit e : ALL) if (fits(e, hasPicture, hasSound)) out.add(e);
        return out;
    }

    /** True for the tools that could only say "there's no sound in it" on a silent clip. */
    public static boolean needsSound(QuickEdit e) {
        switch (e.id) {
            case CLEAN_VOICE: case SILENCES: case EVEN_SOUND: case MUTE: case CAPTIONS: return true;
            default: return false;
        }
    }

    private static boolean fits(QuickEdit e, boolean hasPicture, boolean hasSound) {
        return (hasPicture || e.forSound) && (hasSound || !needsSound(e));
    }

    /** The tools of a group Joybot offers to pick from (see {@link QuickEditWords}), for this file. */
    public static List<QuickEdit> group(String g, boolean hasPicture) { return group(g, hasPicture, true); }

    /** The same for a clip that may have no sound. */
    public static List<QuickEdit> group(String g, boolean hasPicture, boolean hasSound) {
        String[] ids;
        switch (g == null ? "" : g) {
            case QuickEditWords.GROUP_TURN: ids = new String[]{TURN_RIGHT, TURN_LEFT, TURN_OVER, STRAIGHTEN}; break;
            case QuickEditWords.GROUP_CROP: ids = new String[]{CROP_TALL, CROP_SQUARE, CROP_WIDE, FOLLOW_TALL, FOLLOW_SQUARE}; break;
            case QuickEditWords.GROUP_LOOKS: ids = new String[]{AUTO_FIX, LOOK_BW, LOOK_WARM, LOOK_COOL, LOOK_FILM, LOOK_PUNCHY, LOOK_FADED, SOUND_LOOK}; break;
            case QuickEditWords.GROUP_GIF: ids = new String[]{GIF, LOOP}; break;
            case QuickEditWords.GROUP_WORDS: ids = new String[]{CAPTIONS, TITLE, BLUR_FACES}; break;
            case QuickEditWords.GROUP_SOUND: ids = new String[]{EVEN_SOUND, MUSIC, MUTE}; break;
            case QuickEditWords.GROUP_SPEED: ids = new String[]{FAST, SLOW, TIMELAPSE, SPEED, GIF, LOOP}; break;
            default: ids = new String[0];
        }
        List<QuickEdit> out = new ArrayList<>();
        for (String id : ids) {
            QuickEdit e = byId(id);
            if (e != null && fits(e, hasPicture, hasSound)) out.add(e);
        }
        return out;
    }

    /** What Joybot's first row offers, in order: a tool id, or "group:&lt;name&gt;" for a group to pick from. */
    public static List<String> chatRow(boolean hasPicture) { return chatRow(hasPicture, true); }

    /** The same for a clip that may have no sound. */
    public static List<String> chatRow(boolean hasPicture, boolean hasSound) {
        List<String> out = new ArrayList<>(Arrays.asList(CLEAN_VOICE, CUT_BEFORE, CUT_AFTER, CUT_BIT, SILENCES));
        if (hasPicture) {
            out.add(STEADY);
            out.add(LOCK_EYES);
            out.add("group:" + QuickEditWords.GROUP_WORDS);
            out.add("group:" + QuickEditWords.GROUP_TURN);
            out.add("group:" + QuickEditWords.GROUP_CROP);
            out.add("group:" + QuickEditWords.GROUP_LOOKS);
        }
        out.add("group:" + QuickEditWords.GROUP_SOUND);
        out.add(SHRINK);
        out.add("group:" + QuickEditWords.GROUP_SPEED);
        if (!hasSound) out.removeIf(id -> byId(id) != null && needsSound(byId(id)));
        return out;
    }

    /** The tool with this id, or null. */
    public static QuickEdit byId(String id) {
        for (QuickEdit e : ALL) if (e.id.equals(id)) return e;
        return null;
    }

    private static Value at(String arg, String label, double def) {
        return new Value(arg, label, "s", 0, -1, 0.1, def, true, Preview.SEEK);
    }

    private static QuickEdit sound(String id, String label, String icon, String say, String hint, String tag,
                                   Value... values) {
        return new QuickEdit(id, label, icon, say, hint, tag, Arrays.asList(values), true, false, 1);
    }

    private static QuickEdit picture(String id, String label, String icon, String say, String hint, String tag,
                                     Value... values) {
        return new QuickEdit(id, label, icon, say, hint, tag, Arrays.asList(values), false, true, 1);
    }

    private static QuickEdit look(String id, String label, String icon, String say, String tag) {
        return picture(id, label, icon, say, "This look on it; how strong is up to you", tag,
                new Value("amount", "How strong", "%", 10, 100, 5, 100, false, Preview.NONE));
    }
}
