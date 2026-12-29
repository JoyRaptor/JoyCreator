package com.fadcam.joyfolder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Send the board (FLD-d, owner's pick G2): what a Story Board hands to Studio, and the board's search.
 *
 * <p>The pieces go in story order. A note card becomes a named timeline mark at the start of the piece after it
 * (at the end when nothing follows); a note written on a file's card becomes a mark at the start of that piece.
 * A Detect snapshot sends its recording with a mark at the moment (named by the card's note, else Detect's label);
 * snapshots in a row from the same recording share one piece, a mark each. Missing files and snapshots whose
 * recording is gone are left out and counted, so the screen can say what did not go. The board never changes.</p>
 *
 * <p>Plain Java, tested off the phone (tools/joyfolder-tests/StoryBoardSendTests).</p>
 */
public final class StoryBoardSend {

    /**
     * One named mark: {@link #atMs} into the piece at {@link #beforeFile} in {@link Plan#pieces}
     * (== pieces.size(): the end, where the time is ignored).
     */
    public static final class Mark {
        public final int beforeFile;
        public final long atMs;
        public final String text;

        Mark(int beforeFile, String text) {
            this(beforeFile, 0L, text);
        }

        Mark(int beforeFile, long atMs, String text) {
            this.beforeFile = beforeFile;
            this.atMs = Math.max(0L, atMs);
            this.text = text;
        }

        /** The form Studio's start extra carries: "index<tab>ms<tab>words". */
        public String encode() {
            return beforeFile + "\t" + atMs + "\t" + text.replace('\t', ' ');
        }

        /** Reads {@link #encode()} (and the older "index<tab>words"); null for anything else. */
        public static Mark decode(String s) {
            if (s == null) return null;
            String[] p = s.split("\t", 3);
            if (p.length < 2) return null;
            try {
                int at = Integer.parseInt(p[0].trim());
                long ms = 0L;
                String words = p[1];
                if (p.length == 3) {
                    ms = Long.parseLong(p[1].trim());
                    words = p[2];
                }
                words = words.trim();
                return at < 0 || ms < 0 || words.isEmpty() ? null : new Mark(at, ms, words);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /** One piece for Studio: a Joy-folder file ({@link #rel}) or a recording outside it ({@link #uri}). */
    public static final class Piece {
        public final String rel;
        public final String uri;

        private Piece(String rel, String uri) {
            this.rel = rel;
            this.uri = uri;
        }

        public static Piece file(String rel) { return new Piece(rel, null); }

        public static Piece recording(String uri) { return new Piece(null, uri); }

        @Override public String toString() { return rel != null ? rel : uri; }
    }

    /** One of Detect's moments as the board sends it: the recording, where in it, and Detect's label. */
    public static final class Moment {
        public final String recording;
        public final long atMs;
        public final String label;

        public Moment(String recording, long atMs, String label) {
            this.recording = recording;
            this.atMs = atMs;
            this.label = label;
        }
    }

    /** Looks up a snapshot card's moment; null when Detect no longer has it or its recording is gone. */
    public interface Moments {
        Moment find(String snapshotUid);
    }

    public static final class Plan {
        /** The pieces in story order. */
        public final List<Piece> pieces;
        /** The Joy-folder paths among {@link #pieces}, in order (recordings outside the folder are not here). */
        public final List<String> files;
        public final List<Mark> marks;
        /** Cards that could not go: missing files and snapshots whose moment or recording is gone. */
        public final int leftOut;

        Plan(List<Piece> pieces, List<Mark> marks, int leftOut) {
            this.pieces = Collections.unmodifiableList(pieces);
            List<String> files = new ArrayList<>();
            for (Piece p : pieces) if (p.rel != null) files.add(p.rel);
            this.files = Collections.unmodifiableList(files);
            this.marks = Collections.unmodifiableList(marks);
            this.leftOut = leftOut;
        }

        public boolean isEmpty() {
            return pieces.isEmpty();
        }
    }

    /** Longest words a mark keeps (a mark's name is a line on the timeline, not the whole note). */
    public static final int MARK_WORDS = 80;

    private StoryBoardSend() {}

    /** The plan with no way to look up Detect's moments: every snapshot card is left out. */
    public static Plan plan(StoryBoard b) {
        return plan(b, null);
    }

    public static Plan plan(StoryBoard b, Moments moments) {
        List<Piece> pieces = new ArrayList<>();
        List<Mark> marks = new ArrayList<>();
        int leftOut = 0;
        String lastRecording = null;   // the recording the last piece is, when the last card was a snapshot
        for (StoryBoard.Card c : b.cards()) {
            String words = markWords(c.note);
            switch (c.kind) {
                case FILE:
                    lastRecording = null;
                    if (c.missing || c.rel == null) {
                        leftOut++;
                        break;
                    }
                    if (words != null) marks.add(new Mark(pieces.size(), words));
                    pieces.add(Piece.file(c.rel));
                    break;
                case NOTE:
                    lastRecording = null;
                    if (words != null) marks.add(new Mark(pieces.size(), words));
                    break;
                case SNAPSHOT: {
                    Moment m = moments == null || c.snapshot == null ? null : moments.find(c.snapshot);
                    if (m == null || m.recording == null || m.recording.isEmpty()) {
                        leftOut++;
                        break;
                    }
                    if (!m.recording.equals(lastRecording)) {
                        pieces.add(Piece.recording(m.recording));
                        lastRecording = m.recording;
                    }
                    String name = words != null ? words : markWords(label(m.label));
                    if (name != null) marks.add(new Mark(pieces.size() - 1, m.atMs, name));
                    break;
                }
                default:
                    leftOut++;
            }
        }
        return new Plan(pieces, marks, leftOut);
    }

    /** Detect's label as a mark's or card's name: "PERSON" or "person" reads "Person"; null when there is none. */
    public static String label(String detectLabel) {
        if (detectLabel == null) return null;
        String t = detectLabel.trim().replace('_', ' ');
        if (t.isEmpty()) return null;
        t = t.toLowerCase(Locale.ROOT);
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    /** A note's first line, trimmed and cut for a mark's name; null when there is nothing to say. */
    static String markWords(String note) {
        if (note == null) return null;
        String t = note.trim();
        int nl = t.indexOf('\n');
        if (nl >= 0) t = t.substring(0, nl).trim();
        if (t.isEmpty()) return null;
        return t.length() <= MARK_WORDS ? t : StoryBoard.clip(t, MARK_WORDS - 1).trim() + "…";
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
