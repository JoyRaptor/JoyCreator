package com.fadcam.ui.faditor.export;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * STU-8i: what an export had to leave out or draw more simply, so the finished screen can say so
 * (it used to log a line and finish as if nothing happened: a film missing a visualiser with no word).
 * Pure Java (no Android), tested off the phone ({@code tools/jvm-harness/run-exportnotes.sh}).
 *
 * <p>The export runs in its own process ({@code ExportService}), so the notes cross to the editor as
 * one String ({@link #write} / {@link #read}) on the completion broadcast, the same way the
 * finishing steps travel ({@link FinishingSteps}). Adds are thread-safe; the same note twice counts
 * once; the order is the order they were first added.</p>
 */
public final class ExportNotes {

    /** What happened to the thing the person made. */
    public enum Kind {
        /** Something of theirs is missing from the film. */
        LEFT_OUT('L'),
        /** It is in the film, but drawn in a simpler way than they set it up. */
        SIMPLER('S'),
        /** A GIF that is in the film, but does not move there. */
        STANDS('G');

        final char code;

        Kind(char code) {
            this.code = code;
        }

        static Kind of(char code) {
            for (Kind k : values()) if (k.code == code) return k;
            return null;
        }
    }

    /** One note: a kind and a short plain-words subject (an object's name, or "Visualiser"). */
    public static final class Note {
        public final Kind kind;
        public final String subject;

        public Note(Kind kind, String subject) {
            this.kind = kind;
            this.subject = subject == null ? "" : subject;
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof Note)) return false;
            Note n = (Note) o;
            return kind == n.kind && subject.equals(n.subject);
        }

        @Override
        public int hashCode() {
            return kind.hashCode() * 31 + subject.hashCode();
        }

        @Override
        public String toString() {
            return kind + ":" + subject;
        }
    }

    /**
     * The notes of the export running in this process. The overlay that draws the frames and the
     * manager that builds the film both add to it; the service clears it when an export starts and
     * reads it when the export finishes (one export runs at a time).
     */
    private static final ExportNotes CURRENT = new ExportNotes();

    public static ExportNotes current() {
        return CURRENT;
    }

    private final Set<Note> notes = new LinkedHashSet<>();

    /** Adds a note. A null kind is ignored; the same note twice counts once. */
    public void add(Kind kind, String subject) {
        if (kind == null) return;
        synchronized (notes) {
            notes.add(new Note(kind, subject));
        }
    }

    /** Where in the film each thing is missing, in film ms: {from, to} by subject. Only this process needs it; it does not travel. */
    private final java.util.Map<String, List<long[]>> missing = new java.util.HashMap<>();

    /** {@link Kind#LEFT_OUT}, and where: the thing's own times in the film (to past any end: to the end), or one moment. */
    public void leftOut(String subject, long fromMs, long toMs) {
        String s = subject == null ? "" : subject;
        synchronized (notes) {
            notes.add(new Note(Kind.LEFT_OUT, s));
            List<long[]> spans = missing.computeIfAbsent(s, k -> new ArrayList<>());
            for (long[] x : spans) {   // asked on every frame
                if (x[0] == fromMs && x[1] == toMs) return;
                if (fromMs != toMs || x[0] > toMs || x[1] < fromMs - 1000) continue;
                x[1] = Math.max(x[1], toMs);   // one moment after the other
                return;
            }
            spans.add(new long[]{fromMs, toMs});
        }
    }

    /**
     * STU-partolddoc: whether a part of the film was made without something it should show; such a part is not kept for the next
     * film. {@code before}: what was missing before any part was begun (found at the start of every export, and told every time).
     * A thing nobody can place counts for every part.
     */
    public boolean leftOutIn(long fromMs, long toMs, java.util.Collection<Note> before) {
        synchronized (notes) {
            for (Note n : notes) {
                if (n.kind != Kind.LEFT_OUT) continue;
                List<long[]> spans = missing.get(n.subject);
                if (spans == null) {
                    if (!before.contains(n)) return true;
                    continue;
                }
                for (long[] x : spans) if (x[0] <= toMs && x[1] >= fromMs) return true;
            }
            return false;
        }
    }

    public void clear() {
        synchronized (notes) {
            notes.clear();
            missing.clear();
        }
    }

    public boolean isEmpty() {
        synchronized (notes) {
            return notes.isEmpty();
        }
    }

    /** The notes in the order they were first added. */
    public List<Note> all() {
        synchronized (notes) {
            return Collections.unmodifiableList(new ArrayList<>(notes));
        }
    }

    /** The subjects of one kind, in order. */
    public List<String> subjects(Kind kind) {
        List<String> out = new ArrayList<>();
        for (Note n : all()) if (n.kind == kind) out.add(n.subject);
        return out;
    }

    /** Merges notes read back from another process into this set. */
    public void addAll(List<Note> more) {
        if (more == null) return;
        for (Note n : more) add(n.kind, n.subject);
    }

    /**
     * Plain-English lines for the export trace and the failure report (the screen builds its own
     * lines from the phone's string resources, so they are in the person's language).
     */
    public List<String> plainLines() {
        List<String> out = new ArrayList<>();
        List<String> left = subjects(Kind.LEFT_OUT);
        List<String> simpler = subjects(Kind.SIMPLER);
        if (!left.isEmpty()) out.add("Left out of this film: " + String.join(", ", left));
        if (!simpler.isEmpty()) out.add("Drawn in a simpler way: " + String.join(", ", simpler));
        List<String> stands = subjects(Kind.STANDS);
        if (!stands.isEmpty()) out.add("Does not move in this film: " + String.join(", ", stands));
        return out;
    }

    // ── One String, for the process boundary ──────────────────────────
    // One note per line: the kind letter, a colon, the subject with backslash, newline and carriage
    // return escaped, so any name (commas, quotes, line breaks, any script) comes back as it went in.

    public String write() {
        StringBuilder sb = new StringBuilder();
        for (Note n : all()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(n.kind.code).append(':');
            for (int i = 0; i < n.subject.length(); i++) {
                char c = n.subject.charAt(i);
                if (c == '\\') sb.append("\\\\");
                else if (c == '\n') sb.append("\\n");
                else if (c == '\r') sb.append("\\r");
                else sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Reads a String made by {@link #write}. Null, empty or damaged lines give nothing (never throws). */
    public static List<Note> read(String s) {
        List<Note> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        Set<Note> seen = new LinkedHashSet<>();
        for (String line : s.split("\n", -1)) {
            if (line.length() < 2 || line.charAt(1) != ':') continue;
            Kind k = Kind.of(line.charAt(0));
            if (k == null) continue;
            StringBuilder sb = new StringBuilder();
            for (int i = 2; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '\\' && i + 1 < line.length()) {
                    char d = line.charAt(++i);
                    sb.append(d == 'n' ? '\n' : d == 'r' ? '\r' : d);
                } else {
                    sb.append(c);
                }
            }
            seen.add(new Note(k, sb.toString()));
        }
        out.addAll(seen);
        return out;
    }

    /** A set read back from a String made by {@link #write}. */
    public static ExportNotes fromString(String s) {
        ExportNotes n = new ExportNotes();
        n.addAll(read(s));
        return n;
    }
}
