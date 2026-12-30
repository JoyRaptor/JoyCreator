package com.fadcam.ui.faditor.sound;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.audio.AudioSilenceCut;
import com.fadcam.ui.faditor.audio.PipsAlong;
import com.fadcam.ui.faditor.audio.QuietTogether;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.SpeedSpan;
import com.fadcam.ui.faditor.model.RippleAnswer;
import com.fadcam.ui.faditor.model.SoundCutRipple;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Taking picked stretches of time out of a recording, and putting one back (W1-P014, picks B4 and C1).
 *
 * <p>The recording closes up. Other recordings that play at the same time are cut at the same places, so two microphones
 * stay together, and so are picture-in-pictures that talk ({@link PipsAlong}); music plays on. Pictures, titles and later sounds come along where there is only sound to be in step
 * with, and stay on their footage over film: the same rule, and the same one-tap other answer, as a gap cut
 * ({@link SoundCutRipple}). A cut leaves a {@link Seams seam}; {@link #back} puts its piece back.</p>
 *
 * <p>One object is one edit: {@link #apply} and {@link #undo} go both ways as often as asked.</p>
 */
public final class StretchCut {

    /** A leftover shorter than this goes with the cut: the export drops anything this short, which left a hole. */
    static final long SLIVER_MS = 60;

    private final Timeline tl;
    private final List<AudioClip> soundsBefore, soundsAfter;
    private final PipsAlong.Swap pips;
    private final RippleAnswer.Times before;
    @NonNull public final RippleAnswer.Outcome layers;
    /** How much shorter the recording is; below 0 = a piece came back. */
    public final long savedMs;
    /** What to select afterwards; null when nothing of the recording is left. */
    @Nullable public final AudioClip next;

    private StretchCut(@NonNull Timeline tl, @NonNull List<AudioClip> soundsAfter, @NonNull PipsAlong.Swap pips, @NonNull Closer closer, long savedMs,
                       @Nullable AudioClip next) {
        this.tl = tl;
        this.soundsBefore = new ArrayList<>(tl.getAudioClips());
        this.soundsAfter = soundsAfter;
        this.pips = pips;
        this.savedMs = savedMs;
        this.next = next;
        this.before = RippleAnswer.capture(tl);
        put(soundsAfter);
        pips.in(tl);
        this.layers = closer.close();
        tl.rebaselineLinkOffsets();
    }

    private interface Closer { @NonNull RippleAnswer.Outcome close(); }

    /** Do it again after {@link #undo}. The first time it is done already. */
    public void apply() {
        put(soundsAfter);
        pips.in(tl);
        RippleAnswer.place(tl, layers.asDone);
    }

    public void undo() {
        put(soundsBefore);
        pips.out(tl);
        RippleAnswer.place(tl, before);
    }

    private void put(@NonNull List<AudioClip> sounds) {
        for (AudioClip a : new ArrayList<>(tl.getAudioClips())) tl.removeAudioClip(a);
        tl.insertAudioClips(0, sounds);
    }

    /**
     * Cut these stretches of the timeline out of {@code voice}'s lane.
     *
     * @param with recordings on other lanes that must stay in step ({@link #together}); any other sound plays on
     * @return null when the stretches hold nothing of that lane
     */
    @Nullable
    public static StretchCut cut(@NonNull Timeline tl, @NonNull AudioClip voice, @NonNull List<long[]> stretches,
                                 @NonNull Collection<AudioClip> with) {
        return cut(tl, voice, stretches, with, PipsAlong.none());
    }

    /** @param pips whose stand-ins are among {@code with} */
    @Nullable
    public static StretchCut cut(@NonNull Timeline tl, @NonNull AudioClip voice, @NonNull List<long[]> stretches,
                                 @NonNull Collection<AudioClip> with, @NonNull PipsAlong pips) {
        List<AudioClip> lane = Seams.lane(tl.getAudioClips(), voice);
        List<long[]> spans = tidy(lane, stretches);
        if (spans.isEmpty()) return null;
        Map<AudioClip, List<AudioClip>> cuts = new LinkedHashMap<>();
        for (AudioClip a : tl.getAudioClips()) {
            if (!lane.contains(a) && !with.contains(a)) continue;
            List<AudioClip> pieces = QuietTogether.without(a, spans);
            if (pieces == null) continue;
            cuts.put(a, pieces);
            for (AudioClip p : pieces) tl.carryLinks(a.getId(), p.getId());
        }
        List<AudioClip> after = new ArrayList<>(), made = new ArrayList<>();
        for (AudioClip a : tl.getAudioClips()) {
            List<AudioClip> pieces = cuts.get(a);
            if (pieces == null) { after.add(a); continue; }
            after.addAll(pieces);
            made.addAll(pieces);
        }
        // The rest of the same recording closes up with it whatever the layers do.
        Map<AudioClip, Long> rest = new LinkedHashMap<>();
        for (AudioClip cut : cuts.keySet()) {
            for (AudioClip a : Seams.whole(tl.getAudioClips(), cut)) {
                if (!cuts.containsKey(a)) rest.put(a, a.getOffsetMs() - goneBefore(spans, a.getOffsetMs()));
            }
        }
        long first = spans.get(0)[0], saved = goneBefore(spans, Long.MAX_VALUE);
        AudioClip next = null;
        for (AudioClip a : after) {
            if (!Seams.sameLane(a, voice)) continue;
            boolean mine = made.contains(a) || rest.containsKey(a);
            long at = made.contains(a) ? a.getOffsetMs() : rest.containsKey(a) ? rest.get(a) : 0;
            if (mine && (next == null || at <= first)) next = a;
        }
        PipsAlong.Swap pictures = pips.cut(tl, with, spans);
        return new StretchCut(tl, after, pictures, () -> SoundCutRipple.closeWithout(tl, spans, made, rest, pictures.made), saved, next);
    }

    /** Put back what is missing at {@code seam}, in every recording that was cut there with it. */
    @NonNull
    public static StretchCut back(@NonNull Timeline tl, @NonNull Seams.Seam seam) {
        List<AudioClip> all = new ArrayList<>(tl.getAudioClips()), made = new ArrayList<>();
        Map<AudioClip, Long> rest = new LinkedHashMap<>();
        AudioClip next = null;
        for (Seams.Seam s : Seams.of(tl.getAudioClips(), null)) {
            boolean asked = s.left == seam.left && s.right == seam.right;
            if (!asked && (Seams.sameLane(s.left, seam.left) || Math.abs(s.atMs - seam.atMs) > Seams.TOUCH_MS
                    || Math.abs(s.goneMs - seam.goneMs) > Seams.TOUCH_MS)) continue;
            for (AudioClip a : Seams.whole(tl.getAudioClips(), s.right)) {
                if (a != s.right && a.getOffsetMs() > s.atMs) rest.put(a, a.getOffsetMs() + seam.goneMs);
            }
            AudioClip whole = joined(s);
            int at = all.indexOf(s.left);
            all.set(at, whole);
            made.add(whole);
            tl.carryLinks(s.left.getId(), whole.getId());
            if (same(s.left, s.right)) all.remove(s.right);
            else {
                AudioClip r = AudioSilenceCut.piece(s.right, s.right.getInPointMs(), s.right.getOutPointMs(),
                        s.atMs + seam.goneMs);
                all.set(all.indexOf(s.right), Objects.requireNonNull(r));
                made.add(r);
                tl.carryLinks(s.right.getId(), r.getId());
            }
            if (asked) next = whole;
        }
        PipsAlong.Swap pictures = PipsAlong.heard(tl, false).back(tl, seam.atMs, seam.goneMs);
        return new StretchCut(tl, all, pictures, () -> SoundCutRipple.closeOpened(tl, seam.atMs, seam.goneMs, made, rest, pictures.made),
                -seam.goneMs, next);
    }

    /** The left piece grown over the missing stretch; over the right piece too when the two are set the same. */
    @NonNull
    private static AudioClip joined(@NonNull Seams.Seam s) {
        AudioClip a = new AudioClip(s.left);
        a.setInPointMs(s.left.getInPointMs());
        a.setOutPointMs(same(s.left, s.right) ? s.right.getOutPointMs() : s.right.getInPointMs());
        a.setOffsetMs(s.left.getOffsetMs());
        if (same(s.left, s.right)) {
            long front = SpeedSpan.editorRound(s.left.getSpeed(), s.right.getInPointMs() - s.left.getInPointMs());
            if (s.right.hasVolumeKeyframes()) {
                if (!s.left.hasVolumeKeyframes()) a.addOrUpdateVolumeKeyframe(s.left.getTrimmedDurationMs(), 1f);
                for (AudioClip.VolumeKeyframe k : s.right.getVolumeKeyframes()) a.addOrUpdateVolumeKeyframe(front + k.timeMs, k.volume);
            } else if (s.left.hasVolumeKeyframes()) a.addOrUpdateVolumeKeyframe(front, 1f);
            // The pieces share their words. In a project from before they did, a word struck in the right piece stays struck.
            for (int t = 0; t < a.getTranscripts().size(); t++) {
                NamedTranscript r = s.right.getTranscripts().get(t);
                if (r == a.getTranscripts().get(t) || r.transcript == a.getTranscripts().get(t).transcript) continue;
                a.getTranscripts().set(t, a.getTranscripts().get(t).copy());   // the left piece's own stay as they are, for Undo
                List<TranscriptWord> to = a.getTranscripts().get(t).transcript.words, from = r.transcript.words;
                for (int i = 0; i < to.size(); i++) {
                    if (from.get(i).startMs >= s.right.getInPointMs()) to.get(i).struck = from.get(i).struck;
                }
            }
            List<long[]> gone = new ArrayList<>();
            for (long[] g : s.left.getRemovedSpans()) if (g[0] < s.right.getInPointMs()) gone.add(g.clone());
            for (long[] g : s.right.getRemovedSpans()) if (g[0] >= s.right.getInPointMs()) gone.add(g.clone());
            a.setRemovedSpans(gone);
        }
        return a;
    }

    /** True when one clip can stand for both: nothing about the sound differs, and no curve but volume is drawn on it. */
    private static boolean same(@NonNull AudioClip l, @NonNull AudioClip r) {
        return Objects.equals(l.getSourceUri(), r.getSourceUri()) && l.getVolumeLevel() == r.getVolumeLevel()
                && l.isMuted() == r.isMuted() && l.isFreeOfFilm() == r.isFreeOfFilm() && l.getPan() == r.getPan() && l.getChannelMode() == r.getChannelMode()
                && l.isVoiceFxEnabled() == r.isVoiceFxEnabled() && Objects.equals(l.getBakeKind(), r.getBakeKind())
                && !l.hasPanKeys() && !r.hasPanKeys() && l.isCaptionsEnabled() == r.isCaptionsEnabled()
                && sameCards(l.getAudioFx(), r.getAudioFx()) && sameWords(l, r);
    }

    private static boolean sameCards(@Nullable AudioFxStack a, @Nullable AudioFxStack b) {
        if (a == null || a.isEmpty()) return b == null || b.isEmpty();
        return b != null && !a.hasKeys() && !b.hasKeys() && a.cards().equals(b.cards());
    }

    private static boolean sameWords(@NonNull AudioClip a, @NonNull AudioClip b) {
        if (a.getTranscripts().size() != b.getTranscripts().size()) return false;
        for (int t = 0; t < a.getTranscripts().size(); t++) {
            if (a.getTranscripts().get(t).transcript == b.getTranscripts().get(t).transcript) continue;
            List<TranscriptWord> x = a.getTranscripts().get(t).transcript.words, y = b.getTranscripts().get(t).transcript.words;
            if (x.size() != y.size()) return false;
            for (int i = 0; i < x.size(); i++) if (!x.get(i).text.equals(y.get(i).text) || x.get(i).startMs != y.get(i).startMs) return false;
        }
        return true;
    }

    /**
     * The recordings on other lanes that play during the stretches and must be cut with them. {@code quiet} tells how much
     * of a sound's source was heard ({@code null} = not listened to). Words on it, or a share of quiet, make a recording;
     * a talk whose gaps were cut has little quiet left, so what its seams took out counts too.
     */
    @NonNull
    public static List<AudioClip> together(@NonNull List<AudioClip> all, @NonNull AudioClip voice,
                                           @NonNull List<long[]> stretches, @NonNull Map<AudioClip, List<long[]>> quiet) {
        List<AudioClip> out = new ArrayList<>();
        for (AudioClip a : across(all, voice, stretches)) {
            if (a.hasTranscript()) { out.add(a); continue; }
            long len = 0, heard = 0;
            List<AudioClip> whole = Seams.whole(all, a);
            for (int i = 0; i < whole.size(); i++) {
                AudioClip p = whole.get(i);
                List<long[]> k = quiet.get(p);
                len += p.getOutPointMs() - p.getInPointMs();
                if (k == null) heard += p.getOutPointMs() - p.getInPointMs();
                else for (long[] r : k) heard += r[1] - r[0];
                if (i > 0) len += Math.max(0, p.getInPointMs() - whole.get(i - 1).getOutPointMs());
            }
            if (QuietTogether.quietEnough(len, heard)) out.add(a);
        }
        return out;
    }

    /** The sounds on other lanes that play during any of the stretches. */
    @NonNull
    public static List<AudioClip> across(@NonNull List<AudioClip> all, @NonNull AudioClip voice, @NonNull List<long[]> stretches) {
        List<AudioClip> out = new ArrayList<>();
        for (AudioClip a : all) {
            if (Seams.sameLane(a, voice)) continue;
            for (long[] s : stretches) {
                if (a.getOffsetMs() < s[1] && a.getEndOnTimelineMs() > s[0]) { out.add(a); break; }
            }
        }
        return out;
    }

    /** In order, joined where they meet, inside the lane's sound, and no sliver of a piece left beside one. */
    @NonNull
    private static List<long[]> tidy(@NonNull List<AudioClip> lane, @NonNull List<long[]> stretches) {
        List<long[]> in = new ArrayList<>();
        for (long[] s : stretches) {
            long from = Long.MAX_VALUE, to = Long.MIN_VALUE;
            for (AudioClip a : lane) {
                long b = Math.max(s[0], a.getOffsetMs()), e = Math.min(s[1], a.getEndOnTimelineMs());
                if (e <= b) continue;
                if (b - a.getOffsetMs() < SLIVER_MS) b = a.getOffsetMs();
                if (a.getEndOnTimelineMs() - e < SLIVER_MS) e = a.getEndOnTimelineMs();
                from = Math.min(from, b);
                to = Math.max(to, e);
            }
            if (to > from) in.add(new long[]{from, to});
        }
        in.sort(Comparator.comparingLong(s -> s[0]));
        List<long[]> out = new ArrayList<>();
        for (long[] s : in) {
            long[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && s[0] - last[1] < SLIVER_MS) last[1] = Math.max(last[1], s[1]);
            else out.add(s);
        }
        return out.isEmpty() ? Collections.emptyList() : out;
    }

    private static long goneBefore(@NonNull List<long[]> spans, long t) {
        long gone = 0;
        for (long[] s : spans) if (s[1] <= t) gone += s[1] - s[0];
        return gone;
    }
}
