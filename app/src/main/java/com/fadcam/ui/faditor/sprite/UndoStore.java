package com.fadcam.ui.faditor.sprite;

import java.util.ArrayList;
import java.util.List;

/**
 * P061: SpriteLab's undo and redo history as text, so it can be saved beside the project and read back
 * when the sprite project is opened again. Pure Java, tested off the phone.
 *
 * <p>The history is only worth keeping while it still describes the sheet on disk. It is written with
 * the sheet it ends at (its "head"), and read back only when that head is the sheet that was just
 * opened. A sheet changed while the history was away (Joybot, another phone, a hand edit) makes the
 * history discarded rather than offered: an undo that silently reverts someone else's work is worse
 * than no undo.</p>
 *
 * <p>The steps are the editor's own snapshots (one sheet's JSON plus the roll), newest first, exactly
 * as its stacks hold them, so "one press, one step" survives the round trip unchanged.</p>
 */
public final class UndoStore {
    private UndoStore() { }

    /** The most the file may hold. Oldest steps go first, so recent undo always survives. */
    public static final int MAX_CHARS = 6_000_000;

    private static final String MAGIC = "JCUNDO1";

    /** What was read back: both stacks, newest first. */
    public static final class Loaded {
        public final List<String> undo;
        public final List<String> redo;
        Loaded(List<String> undo, List<String> redo) { this.undo = undo; this.redo = redo; }
    }

    /** The sheet part of an editor snapshot: everything before the first NUL (the roll comes after it). */
    public static String headOf(String snapshot) {
        int cut = snapshot.indexOf('\0');
        return cut < 0 ? snapshot : snapshot.substring(0, cut);
    }

    /**
     * The file text for these stacks (newest first), ending at {@code head}. Over {@link #MAX_CHARS} the
     * oldest undo steps are dropped, then the oldest redo steps.
     */
    public static String encode(String head, List<String> undoNewestFirst, List<String> redoNewestFirst) {
        return encode(head, undoNewestFirst, redoNewestFirst, MAX_CHARS);
    }

    /** The same, in no more than about {@code maxChars}. */
    static String encode(String head, List<String> undoNewestFirst, List<String> redoNewestFirst, int maxChars) {
        List<String> u = new ArrayList<>(undoNewestFirst);
        List<String> r = new ArrayList<>(redoNewestFirst);
        long total = head.length();
        for (String s : u) total += s.length();
        for (String s : r) total += s.length();
        while (total > maxChars && !u.isEmpty()) total -= u.remove(u.size() - 1).length();
        while (total > maxChars && !r.isEmpty()) total -= r.remove(r.size() - 1).length();
        StringBuilder sb = new StringBuilder();
        sb.append(MAGIC).append('\n').append(esc(head)).append('\n');
        sb.append(u.size()).append('\n');
        for (String s : u) sb.append(esc(s)).append('\n');
        sb.append(r.size()).append('\n');
        for (String s : r) sb.append(esc(s)).append('\n');
        return sb.toString();
    }

    /**
     * The stacks in {@code text}, or null when the text is damaged or its head is not
     * {@code expectedHead} (the sheet that was just opened). Never throws.
     */
    public static Loaded decode(String text, String expectedHead) {
        return decode(text, expectedHead, s -> s);
    }

    /** The same, where two sheets are one when {@code same} makes the same text of both. */
    static Loaded decode(String text, String expectedHead, java.util.function.UnaryOperator<String> same) {
        if (text == null) return null;
        try {
            String[] lines = text.split("\n", -1);
            int at = 0;
            if (!MAGIC.equals(lines[at++])) return null;
            String head = unesc(lines[at++]);
            if (!head.equals(expectedHead) && !same.apply(head).equals(same.apply(expectedHead))) return null;
            int nu = Integer.parseInt(lines[at++]);
            List<String> u = new ArrayList<>();
            for (int i = 0; i < nu; i++) u.add(unesc(lines[at++]));
            int nr = Integer.parseInt(lines[at++]);
            List<String> r = new ArrayList<>();
            for (int i = 0; i < nr; i++) r.add(unesc(lines[at++]));
            if (at != lines.length - 1 || !lines[at].isEmpty()) return null;   // the last line break proves the last step is whole
            return new Loaded(u, r);
        } catch (RuntimeException e) {
            return null;   // a truncated or hand-edited file: no history, never a crash
        }
    }

    private static String esc(String s) {
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\') b.append("\\\\");
            else if (c == '\n') b.append("\\n");
            else if (c == '\r') b.append("\\r");
            else if (c == '\0') b.append("\\0");
            else b.append(c);
        }
        return b.toString();
    }

    private static String unesc(String s) {
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c != '\\') { b.append(c); continue; }
            char n = s.charAt(++i);
            if (n == 'n') b.append('\n');
            else if (n == 'r') b.append('\r');
            else if (n == '0') b.append('\0');
            else b.append(n);
        }
        return b.toString();
    }
}
