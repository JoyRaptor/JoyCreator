package com.fadcam.ui.faditor.transcript;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * One words list out of two listens: the wording of one engine (Whisper) on the timing of the other (Vosk), with the
 * ums neither wrote down marked for cutting.
 *
 * <p>Speech engines are trained to leave ums out. Whisper drops them without a trace; the small Vosk model leaves
 * nothing, or writes a wrong word ("i'm", "they"). What both leave behind is the sound itself: a short sound alone
 * between two pauses, close to speech, where the engines agree on no word. That is what is looked for here.</p>
 *
 * <p>Cutting a real word is far worse than missing an um, so a sound is only taken when every word Whisper heard around
 * it already has another place to be. "He said, no, I won't", heard as "know" by the other engine, is left alone.</p>
 *
 * <p>Pure, no Android: tested on word lists a phone really wrote (TwoListensTest).</p>
 */
public final class TwoListens {

    /** An um with the air around it, ms. Longer than this is a word or a sentence. */
    static final long UM_MAX_MS = 900;
    static final long UM_MIN_MS = 100;
    /** Speech has to be this close on both sides, else it is some other sound in the film. */
    static final long NEAR_MS = 1500;
    /** Word timings wander this much. */
    static final long SLACK_MS = 80;

    public final List<TranscriptWord> words = new ArrayList<>();
    /** Words marked for cutting. */
    public int marked;

    private TwoListens() {}

    /**
     * @param timing  words whose times are right (Vosk)
     * @param wording words whose spelling is right (Whisper)
     * @param pauses  quiet spans in the same time base, in order; none known = only written ums are marked
     */
    @NonNull
    public static TwoListens merge(@NonNull List<TranscriptWord> timing, @NonNull List<TranscriptWord> wording,
                                   @NonNull List<long[]> pauses) {
        TwoListens out = new TwoListens();
        int n = timing.size(), m = wording.size();
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = n - 1; i >= 0; i--) {
            for (int j = m - 1; j >= 0; j--) {
                lcs[i][j] = same(timing.get(i).text, wording.get(j).text)
                        ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }
        // Between two words the engines agree on lies a stretch where they do not: settle each stretch as a whole.
        TranscriptWord before = null;
        List<TranscriptWord> t = new ArrayList<>(), w = new ArrayList<>();
        int i = 0, j = 0;
        while (i < n || j < m) {
            if (i < n && j < m && same(timing.get(i).text, wording.get(j).text)) {
                TranscriptWord a = timing.get(i++), b = wording.get(j++);
                out.settle(before, t, w, a, pauses);
                t.clear();
                w.clear();
                out.words.add(new TranscriptWord(better(a.text, b.text), a.startMs, a.endMs, false));
                before = a;
            } else if (j >= m || (i < n && lcs[i + 1][j] >= lcs[i][j + 1])) {
                t.add(timing.get(i++));
            } else {
                w.add(wording.get(j++));
            }
        }
        out.settle(before, t, w, null, pauses);
        return out;
    }

    /** The stretch between two agreed words: {@code t} is what one engine heard there, {@code w} what the other did. */
    private void settle(TranscriptWord before, List<TranscriptWord> t, List<TranscriptWord> w, TranscriptWord after,
                        List<long[]> pauses) {
        List<TranscriptWord> add = new ArrayList<>();
        int real = 0, writtenUms = 0;
        for (TranscriptWord x : w) if (isUm(x.text)) writtenUms++; else real++;

        List<long[]> sounds = before == null || after == null ? new ArrayList<>() : loneSounds(before, after, pauses);
        int elsewhere = 0;
        for (TranscriptWord x : t) if (!isUm(x.text) && !isNo(x.text) && on(x, sounds) == null) elsewhere++;
        boolean aNo = false;
        for (TranscriptWord x : t) if (isNo(x.text)) aNo = true;
        // Every real word Whisper heard here must be accounted for by a word that is not on one of the sounds, and
        // nothing may be left over: a passage one engine skipped is not a row of ums.
        boolean clear = !aNo && elsewhere == real;

        if (clear) for (long[] s : sounds) add.add(new TranscriptWord("um", s[0], s[1], true));
        boolean placed = clear && !sounds.isEmpty() && sounds.size() >= writtenUms;
        for (TranscriptWord x : w) {
            // A written um goes where its sound is: Whisper's own times are loose enough to cut half of it.
            if (isUm(x.text)) { if (!placed) add.add(new TranscriptWord(x.text, x.startMs, x.endMs, true)); }
            else add.add(new TranscriptWord(x.text, x.startMs, x.endMs, false));
        }
        for (TranscriptWord x : t) {
            // "So", "like" and "right" only when Whisper heard nothing at all there; else it is the same word misheard.
            boolean um = isUm(x.text) ? writtenUms == 0 : real == 0 && isLikelyFiller(x.text);
            if (um && !(clear && on(x, sounds) != null)) add.add(new TranscriptWord(x.text, x.startMs, x.endMs, true));
        }
        add.sort((a, b) -> Long.compare(a.startMs, b.startMs));
        for (TranscriptWord x : add) if (x.struck) marked++;
        words.addAll(add);
    }

    /** Short sounds with a pause on both sides, between two agreed words. */
    private static List<long[]> loneSounds(TranscriptWord before, TranscriptWord after, List<long[]> pauses) {
        List<long[]> out = new ArrayList<>();
        for (int k = 0; k + 1 < pauses.size(); k++) {
            long s = pauses.get(k)[1], e = pauses.get(k + 1)[0];
            if (e - s < UM_MIN_MS || e - s > UM_MAX_MS) continue;
            if (s < before.endMs - SLACK_MS || e > after.startMs + SLACK_MS) continue;
            if (s - before.endMs > NEAR_MS || after.startMs - e > NEAR_MS) continue;
            out.add(new long[]{s, e});
        }
        return out;
    }

    private static long[] on(TranscriptWord x, List<long[]> sounds) {
        for (long[] s : sounds) if (x.startMs < s[1] && x.endMs > s[0]) return s;
        return null;
    }

    /** Whisper's word, unless the other engine has more of it. */
    private static String better(String timing, String wording) {
        return norm(timing).length() > norm(wording).length() && timing.length() > wording.length() ? timing : wording;
    }

    /** "So," is "so" is "SO"; "boat" is "boats". */
    static boolean same(@NonNull String a, @NonNull String b) {
        String x = norm(a), y = norm(b);
        return x.equals(y) || (x.length() >= 3 && y.length() >= 3 && (x.startsWith(y) || y.startsWith(x)));
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]", "");
    }

    private static boolean isUm(String s) {
        return com.fadcam.ui.faditor.ai.joybot.Fillers.isFiller(s);
    }

    /** The short words whose loss turns a sentence round. */
    private static boolean isNo(String s) {
        String x = norm(s);
        return x.equals("no") || x.equals("not") || x.equals("yes") || x.equals("dont") || x.equals("never");
    }

    private static boolean isLikelyFiller(String s) {
        switch (norm(s)) {
            case "like": case "so": case "basically": case "literally": case "actually":
            case "right": case "okay": case "ok": case "yeah": return true;
            default: return false;
        }
    }
}
