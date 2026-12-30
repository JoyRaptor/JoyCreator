package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * What could go from a talk (W1-P014, pick D2): long gaps, ums, and things said twice, each a stretch of the timeline to
 * look at before anything is cut. A gap counts only where every recording is quiet, so nobody is cut off.
 */
public final class SoundMarks {
    private SoundMarks() {}

    public enum Kind { GAP, UM, TWICE }

    public static final class Mark {
        @NonNull public final Kind kind;
        public final long from, to;

        Mark(@NonNull Kind kind, long from, long to) {
            this.kind = kind;
            this.from = from;
            this.to = to;
        }

        public long lengthMs() { return to - from; }

        /** The same find after the list was made again. */
        boolean same(@NonNull Mark o) { return kind == o.kind && Math.abs(from - o.from) < 40 && Math.abs(to - o.to) < 40; }
    }

    /** A gap shorter than this is a breath, not a gap: 0.8 s of quiet, less the 90 ms the listener keeps on each side. */
    static final long GAP_MS = 620;
    /** Left on each side of a gap that is cut, so the talk still breathes: 150 ms with the listener's own 90. */
    static final long LEFT_MS = 60;
    /** Quiet at an end that is shorter is not worth a cut. */
    private static final long END_MS = 150;

    /**
     * The long gaps between words. The quiet before the first sound and after the last is not one: see {@link #ends}.
     *
     * @param heard for every recording that must be quiet (the voice's own pieces among them), the parts of its source
     *              that were heard; one that is missing is taken as heard all through
     */
    @NonNull
    public static List<Mark> gaps(@NonNull List<AudioClip> all, @NonNull AudioClip voice, @NonNull List<AudioClip> others,
                                  @NonNull Map<AudioClip, List<long[]>> heard) {
        List<Mark> out = new ArrayList<>();
        List<long[]> q = quiet(all, voice, others, heard);
        for (long[] g : q) {
            if (g[2] != 0 || g[1] - g[0] < GAP_MS) continue;
            out.add(new Mark(Kind.GAP, g[0] + LEFT_MS, g[1] - LEFT_MS));
        }
        return out;
    }

    /** The quiet at the start and at the end of the talk, for trimming: at most two stretches. */
    @NonNull
    public static List<long[]> ends(@NonNull List<AudioClip> all, @NonNull AudioClip voice, @NonNull List<AudioClip> others,
                                    @NonNull Map<AudioClip, List<long[]>> heard) {
        List<long[]> out = new ArrayList<>();
        for (long[] g : quiet(all, voice, others, heard)) {
            if (g[2] == 0) continue;
            long from = g[2] == 1 ? g[0] : g[0] + LEFT_MS, to = g[2] == 1 ? g[1] - LEFT_MS : g[1];
            if (to - from > END_MS) out.add(new long[]{from, to});
        }
        return out;
    }

    /** Where nobody is heard while the voice's pieces play: {from, to, 0 = between, 1 = the start, 2 = the end}. */
    @NonNull
    private static List<long[]> quiet(@NonNull List<AudioClip> all, @NonNull AudioClip voice, @NonNull List<AudioClip> others,
                                      @NonNull Map<AudioClip, List<long[]>> heard) {
        List<AudioClip> pieces = new ArrayList<>(Seams.whole(all, voice));
        List<long[]> sound = new ArrayList<>();
        for (AudioClip a : pieces) add(sound, a, heard.get(a));
        for (AudioClip a : others) add(sound, a, heard.get(a));
        sound.sort(Comparator.comparingLong(s -> s[0]));
        long start = pieces.get(0).getOffsetMs(), end = pieces.get(pieces.size() - 1).getEndOnTimelineMs(), at = start;
        List<long[]> out = new ArrayList<>();
        for (long[] s : sound) {
            if (s[1] <= start || s[0] >= end) continue;
            if (s[0] > at) out.add(new long[]{at, s[0], at == start ? 1 : 0});
            at = Math.max(at, s[1]);
        }
        if (at < end && at > start) out.add(new long[]{at, end, 2});
        return out;
    }

