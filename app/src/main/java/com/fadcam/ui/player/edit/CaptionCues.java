package com.fadcam.ui.player.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PTK-17 Auto captions: heard words (with their times) grouped into short caption lines, and those lines written as a
 * subtitle file (ASS) FFmpeg burns onto the picture in the app's own font, white with a dark outline near the bottom.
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

    /** The subtitle file (ASS) for a {@code w} x {@code h} picture in font {@code font}. */
    public static String ass(List<Cue> cues, int w, int h, String font) {
        int size = (int) Math.round(Math.min(w, h) * 0.065);
        int margin = (int) Math.round(h * 0.08);
        int outline = Math.max(2, size / 12);
        StringBuilder b = new StringBuilder();
        b.append("[Script Info]\nScriptType: v4.00+\nWrapStyle: 0\nScaledBorderAndShadow: yes\n")
                .append("PlayResX: ").append(w).append("\nPlayResY: ").append(h).append("\n\n")
                .append("[V4+ Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, "
                        + "Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, "
                        + "Alignment, MarginL, MarginR, MarginV, Encoding\n")
                .append("Style: Default,").append(font).append(',').append(size)
                .append(",&H00FFFFFF,&H00FFFFFF,&H00101010,&H80000000,-1,0,0,0,100,100,0,0,1,").append(outline)
                .append(",1,2,").append(margin).append(',').append(margin).append(',').append(margin).append(",1\n\n")
                .append("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n");
        for (Cue c : cues) {
            b.append("Dialogue: 0,").append(time(c.start)).append(',').append(time(c.end)).append(",Default,,0,0,0,,")
                    .append(clean(c.text)).append('\n');
        }
        return b.toString();
    }

    /** No subtitle codes can ride in on a heard word: braces and backslashes go, lines stay one line. */
    private static String clean(String t) {
        return t.replace('{', '(').replace('}', ')').replace("\\", "").replace('\n', ' ').replace('\r', ' ');
    }

    /** h:mm:ss.cc, the subtitle file's time. */
    public static String time(double s) {
        long cs = Math.round(Math.max(0, s) * 100);
        long h = cs / 360000, m = cs / 6000 % 60, sec = cs / 100 % 60, c = cs % 100;
        return String.format(Locale.ROOT, "%d:%02d:%02d.%02d", h, m, sec, c);
    }
}
