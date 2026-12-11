package com.fadcam.joyfolder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Send the board (FLD-d, owner's pick G2): what a Story Board hands to Studio, and the board's search.
 *
 * <p>The files go in story order. A note card becomes a named timeline mark at the start of the piece after it
 * (at the end when nothing follows); a note written on a file's card becomes a mark at the start of that piece.
 * Missing files, Detect snapshots (their own pass) and empty notes are left out and counted, so the screen can say
 * what did not go. The board itself never changes.</p>
 *
 * <p>Plain Java, tested off the phone (tools/joyfolder-tests/StoryBoardSendTests).</p>
 */
public final class StoryBoardSend {

    /** One named mark: before the file at {@link #beforeFile} in {@link Plan#files} (== files.size(): the end). */
    public static final class Mark {
        public final int beforeFile;
        public final String text;

        Mark(int beforeFile, String text) {
            this.beforeFile = beforeFile;
            this.text = text;
        }

        /** The form Studio's start extra carries: "index&lt;tab&gt;words". */
        public String encode() {
            return beforeFile + "\t" + text.replace('\t', ' ');
        }

        /** Reads {@link #encode()}; null for anything else. */
        public static Mark decode(String s) {
            if (s == null) return null;
            int tab = s.indexOf('\t');
            if (tab <= 0) return null;
            try {
                int at = Integer.parseInt(s.substring(0, tab));
                String words = s.substring(tab + 1).trim();
                return at < 0 || words.isEmpty() ? null : new Mark(at, words);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    public static final class Plan {
        /** Joy-folder paths in story order. */
        public final List<String> files;
        public final List<Mark> marks;
        /** Cards that could not go: missing files and Detect snapshots. */
        public final int leftOut;

        Plan(List<String> files, List<Mark> marks, int leftOut) {
            this.files = Collections.unmodifiableList(files);
            this.marks = Collections.unmodifiableList(marks);
            this.leftOut = leftOut;
        }

        public boolean isEmpty() {
            return files.isEmpty();
        }
    }

    /** Longest words a mark keeps (a mark's name is a line on the timeline, not the whole note). */
    public static final int MARK_WORDS = 80;

    private StoryBoardSend() {}

    public static Plan plan(StoryBoard b) {
        List<String> files = new ArrayList<>();
        List<Mark> marks = new ArrayList<>();
        int leftOut = 0;
        for (StoryBoard.Card c : b.cards()) {
            String words = markWords(c.note);
            switch (c.kind) {
                case FILE:
                    if (c.missing || c.rel == null) {
                        leftOut++;
                        break;
                    }
                    if (words != null) marks.add(new Mark(files.size(), words));
                    files.add(c.rel);
                    break;
                case NOTE:
                    if (words != null) marks.add(new Mark(files.size(), words));
                    break;
                default:
                    leftOut++;
            }
        }
        return new Plan(files, marks, leftOut);
    }

    /** A note's first line, trimmed and cut for a mark's name; null when there is nothing to say. */
    static String markWords(String note) {
        if (note == null) return null;
        String t = note.trim();
        int nl = t.indexOf('\n');
        if (nl >= 0) t = t.substring(0, nl).trim();
        if (t.isEmpty()) return null;
        return t.length() <= MARK_WORDS ? t : t.substring(0, MARK_WORDS - 1).trim() + "…";
    }

    /**
     * Whether a card answers the board's search: every word of {@code query} is in the card's shown name, one of its
     * tags (with or without "#") or its note, case ignored. An empty query matches everything.
     */
    public static boolean matches(StoryBoard.Card c, String shownName, String query) {
        if (query == null || query.trim().isEmpty()) return true;
        StringBuilder hay = new StringBuilder();
        if (shownName != null) hay.append(shownName).append('\n');
        if (c.note != null) hay.append(c.note).append('\n');
        for (String t : c.tags) hay.append('#').append(t).append('\n');
        String h = hay.toString().toLowerCase(Locale.ROOT);
        for (String w : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (!h.contains(w)) return false;
        }
        return true;
    }

    /** Whether a card carries {@code tag} (null: every card). */
    public static boolean hasTag(StoryBoard.Card c, String tag) {
        if (tag == null) return true;
        for (String t : c.tags) if (t.equalsIgnoreCase(tag)) return true;
        return false;
    }
}
