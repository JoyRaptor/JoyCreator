package com.fadcam.ui.faditor.transcript;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Who says which words. A name belongs to a paragraph, and a paragraph is only a number: this keeps every name (and every
 * chapter) on its own words when paragraphs are parted or joined, and parts them where another person takes over.
 */
public final class PeopleNames {
    private PeopleNames() {}

    /** The names, the chapters and the breaks as they are now, to be put back by Undo. */
    public static final class Kept {
        private final Transcript of;
        private final boolean[] breaks;
        private final Map<Integer, String> names, chapters;

        public Kept(@NonNull Transcript t) {
            of = t;
            breaks = new boolean[t.words.size()];
            for (int i = 0; i < breaks.length; i++) breaks[i] = t.words.get(i).forceLineBreakAfter;
            names = new HashMap<>(t.paragraphSpeakers);
            chapters = new HashMap<>(t.chapterTitles);
        }

        public void putBack() {
            for (int i = 0; i < Math.min(breaks.length, of.words.size()); i++) of.words.get(i).forceLineBreakAfter = breaks[i];
            of.paragraphSpeakers.clear();
            of.paragraphSpeakers.putAll(names);
            of.chapterTitles.clear();
            of.chapterTitles.putAll(chapters);
        }
    }

    /** Whose word each one is; null = nobody said. */
    @NonNull
    public static String[] each(@NonNull Transcript t) {
        TranscriptParagraphs p = TranscriptParagraphs.of(t);
        String[] who = new String[t.words.size()];
        for (int i = 0; i < who.length; i++) {
            String s = t.getParagraphSpeaker(p.paragraphOf(i));
            who[i] = s == null || s.trim().isEmpty() ? null : s.trim();
        }
        return who;
    }

    /** The same for a whole transcript, from its paragraphs alone. */
    @NonNull
    public static List<String> in(@NonNull Transcript t) {
        List<String> out = new ArrayList<>();
        for (String s : new java.util.TreeMap<>(t.paragraphSpeakers).values()) if (s != null && !s.trim().isEmpty() && !out.contains(s.trim())) out.add(s.trim());
        return out;
    }

    /** Everybody who has a name, in the order they first talk. */
    @NonNull
    public static List<String> all(@NonNull String[] each) {
        List<String> out = new ArrayList<>();
        for (String s : each) if (s != null && !out.contains(s)) out.add(s);
        return out;
    }

    /** Parts a paragraph after word {@code i}, or joins it again; the names and chapters stay on their words. */
    public static void toggleBreak(@NonNull Transcript t, int i) {
        String[] who = each(t);
        List<Object[]> chapters = chapters(t);
        t.words.get(i).forceLineBreakAfter = !t.words.get(i).forceLineBreakAfter;
        put(t, who, chapters);
    }

    /** Words {@code from} to {@code to} (both in it) are {@code who}'s; null = nobody's. */
    public static void name(@NonNull Transcript t, int from, int to, @Nullable String who) {
        String[] each = each(t);
        List<Object[]> chapters = chapters(t);
        String w = who == null || who.trim().isEmpty() ? null : who.trim();
        for (int i = Math.max(0, from); i <= Math.min(to, each.length - 1); i++) each[i] = w;
        TranscriptParagraphs p = TranscriptParagraphs.of(t);
        for (int i = 0; i + 1 < each.length; i++) {
            if (!Objects.equals(each[i], each[i + 1]) && p.paragraphOf(i) == p.paragraphOf(i + 1)) t.words.get(i).forceLineBreakAfter = true;
        }
        put(t, each, chapters);
    }

    /** The first word of every chapter and its title. */
    @NonNull
    private static List<Object[]> chapters(@NonNull Transcript t) {
        TranscriptParagraphs p = TranscriptParagraphs.of(t);
        List<Object[]> out = new ArrayList<>();
        for (Map.Entry<Integer, String> e : t.chapterTitles.entrySet()) {
            if (e.getKey() >= 0 && e.getKey() < p.paragraphCount()) out.add(new Object[]{p.paragraphs.get(e.getKey())[0], e.getValue()});
        }
        return out;
    }

    private static void put(@NonNull Transcript t, @NonNull String[] who, @NonNull List<Object[]> chapters) {
        TranscriptParagraphs p = TranscriptParagraphs.of(t);
        t.paragraphSpeakers.clear();
        for (int i = 0; i < p.paragraphCount(); i++) t.setParagraphSpeaker(i, who[p.paragraphs.get(i)[0]]);
        t.chapterTitles.clear();
        for (Object[] c : chapters) {
            int at = p.paragraphOf((Integer) c[0]);
            if (!t.chapterTitles.containsKey(at)) t.setChapterTitle(at, (String) c[1]);
        }
    }
}
