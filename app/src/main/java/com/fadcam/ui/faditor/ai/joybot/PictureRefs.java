package com.fadcam.ui.faditor.ai.joybot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * BOT4-d: the pictures a picture job is made from, and what to do with its result when the drawing moved on.
 * Pure Java (PictureRefsTest): the Android side ({@link JoybotDrawingRef}) decodes, scales and asks JoyBrush.
 *
 * <ul>
 *   <li>The open drawing goes to the picture service as a {@code data:image/png;base64,} URL, its long side at most
 *   {@link #MAX_SIDE} px (never enlarged).</li>
 *   <li>A picture attached in the chat and the drawing go together, up to as many as the model takes; the attached
 *   picture comes first (it came with the words), so a one-picture model uses it.</li>
 *   <li>A job remembers the drawing's revision when it starts. Its result never replaces anything: it goes on its own
 *   new layer. When the drawing changed meanwhile, the card says the new strokes stay.</li>
 * </ul>
 */
public final class PictureRefs {

    private PictureRefs() {}

    /** The longest side, in px, of a drawing sent as a reference. */
    public static final int MAX_SIDE = 1024;

    /** [w]×[h] fitted so the long side is at most [max], never enlarged, never below 1 px. */
    public static int[] fit(int w, int h, int max) {
        if (w <= 0 || h <= 0) return new int[]{0, 0};
        int longSide = Math.max(w, h);
        if (longSide <= max) return new int[]{w, h};
        double k = (double) max / longSide;
        return new int[]{Math.max(1, (int) Math.round(w * k)), Math.max(1, (int) Math.round(h * k))};
    }

    /** The biggest power-of-two decode step that keeps the long side at or above [max] (cheap first shrink). */
    public static int sampleSize(int w, int h, int max) {
        int longSide = Math.max(w, h);
        int s = 1;
        while (longSide / (s * 2) >= max) s *= 2;
        return s;
    }

    /** "data:image/png;base64,…" for [bytes]. */
    public static String dataUrl(byte[] bytes, String mediaType) {
        return "data:" + mediaType + ";base64," + base64(bytes);
    }

    private static final char[] B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();

    /** Standard Base64 with padding, no line breaks (java.util.Base64 needs Android 8; the app runs from Android 7). */
    static String base64(byte[] in) {
        StringBuilder sb = new StringBuilder((in.length + 2) / 3 * 4);
        int i = 0;
        for (; i + 2 < in.length; i += 3) {
            int n = (in[i] & 0xFF) << 16 | (in[i + 1] & 0xFF) << 8 | (in[i + 2] & 0xFF);
            sb.append(B64[n >>> 18 & 63]).append(B64[n >>> 12 & 63]).append(B64[n >>> 6 & 63]).append(B64[n & 63]);
        }
        int left = in.length - i;
        if (left == 1) {
            int n = (in[i] & 0xFF) << 16;
            sb.append(B64[n >>> 18 & 63]).append(B64[n >>> 12 & 63]).append("==");
        } else if (left == 2) {
            int n = (in[i] & 0xFF) << 16 | (in[i + 1] & 0xFF) << 8;
            sb.append(B64[n >>> 18 & 63]).append(B64[n >>> 12 & 63]).append(B64[n >>> 6 & 63]).append('=');
        }
        return sb.toString();
    }

    /** Which references go: the attached picture first, then the drawing, at most [max]; nulls are skipped. */
    public static List<String> keep(String attached, String drawing, int max) {
        List<String> all = new ArrayList<>(2);
        if (attached != null && !attached.isEmpty()) all.add(attached);
        if (drawing != null && !drawing.isEmpty()) all.add(drawing);
        if (max <= 0) return Collections.emptyList();
        return all.size() <= max ? all : new ArrayList<>(all.subList(0, max));
    }

    /**
     * The plain sentence for references that did not fit, or null when everything went. [max] is what the model takes.
     */
    public static String droppedWords(String attached, String drawing, int max) {
        boolean a = attached != null && !attached.isEmpty();
        boolean d = drawing != null && !drawing.isEmpty();
        int asked = (a ? 1 : 0) + (d ? 1 : 0);
        if (asked == 0 || max >= asked) return null;
        if (max <= 0) {
            return "This picture model can't look at pictures, so it works from your words alone"
                    + (d ? " (the drawing wasn't sent)." : ".");
        }
        return "This picture model looks at one picture, so it uses the one you attached, not the drawing.";
    }

    /** What a finished job may do with the drawing. */
    public enum Place {
        /** Same drawing, nothing changed: it goes on a new layer. */
        SAME,
        /** Same drawing, edited (or reopened) while the job ran: still a new layer; the new strokes stay. */
        CHANGED,
        /** Another drawing is open: not put in (it was made for the first one). */
        OTHER_DRAWING,
        /** JoyBrush isn't open. */
        CLOSED
    }

    /**
     * [start] and [now] are {@code JoybotHands.revision()} readings: "name\nstamp\nstructure" (null = not open). A null
     * [start] means the job didn't start beside a drawing: nothing to place into (CLOSED).
     */
    public static Place decide(String start, String now) {
        if (start == null || now == null) return Place.CLOSED;
        if (!nameOf(start).equals(nameOf(now))) return Place.OTHER_DRAWING;
        return start.equals(now) ? Place.SAME : Place.CHANGED;
    }

    /** The drawing's name: a revision's first line. */
    public static String nameOf(String revision) {
        int nl = revision.indexOf('\n');
        return nl < 0 ? revision : revision.substring(0, nl);
    }

    /** The result card's line about the drawing, read when the picture arrives; null when there is nothing to say. */
    public static String cardWords(Place p, String name) {
        switch (p) {
            case SAME:
                return "Put it in the drawing adds it on its own new layer, ready to move or scale with Select. "
                        + "One Undo takes it out.";
            case CHANGED:
                return "You drew while it was being made. Your new strokes stay as they are: Put it in the drawing "
                        + "adds the picture on its own new layer and replaces nothing.";
            default:
                return null;
        }
    }

    /** What the card says after "Put it in the drawing" for [p] ([name] = the drawing's name). */
    public static String placeWords(Place p, String name) {
        switch (p) {
            case SAME:
                return "It's on its own new layer in the drawing. One Undo takes it out.";
            case CHANGED:
                return "You drew while it was being made. Your new strokes stay as they are; the picture goes on its "
                        + "own new layer on top. One Undo takes it out.";
            case OTHER_DRAWING:
                return "This was made for “" + name + "”, and another drawing is open. Open “" + name
                        + "” again to put it in, or find it in the Library.";
            default:
                return "JoyBrush isn't open. Open “" + name + "” to put it in, or find it in the Library.";
        }
    }
}
