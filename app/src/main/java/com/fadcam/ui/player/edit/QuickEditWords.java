package com.fadcam.ui.player.edit;

import java.util.Locale;

/**
 * Asking for a quick edit in words with no AI connected (PTK-1: "or you ask in words"): "make it black and white",
 * "cut the silences", "shrink it to send" find their tool; "crop it" or "a look" finds the group to pick from. Pure.
 */
public final class QuickEditWords {

    /** A group of tools Joybot asks you to pick from. */
    public static final String GROUP_TURN = "turn", GROUP_CROP = "crop", GROUP_LOOKS = "looks",
            GROUP_GIF = "gif", GROUP_SPEED = "speed", GROUP_SOUND = "sound", GROUP_WORDS = "words";

    private QuickEditWords() {}

    /** The tool asked for, or "group:&lt;name&gt;", or null when the words are not about a quick edit. */
    public static String match(String said) {
        if (said == null) return null;
        String t = " " + said.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9:&×\\s]", " ").replaceAll("\\s+", " ").trim() + " ";
        if (t.trim().isEmpty()) return null;
        // the most particular first
        if (has(t, "lock on my eyes", "lock my eyes", "lock on the eyes", "lock onto my eyes", "eye lock", "eyes locked",
                "keep my eyes still", "keep my eyes in the same", "lock on my face", "lock onto my face")) return QuickEdits.LOCK_EYES;
        if (has(t, "follow my face", "follow the face", "follows my face", "follows the face", "track my face", "face follow",
                "follow me", "keep my face in")) return has(t, "square", "1:1") ? QuickEdits.FOLLOW_SQUARE : QuickEdits.FOLLOW_TALL;
        if (has(t, "blur the face", "blur a face", "blur faces", "hide a face", "blur face", "blur their face", "blur his face", "blur her face", "blur my face",
                "hide the face", "hide their face", "hide his face", "hide her face", "faces blurred", "anonymi")) return QuickEdits.BLUR_FACES;
        if (has(t, "visualizer", "visualiser", "musicscape", "music scape", "vislab", "music look", "lights that move")) return QuickEdits.SOUND_LOOK;
        if (has(t, "add music", "add some music", "music under", "background music", "put music", "add a song", "put a song", "soundtrack")) return QuickEdits.MUSIC;
        if (has(t, " title", " logo", "intro card")) return QuickEdits.TITLE;
        // "mute" alone may mean how it PLAYS (the player's own sound button): only clear asks take the sound out
        if (has(t, "remove the sound", "take out the sound", "take the sound out", "delete the sound", "strip the sound", "remove the audio",
                "delete the audio", "strip the audio", "mute the video", "mute the clip", "no sound on it")) return QuickEdits.MUTE;
        if (has(t, "even out", "loudness", "too quiet", "too loud", "make it louder", "normalise", "normalize", "same volume", "same loudness"))
            return QuickEdits.EVEN_SOUND;
        if (has(t, "caption", "subtitle", "write what i say", "words on screen", "text of what")) return QuickEdits.CAPTIONS;
        if (has(t, "auto fix", "autofix", "auto-fix", "fix the colo", "fix the light", "too dark", "brighten", "make it brighter",
                "colour cast", "color cast", "too blue", "too orange", "too yellow", "white balance", "fix the exposure")) return QuickEdits.AUTO_FIX;
        if (has(t, "black and white", "black & white", " b&w ", " bw ", "grayscale", "greyscale", "monochrome")) return QuickEdits.LOOK_BW;
        if (has(t, "warm")) return QuickEdits.LOOK_WARM;
        if (has(t, "cool look", "cooler", "cold look", "blue look", "make it cool")) return QuickEdits.LOOK_COOL;
        if (has(t, "film look", "filmic", "cinematic", "vintage film", "film grain")) return QuickEdits.LOOK_FILM;
        if (has(t, "punchy", "vivid", "pop the colo", "more colourful", "more colorful", "saturat")) return QuickEdits.LOOK_PUNCHY;
        if (has(t, "faded", "fade the colo", "washed out", "muted")) return QuickEdits.LOOK_FADED;
        if (has(t, "clean my voice", "clean up my voice", "clean the voice", "clean voice", "clean the sound", "clean up the sound",
                "background noise", "the wind", " windy", "remove noise", "noise", "echo", "hum ", "sound better", "voice better")) return QuickEdits.CLEAN_VOICE;
        if (has(t, "silence", "silent", "pauses", "dead air", "quiet bits", "quiet parts")) return QuickEdits.SILENCES;
        if (has(t, "before here", "before this", "delete the start", "cut the start", "trim the start", "remove the start", "everything before")) return QuickEdits.CUT_BEFORE;
        if (has(t, "after here", "after this", "delete the end", "cut the end", "trim the end", "remove the end", "everything after")) return QuickEdits.CUT_AFTER;
        if (has(t, "cut out", "cut this bit", "remove this bit", "remove a bit", "cut a bit", "delete this bit", "cut the middle")) return QuickEdits.CUT_BIT;
        if (has(t, "9:16", "9 16", "9x16", "portrait crop", "crop tall", "tall crop", "story size", "for stories", "vertical")) return QuickEdits.CROP_TALL;
        if (has(t, "1:1", "square")) return QuickEdits.CROP_SQUARE;
        if (has(t, "16:9", "16 9", "16x9", "widescreen", "wide crop", "crop wide", "landscape crop")) return QuickEdits.CROP_WIDE;
        if (has(t, "crop")) return "group:" + GROUP_CROP;
        if (has(t, "steady", "stabili", "shaky", "shaking", "shake", "wobbly", "jitter", "jumpy")) return QuickEdits.STEADY;
        if (has(t, "straighten", "level it", "crooked", "tilted", "not level")) return QuickEdits.STRAIGHTEN;
        if (has(t, "upside down", "180")) return QuickEdits.TURN_OVER;
        if (has(t, "turn right", "rotate right", "clockwise", "turn it right")) return QuickEdits.TURN_RIGHT;
        if (has(t, "turn left", "rotate left", "anticlockwise", "counterclockwise", "counter clockwise", "turn it left")) return QuickEdits.TURN_LEFT;
        if (has(t, "rotate", "turn it", "sideways", "right way up", "the right way")) return "group:" + GROUP_TURN;
        if (has(t, "shrink", "smaller file", "compress", "to send", "too big", " mb ", "file size", "email it", "whatsapp")) return QuickEdits.SHRINK;
        if (has(t, " gif ", "a gif", "gif")) return QuickEdits.GIF;
        if (has(t, "boomerang", "loop")) return QuickEdits.LOOP;
        if (has(t, "time lapse", "timelapse", "time-lapse")) return QuickEdits.TIMELAPSE;
        if (has(t, "slow mo", "slow motion", "slowmo", "slow it down", "slow down a video", "slow down the video", "slow this down", "slow down my video")) return QuickEdits.SLOW;
        // "faster" or "speed" alone may mean how it PLAYS (the player's own speed buttons): only clear asks make a copy
        if (has(t, "make it 2x", "make it twice as fast", "twice as fast", "double speed copy", "speed up the video", "speed up a video", "speed up my video", "make it faster")) return QuickEdits.FAST;
        if (has(t, "change the speed of the video", "speed copy", "change its speed")) return "group:" + GROUP_SPEED;
        if (has(t, "sound tools", "work on the sound", "change the sound", "fix the sound")) return "group:" + GROUP_SOUND;
        if (has(t, "a look", "colour grade", "color grade", "filter", "grade it", "looks")) return "group:" + GROUP_LOOKS;
        return null;
    }

    private static boolean has(String t, String... words) {
        for (String w : words) if (t.contains(w)) return true;
        return false;
    }
}
