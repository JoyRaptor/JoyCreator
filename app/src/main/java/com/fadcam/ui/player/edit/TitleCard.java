package com.fadcam.ui.player.edit;

import java.util.Locale;

/**
 * PTK-19 Title or logo: the video's opening seconds under a soft dark veil with big words, a logo, or both, all fading
 * away together. The video keeps its length, so nothing after it moves. Pure.
 */
public final class TitleCard {

    private static final double FADE_IN_S = 0.3, FADE_OUT_S = 0.5;
    /** Where the logo's middle sits (share of the height) when words go under it. */
    private static final double LOGO_Y = 0.38;

    private TitleCard() {}

    /** The words broken into lines of at most {@code perLine} letters where a word allows it (a styled title draws the lines it is given). */
    public static String wrap(String words, int perLine) {
        StringBuilder out = new StringBuilder();
        int line = 0;
        for (String w : words.trim().split("\\s+")) {
            if (line > 0 && line + 1 + w.length() > perLine) { out.append('\n'); line = 0; }
            if (line > 0) { out.append(' '); line++; }
            out.append(w);
            line += w.length();
        }
        return out.toString();
    }

    private static int size(int w, int h) { return (int) Math.round(Math.min(w, h) * 0.11); }

    /** About how many lines the words take (the subtitle renderer wraps them evenly itself). */
    public static int lineCount(String words, int w, int h) {
        double perLine = Math.max(4, w * 0.84 / (size(w, h) * 0.55));
        return (int) Math.max(1, Math.ceil(words.trim().length() / perLine));
    }

    /** The words as a subtitle file (ASS): big, white, centred, or under the logo. Long titles shrink to stay inside. */
    public static String ass(String words, int w, int h, double seconds, boolean underLogo, String font) {
        int size = size(w, h);
        while (size > 12 && Math.ceil(words.trim().length() / Math.max(4, w * 0.84 / (size * 0.55))) * size * 1.2 > h * (underLogo ? 0.32 : 0.7)) size -= 2;
        int side = (int) Math.round(w * 0.08);
        String text = words.replace('{', '(').replace('}', ')').replace("\\", "").replace('\r', ' ').trim().replace("\n", "\\N");
        String place = underLogo ? String.format(Locale.ROOT, "\\an8\\pos(%d,%d)", w / 2, (int) Math.round(h * 0.6)) : "\\an5";
        return "[Script Info]\nScriptType: v4.00+\nWrapStyle: 0\nScaledBorderAndShadow: yes\nPlayResX: " + w + "\nPlayResY: " + h + "\n\n"
                + "[V4+ Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, "
                + "Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding\n"
                + "Style: Default," + font + "," + size + ",&H00FFFFFF,&H00FFFFFF,&H00101010,&H80000000,-1,0,0,0,100,100,0,0,1,"
                + Math.max(1, size / 24) + ",1,5," + side + "," + side + ",0,1\n\n"
                + "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n"
                + "Dialogue: 0,0:00:00.00," + CaptionCues.time(seconds) + ",Default,,0,0,0,,{" + place
                + "\\fad(" + Math.round(FADE_IN_S * 1000) + "," + Math.round(FADE_OUT_S * 1000) + ")}" + text + "\n";
    }

    /**
     * The whole picture graph, ending in [v]. Input 0 is the video, input 1 the logo when there is one.
     * {@code assFile} null = no words (the logo then sits in the middle).
     */
    public static String filter(String assFile, String fontsDir, int w, int h, double seconds, boolean logo) {
        return filter(assFile, fontsDir, w, h, seconds, logo, false);
    }

    /** {@code styled}: the words come as drawn pictures (a TitleScreen look) on the last input, their edges already multiplied in. */
    static String filter(String assFile, String fontsDir, int w, int h, double seconds, boolean logo, boolean styled) {
        String out = String.format(Locale.ROOT, "fade=t=in:st=0:d=%.2f:alpha=1,fade=t=out:st=%.2f:d=%.2f:alpha=1",
                FADE_IN_S, Math.max(0, seconds - FADE_OUT_S), FADE_OUT_S);
        StringBuilder b = new StringBuilder(String.format(Locale.ROOT,
                "color=c=black:s=%dx%d:r=30:d=%.3f,format=yuva420p,colorchannelmixer=aa=0.55,%s[veil];[0:v:0][veil]overlay=0:0:eof_action=pass[dim]",
                w, h, seconds, out));
        String at = "dim";
        if (logo) {
            b.append(String.format(Locale.ROOT, ";[1:v]scale=w=%d:h=%d:force_original_aspect_ratio=decrease,format=rgba,%s[logo];"
                            + "[dim][logo]overlay=x=(W-w)/2:y=%d-h/2:eof_action=pass[lit]",
                    Math.round(w * 0.5), Math.round(h * 0.36), out, Math.round(h * (assFile == null && !styled ? 0.5 : LOGO_Y))));
            at = "lit";
        }
        if (styled) {
            b.append(String.format(Locale.ROOT, ";[%d:v]format=gbrap,unpremultiply=inplace=1,scale=%d:%d,format=yuva444p,%s[words];"
                    + "[%s][words]overlay=0:0:eof_action=pass[v]", logo ? 2 : 1, w, h, out, at));
            return b.toString();
        }
        b.append(";[").append(at).append(']');
        if (assFile == null) b.append("null");
        else b.append("subtitles=filename=").append(EditRecipe.filterPath(assFile)).append(":fontsdir=").append(EditRecipe.filterPath(fontsDir));
        return b.append("[v]").toString();
    }
}
