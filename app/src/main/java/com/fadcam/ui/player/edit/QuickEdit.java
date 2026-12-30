package com.fadcam.ui.player.edit;

import java.util.Collections;
import java.util.List;

/**
 * One tool of the player toolkit (PTK-1, owner 12-17): what it is called on its button and in Joybot's chat, what
 * the new copy's name says it did, and the values it asks for (a slider in the chat). Pure data, no Android.
 */
public final class QuickEdit {

    /** What dragging a value's slider shows on the player while the chat is see-through. */
    public enum Preview {
        /** Nothing to show (the copy shows it). */
        NONE,
        /** The player jumps to the time being picked (trim points, a section's ends). */
        SEEK,
        /** The video plays at the picked speed. */
        SPEED,
        /** The picture turns by the picked angle. */
        ROTATE
    }

    /** A value the tool needs: one slider. */
    public static final class Value {
        public final String arg;
        public final String label;
        /** Words after the number ("s", "MB", "x", "°", "%"). */
        public final String unit;
        public final double min, max, step, def;
        /**
         * Seconds tied to the video: {@code max} &lt; 0 means "the video's length"; {@code def} &lt; 0 means "where
         * the playhead is" plus {@code -def - 1} seconds (so -1 is the playhead itself, -4 three seconds later).
         */
        public final boolean time;
        public final Preview preview;

        public Value(String arg, String label, String unit, double min, double max, double step, double def,
                     boolean time, Preview preview) {
            this.arg = arg;
            this.label = label;
            this.unit = unit;
            this.min = min;
            this.max = max;
            this.step = step;
            this.def = def;
            this.time = time;
            this.preview = preview;
        }

        /** The slider's top for a video of {@code lengthS} seconds. */
        public double top(double lengthS) {
            return max < 0 ? Math.max(min + step, lengthS) : max;
        }

        /** Where the slider starts, with the playhead at {@code atS} of {@code lengthS} seconds. */
        public double start(double atS, double lengthS) {
            double v = def < 0 ? atS + (-def - 1) : def;
            return Math.max(min, Math.min(top(lengthS), v));
        }
    }

    /** Words to type or a file to choose, asked in the same card as the sliders. */
    public static final class Text {
        public enum Kind { WORDS, SOUND, PICTURE, SOUND_LOOK, TITLE_LOOK }
        /** WORDS: the words. A file: its uri; its name goes under {@code arg + "_name"}. A look (MusicScape, TitleScreen): its id. */
        public final String arg;
        public final String label;
        public final Kind kind;

        /** A file only the person can pick. */
        public boolean isFile() { return kind == Kind.SOUND || kind == Kind.PICTURE; }

        public Text(String arg, String label, Kind kind) {
            this.arg = arg;
            this.label = label;
            this.kind = kind;
        }
    }

    public final String id;
    /** The button and chip words. */
    public final String label;
    /** Material Symbols name on the player's button. */
    public final String icon;
    /** What the chip says for you in the chat ("Make it black and white"). */
    public final String say;
    /** The hover label's second line and the chip's hint. */
    public final String hint;
    /** What the new copy's name says ("trimmed" makes "holiday - trimmed.mp4"). */
    public final String tag;
    public final List<Value> values;
    /** Usually none. */
    public final List<Text> texts;
    /** Works on a sound file too (not only a video). */
    public final boolean forSound;
    /** Needs the picture (a video), so a sound file never offers it. */
    public final boolean needsPicture;
    /** 1 = the low-hanging batch, 2 = the rest. */
    public final int batch;

    QuickEdit(String id, String label, String icon, String say, String hint, String tag, List<Value> values,
              boolean forSound, boolean needsPicture, int batch) {
        this(id, label, icon, say, hint, tag, values, Collections.emptyList(), forSound, needsPicture, batch);
    }

    QuickEdit(String id, String label, String icon, String say, String hint, String tag, List<Value> values, List<Text> texts,
              boolean forSound, boolean needsPicture, int batch) {
        this.texts = Collections.unmodifiableList(texts);
        this.id = id;
        this.label = label;
        this.icon = icon;
        this.say = say;
        this.hint = hint;
        this.tag = tag;
        this.values = values == null ? Collections.emptyList() : Collections.unmodifiableList(values);
        this.forSound = forSound;
        this.needsPicture = needsPicture;
        this.batch = batch;
    }

    /** True when it asks for something first (a slider, words or a file, in the chat). */
    public boolean asks() { return !values.isEmpty() || !texts.isEmpty(); }

    /** Its one value is a moment that starts at the playhead (the flags): a player button does it there at once. */
    public boolean atPlayhead() {
        return texts.isEmpty() && values.size() == 1 && values.get(0).time && values.get(0).def == -1;
    }

    /**
     * Where the slider {@code v} starts. A bit to pick (From and To) near the end moves back so it keeps its three
     * seconds: at the very end both would start on the last frame, a bit with nothing in it.
     */
    public double start(Value v, double atS, double lengthS) {
        double at = atS;
        if (values.size() == 2 && values.get(0).time && values.get(1).time) {
            double bit = -values.get(1).def - 1;
            at = Math.max(0, Math.min(atS, lengthS - bit));
        }
        return v.start(at, lengthS);
    }

    /** The Joybot app action that runs it. */
    public String action() { return "player_edit_" + id; }

    /** The value named {@code arg}, or null. */
    public Value value(String arg) {
        for (Value v : values) if (v.arg.equals(arg)) return v;
        return null;
    }
}
