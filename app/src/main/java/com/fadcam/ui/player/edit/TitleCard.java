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

    /** Letters this tall (px) for the words to start from; {@link WordPicture} shrinks long ones. */
    static float size(int w, int h) { return Math.min(w, h) * 0.13f; }

    /** {the words' middle, the tallest they may be}, px. */
    static int[] place(int h, boolean underLogo) {
        return new int[]{(int) Math.round(h * (underLogo ? 0.76 : 0.5)), (int) Math.round(h * (underLogo ? 0.36 : 0.7))};
    }

    /**
     * The whole picture graph, ending in [v]. Input 0 is the video; then the logo, if any (alone it sits in the middle);
     * then the words, if any, as pictures the video's shape.
     *
     * @param soft the words' see-through edges are already multiplied in (frames straight from Android)
     */
    public static String filter(int w, int h, double seconds, boolean logo, boolean words, boolean soft) {
        String out = String.format(Locale.ROOT, "fade=t=in:st=0:d=%.2f:alpha=1,fade=t=out:st=%.2f:d=%.2f:alpha=1",
                FADE_IN_S, Math.max(0, seconds - FADE_OUT_S), FADE_OUT_S);
        StringBuilder b = new StringBuilder(String.format(Locale.ROOT,
                "color=c=black:s=%dx%d:r=30:d=%.3f,format=yuva420p,colorchannelmixer=aa=0.55,%s[veil];[0:v:0][veil]overlay=0:0:eof_action=pass[dim]",
                w, h, seconds, out));
        String at = "dim";
        if (logo) {
            b.append(String.format(Locale.ROOT, ";[1:v]scale=w=%d:h=%d:force_original_aspect_ratio=decrease,format=rgba,%s[logo];"
                            + "[dim][logo]overlay=x=(W-w)/2:y=%d-h/2:eof_action=pass[lit]",
                    Math.round(w * 0.5), Math.round(h * 0.36), out, Math.round(h * (words ? LOGO_Y : 0.5))));
            at = "lit";
        }
        if (words) b.append(String.format(Locale.ROOT, ";[%d:v]%sscale=%d:%d,format=yuva444p,%s[words];[%s][words]overlay=0:0:eof_action=pass[v]",
                logo ? 2 : 1, soft ? "format=gbrap,unpremultiply=inplace=1," : "format=rgba,", w, h, out, at));
        else b.append(";[").append(at).append("]null[v]");
        return b.toString();
    }
}
