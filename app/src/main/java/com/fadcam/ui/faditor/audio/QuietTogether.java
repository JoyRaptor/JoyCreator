package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cutting the gaps of one sound when others play at the same time (W1-P014f; owner: length changes never desync
 * layers). A second microphone that runs straight across a cut gap would be late by it from there on, so:
 *
 * <ul>
 *   <li>a gap is cut only where every RECORDING playing then is quiet too, so nobody's words go;</li>
 *   <li>those recordings are cut at the same places, so they stay in step.</li>
 * </ul>
 *
 * <p>A BED (music, room tone: it has no gaps of its own) is neither: under a gap it would stop every cut, and cutting it
 * would be heard. It plays on, uncut. A sound that begins or ends inside a gap was put there, so that part stays,
 * whatever it is. A muted sound stops nothing.</p>
 *
 * <p>Pure: times and clips in, pieces out; the editor swaps them as one step.</p>
 */
public final class QuietTogether {

    /** A sound quiet for at least this share of its length has gaps of its own: people talking, not a bed. */
    private static final double RECORDING_QUIET_SHARE = 0.08;
    /** Less than this is not worth a cut (SilenceDetector's own shortest gap). */
    private static final long MIN_GAP_MS = 350;

    /** What the cut does: each sound that is cut with its pieces, the asked-for one first. */
    public static final class Plan {
        public final Map<AudioClip, List<AudioClip>> cuts = new LinkedHashMap<>();
        public int gaps;
        public long savedMs;
        /** The same cuts as stretches of the timeline. */
        @NonNull public List<long[]> spans = Collections.emptyList();
        /** The picture-in-pictures whose stand-ins are among {@link #cuts}. */
        @NonNull public PipsAlong pips = PipsAlong.none();
        /** Gaps left whole because something else is heard there. */
        public int kept;
    }

    private QuietTogether() {}

    /** The sounds (never {@code voice}) that play during one of its gaps: the ones whose own quiet matters. */
    @NonNull
    public static List<AudioClip> across(@NonNull AudioClip voice, @NonNull List<long[]> keep,
                                         @NonNull List<AudioClip> all) {
        List<AudioClip> out = new ArrayList<>();
        List<long[]> gaps = gapsOf(voice, keep);
        for (AudioClip a : all) {
            if (a == voice) continue;
            for (long[] g : gaps) {
                if (a.getOffsetMs() < g[1] && a.getEndOnTimelineMs() > g[0]) { out.add(a); break; }
            }
        }
        return out;
    }

    /**
     * @param keep   the source ranges of {@code voice} that are not quiet
     * @param others for each sound from {@link #across}, its own not-quiet source ranges
     */
    @NonNull
    public static Plan plan(@NonNull AudioClip voice, @NonNull List<long[]> keep,
                            @NonNull Map<AudioClip, List<long[]>> others) {
        Plan p = new Plan();
        List<long[]> asked = gapsOf(voice, keep), gaps = asked;
        List<AudioClip> recordings = new ArrayList<>();
        for (Map.Entry<AudioClip, List<long[]>> e : others.entrySet()) {
            AudioClip a = e.getKey();
            boolean recording = isRecording(a, e.getValue());
            if (recording) recordings.add(a);
            if (a.isMuted()) continue;
            if (recording) {
                for (long[] r : e.getValue()) {
                    gaps = without(gaps, a.sourceToTimelineMs(r[0]), a.sourceToTimelineMs(r[1]));
                }
            } else {
                List<long[]> left = new ArrayList<>();
                for (long[] g : gaps) {
                    boolean across = a.getOffsetMs() <= g[0] && a.getEndOnTimelineMs() >= g[1];
                    if (across) left.add(g);
                    else left.addAll(without(Collections.singletonList(g), a.getOffsetMs(), a.getEndOnTimelineMs()));
                }
                gaps = left;
            }
        }
        List<long[]> cut = new ArrayList<>();
        for (long[] g : gaps) {
            if (g[1] - g[0] < MIN_GAP_MS && !contains(asked, g)) continue;
            cut.add(g);
            p.savedMs += g[1] - g[0];
        }
        p.gaps = cut.size();
        for (long[] g : asked) {
            boolean any = false;
            for (long[] c : cut) any |= c[0] < g[1] && c[1] > g[0];
            if (!any) p.kept++;
        }
        List<AudioClip> pieces = without(voice, cut);
        if (pieces == null || pieces.isEmpty()) {
            p.gaps = 0;
            p.savedMs = 0;
            return p;
        }
        p.cuts.put(voice, pieces);
        p.spans = cut;
        for (AudioClip a : recordings) {
            List<AudioClip> own = without(a, cut);
            if (own != null && !own.isEmpty()) p.cuts.put(a, own);
        }
        return p;
    }

