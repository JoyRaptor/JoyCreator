package com.fadcam.ui.faditor.sprite;

import java.util.ArrayList;
import java.util.List;

/**
 * The roll being built in SpriteLab, as text, so leaving the room before Save clip does not lose it. It sits beside the
 * sheet's undo history in the project's folder and is not part of the project: a sheet without one opens as before.
 * Pure Java, tested off the phone ({@code run-spritelab-edge.sh}).
 */
public final class DraftRoll {
    /** A file bigger than this is not one of ours. */
    public static final int MAX_BYTES = 1_000_000;
    private static final String MAGIC = "JCROLL1";
    /** As the Hold buttons: 1 to 16 ticks. */
    private static final int MAX_HOLD = 16;

    /** {cell, hold} pairs, as the room keeps them. */
    public final List<int[]> frames;
    /** The frame the playhead was on. */
    public final int current;
    /** "loop", "pingpong" or "once". */
    public final String wrap;
    /** What the roll is called, or null. */
    public final String name;

    private DraftRoll(List<int[]> frames, int current, String wrap, String name) {
        this.frames = frames;
        this.current = current;
        this.wrap = wrap;
        this.name = name;
    }

    /** The file's text, or null when nothing is being built. */
    public static String encode(List<int[]> frames, int current, String wrap, String name) {
        String called = name == null ? "" : name.replace('\n', ' ').replace('\r', ' ');
        if (frames.isEmpty()) return null;
        StringBuilder sb = new StringBuilder(MAGIC).append('\n').append(wrapOf(wrap)).append('\n')
                .append(current).append('\n').append(called).append('\n');
        for (int[] f : frames) sb.append(f[0]).append(':').append(f[1]).append(',');
        return sb.append('\n').toString();
    }

    /**
     * The roll in {@code text} for a sheet of {@code cells} cells: frames on cells the sheet no longer has are left out,
     * and the playhead stays on its frame. Null when the text is damaged or no frame is left. Never throws.
     */
    public static DraftRoll decode(String text, int cells) {
        if (text == null) return null;
        try {
            String[] lines = text.split("\n", -1);
            if (lines.length < 6 || !MAGIC.equals(lines[0])) return null;   // the last line break proves it is whole
            int was = Integer.parseInt(lines[2]);
            List<int[]> frames = new ArrayList<>();
            int current = 0, at = 0;
            for (String part : lines[4].split(",")) {
                if (part.isEmpty()) continue;
                int colon = part.indexOf(':');
                int cell = Integer.parseInt(part.substring(0, colon)), hold = Integer.parseInt(part.substring(colon + 1));
                if (cell >= 0 && cell < cells) {
                    if (at <= was) current = frames.size();
                    frames.add(new int[]{cell, Math.max(1, Math.min(MAX_HOLD, hold))});
                }
                at++;
            }
            if (frames.isEmpty()) return null;
            return new DraftRoll(frames, current, wrapOf(lines[1]), lines[3].isEmpty() ? null : lines[3]);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String wrapOf(String w) { return "pingpong".equals(w) || "once".equals(w) ? w : "loop"; }
}
