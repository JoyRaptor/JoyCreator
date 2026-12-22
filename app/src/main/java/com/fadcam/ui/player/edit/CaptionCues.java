package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PTK-17 Auto captions: heard words (with their times) grouped into short caption lines, each drawn as a picture
 * ({@link WordPicture}) and laid over the video near the bottom for its own time by a timed list of pictures.
 * A line ends at a sentence end, at a pause, or before it grows too long to read in one look. Pure.
 */
public final class CaptionCues {

    /** A line never holds more letters than this (two short lines on a phone). */
    public static final int MAX_CHARS = 42;
    /** A line never stays up longer than this (seconds), so it keeps pace with speech. */
    public static final double MAX_S = 3.5;
    /** A pause this long (seconds) between words starts a new line. */
    static final double PAUSE_S = 0.7;
    /** A line stays this long after its last word, unless the next one starts sooner. */
    static final double HOLD_S = 0.4;

    private CaptionCues() {}

    /** One heard word, seconds from the start of the clip. */
    public static final class Word {
        public final String text;
        public final double start, end;

        public Word(String text, double start, double end) {
            this.text = text == null ? "" : text.trim();
            this.start = start;
            this.end = Math.max(start, end);
        }
    }

    /** One caption line on screen. */
    public static final class Cue {
        public final double start, end;
        public final String text;

        Cue(double start, double end, String text) {
            this.start = start;
            this.end = end;
            this.text = text;
        }
    }

    /** The lines for these words, in order, never overlapping. */
    public static List<Cue> of(List<Word> words) {
        List<Cue> out = new ArrayList<>();
        List<Word> line = new ArrayList<>();
        int chars = 0;
        for (int i = 0; i < words.size(); i++) {
            Word w = words.get(i);
            if (w.text.isEmpty()) continue;
            if (!line.isEmpty()) {
                Word last = line.get(line.size() - 1);
                boolean pause = w.start - last.end > PAUSE_S;
                boolean tooLong = chars + 1 + w.text.length() > MAX_CHARS || w.end - line.get(0).start > MAX_S;
                if (pause || tooLong || endsSentence(last.text)) {
                    out.add(cue(line));
                    line.clear();
                    chars = 0;
                }
            }
            chars += (line.isEmpty() ? 0 : 1) + w.text.length();
            line.add(w);
        }
        if (!line.isEmpty()) out.add(cue(line));
        // each line holds a moment after its last word, but gives way to the next
        List<Cue> held = new ArrayList<>();
        for (int i = 0; i < out.size(); i++) {
            Cue c = out.get(i);
            double end = c.end + HOLD_S;
            if (i + 1 < out.size()) end = Math.min(end, out.get(i + 1).start);
            held.add(new Cue(c.start, Math.max(end, c.start + 0.05), c.text));
        }
        return held;
    }

    private static boolean endsSentence(String t) {
        return t.endsWith(".") || t.endsWith("?") || t.endsWith("!");
    }

    private static Cue cue(List<Word> line) {
        StringBuilder b = new StringBuilder();
        for (Word w : line) b.append(b.length() == 0 ? "" : " ").append(w.text);
        return new Cue(line.get(0).start, line.get(line.size() - 1).end, b.toString());
    }

    /** FFmpeg's timed list of pictures, {@code seconds} long: {@code line-<n>.png} for each cue, {@code clear.png} between. */
    public static String list(List<Cue> cues, double seconds) {
        StringBuilder b = new StringBuilder("ffconcat version 1.0\n");
        double at = 0;
        for (int i = 0; i < cues.size(); i++) {
            Cue c = cues.get(i);
            double from = Math.max(at, Math.min(seconds, c.start)), to = Math.min(seconds, c.end);
            if (to <= from) continue;
            if (from - at > 0.001) show(b, "clear.png", from - at);
            show(b, "line-" + i + ".png", to - from);
            at = to;
        }
        if (seconds - at > 0.001) show(b, "clear.png", seconds - at);
        return b.append("file 'clear.png'\n").toString();       // the last picture has no length of its own
    }

    private static void show(StringBuilder b, String picture, double seconds) {
        b.append("file '").append(picture).append("'\nduration ").append(String.format(Locale.ROOT, "%.3f", seconds)).append('\n');
    }

    /** {height, bottom of the words} of the strip at the foot of a {@code h} tall picture that holds the captions. */
    static int[] strip(int h) {
        int tall = FrameMath.even(h * 0.3);
        return new int[]{tall, tall - (int) Math.round(h * 0.07)};
    }
}