    /** True for people talking: a good share of it is quiet. A bed (music, room tone) has no gaps of its own. */
    public static boolean isRecording(@NonNull AudioClip a, @NonNull List<long[]> keep) {
        long heard = 0, len = a.getOutPointMs() - a.getInPointMs();
        for (long[] r : keep) heard += r[1] - r[0];
        return quietEnough(len, heard);
    }

    /** Enough of a sound this long is quiet for it to be people talking. */
    public static boolean quietEnough(long lenMs, long heardMs) {
        return lenMs > 0 && lenMs - heardMs >= lenMs * RECORDING_QUIET_SHARE;
    }

    /**
     * {@code a} without the cut stretches of the timeline (in order, apart), each piece at its new place: null when no cut
     * touches it, empty when nothing of it is left.
     */
    @Nullable
    public static List<AudioClip> without(@NonNull AudioClip a, @NonNull List<long[]> cut) {
        List<AudioClip> out = new ArrayList<>();
        final long end = a.getEndOnTimelineMs();
        long from = a.getOffsetMs(), gone = 0;
        boolean touched = false;
        for (long[] g : cut) {
            if (g[0] >= end) break;
            if (g[1] > a.getOffsetMs()) {
                touched = true;
                if (g[0] > from) add(out, a, a.timelineToSourceMs(from), a.timelineToSourceMs(g[0]), from - gone);
                from = Math.max(from, g[1]);
            }
            gone += g[1] - g[0];
        }
        if (!touched) return null;
        if (from < end) add(out, a, a.timelineToSourceMs(from), a.getOutPointMs(), from - gone);
        return out;
    }

    private static void add(@NonNull List<AudioClip> out, @NonNull AudioClip a, long in, long end, long atMs) {
        AudioClip piece = AudioSilenceCut.piece(a, in, end, atMs);
        if (piece != null) out.add(piece);
    }

    /** The gaps between the kept ranges, on the timeline. */
    @NonNull
    private static List<long[]> gapsOf(@NonNull AudioClip a, @NonNull List<long[]> keep) {
        List<long[]> out = new ArrayList<>();
        long from = a.getInPointMs();
        for (long[] r : keep) {
            if (r[0] > from) out.add(new long[]{a.sourceToTimelineMs(from), a.sourceToTimelineMs(r[0])});
            from = Math.max(from, r[1]);
        }
        if (from < a.getOutPointMs()) out.add(new long[]{a.sourceToTimelineMs(from), a.getEndOnTimelineMs()});
        return out;
    }

    private static boolean contains(@NonNull List<long[]> spans, @NonNull long[] s) {
        for (long[] x : spans) if (x[0] == s[0] && x[1] == s[1]) return true;
        return false;
    }

    @NonNull
    private static List<long[]> without(@NonNull List<long[]> spans, long from, long to) {
        List<long[]> out = new ArrayList<>();
        for (long[] s : spans) {
            if (to <= s[0] || from >= s[1]) { out.add(s); continue; }
            if (from > s[0]) out.add(new long[]{s[0], from});
            if (to < s[1]) out.add(new long[]{to, s[1]});
        }
        return out;
    }
}