    private static void add(@NonNull List<long[]> sound, @NonNull AudioClip a, @Nullable List<long[]> heard) {
        if (heard == null) { sound.add(new long[]{a.getOffsetMs(), a.getEndOnTimelineMs()}); return; }
        for (long[] h : heard) {
            if (h[1] <= a.getInPointMs() || h[0] >= a.getOutPointMs()) continue;
            sound.add(new long[]{SoundWords.at(a, h[0]), SoundWords.at(a, h[1])});
        }
    }

    /** The ums and the things said twice, among the words that still play. */
    @NonNull
    public static List<Mark> words(@NonNull SoundWords in) {
        List<Mark> out = new ArrayList<>();
        for (int i : in.ums) if (in.words.get(i).plays()) out.add(over(in, i, i, Kind.UM));
        List<SoundWords.Word> play = new ArrayList<>();
        for (SoundWords.Word w : in.words) if (w.plays() && !in.ums.contains(w.index)) play.add(w);
        String[] said = new String[play.size()];
        boolean[] ends = new boolean[said.length];
        for (int i = 0; i < said.length; i++) {
            said[i] = SoundWords.norm(play.get(i).text);
            ends[i] = SENTENCE_END.matcher(play.get(i).text).matches();
        }
        for (int i = 0; i < play.size(); i++) {
            int n = twice(play, said, ends, i);
            if (n == 0) continue;
            out.add(over(in, play.get(i).index, play.get(i + n - 1).index, Kind.TWICE));
            i += n - 1;
        }
        out.sort(Comparator.comparingLong(m -> m.from));
        return out;
    }

    private static final java.util.regex.Pattern SENTENCE_END = java.util.regex.Pattern.compile(".*[.!?]\\W*$");

    /** How many words from {@code i} on are said again straight after (the first time goes, the second stays); 0 = none. */
    private static int twice(@NonNull List<SoundWords.Word> w, @NonNull String[] said, @NonNull boolean[] ends, int i) {
        for (int n = 4; n >= 1; n--) {
            if (i + 2 * n > w.size()) continue;
            boolean same = w.get(i + n).from - w.get(i + n - 1).to < 1500;
            for (int k = 0; k < n && same; k++) {
                // A sentence that ends and starts again the same way is meant.
                same = !said[i + k].isEmpty() && said[i + k].equals(said[i + n + k]) && !ends[i + k];
            }
            if (same) return n;
        }
        return 0;
    }

    /** From the first word to the last, a little wider, because the engine hears a word late, and never into the next word. */
    @NonNull
    private static Mark over(@NonNull SoundWords in, int first, int last, @NonNull Kind kind) {
        long from = in.words.get(first).from - 70, to = in.words.get(last).to + 50;
        for (int i = first - 1; i >= 0; i--) if (in.words.get(i).plays()) { from = Math.max(from, Math.min(in.words.get(i).to, in.words.get(first).from)); break; }
        for (int i = last + 1; i < in.words.size(); i++) if (in.words.get(i).plays()) { to = Math.min(to, Math.max(in.words.get(i).from, in.words.get(last).to)); break; }
        return new Mark(kind, Math.max(0, from), to);
    }

    /** The nearest quiet spot to {@code ms} within {@code reachMs}: the edge of a word, or of a heard part. */
    public static long quietEdge(long ms, @NonNull SoundWords words, @Nullable AudioClip piece, @Nullable List<long[]> heard, long reachMs) {
        long best = ms, d = reachMs + 1;
        List<Long> edges = new ArrayList<>();
        for (SoundWords.Word w : words.words) {
            if (w.gone) continue;
            edges.add(w.from - 30);
            edges.add(w.to + 30);
        }
        if (edges.isEmpty() && piece != null && heard != null) {
            for (long[] h : heard) { edges.add(SoundWords.at(piece, h[0])); edges.add(SoundWords.at(piece, h[1])); }
        }
        for (long e : edges) if (Math.abs(e - ms) < d) { d = Math.abs(e - ms); best = e; }
        return Math.max(0, best);
    }
}
