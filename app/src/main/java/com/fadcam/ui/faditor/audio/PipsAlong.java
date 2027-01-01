package com.fadcam.ui.faditor.audio;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ItemOps;
import com.fadcam.ui.faditor.model.ItemOpsBind;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.sound.Seams;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Picture-in-pictures with a sound of their own, when the sound beside them is cut (W1-P014). Somebody filmed while they
 * talk is one more microphone with a picture on it: left whole across a cut it was late from there on, voice and lips.
 *
 * <p>Each one that is heard gets a {@link #sounds stand-in}: a sound with its file, trim, speed and place. The rules that
 * decide about a second microphone ({@link QuietTogether}, {@code StretchCut.together}) then decide about it unchanged:
 * its words keep a gap open, a talk is cut at the same places, music and room noise play on whole.</p>
 *
 * <p>Pure: the clips on the timeline are never changed, only swapped for copies, so {@link Swap#out} is exact.</p>
 */
public final class PipsAlong {

    private final Map<AudioClip, Clip> mine = new LinkedHashMap<>();

    private PipsAlong() {}

    @NonNull public static PipsAlong none() { return new PipsAlong(); }

    /**
     * The ones that are heard and can be cut.
     *
     * @param filmPairs also those that are one recording with a film clip (screen and webcam): they are cut when the film
     *                  is, and stay with it when only a sound over it is
     */
    @NonNull
    public static PipsAlong heard(@NonNull Timeline tl, boolean filmPairs) {
        PipsAlong p = new PipsAlong();
        for (Clip c : tl.getOverlayClips()) {
            if (c.isImageClip() || c.getGeneratedSource() != null || c.isHiddenObject()) continue;
            if (!c.isOverlayAudioEnabled() || c.isAudioMuted() || c.getVolumeLevel() <= 0f) continue;
            if (c.hasLoopExtension()) continue;   // its gaps come round again: no one place to cut
            if (!filmPairs && tl.findLinkedClip(c) != null) continue;
            AudioClip a = new AudioClip(c.getSourceUri(), Math.max(c.getSourceDurationMs(), c.getOutPointMs()));
            a.setInPointMs(c.getInPointMs());
            a.setOutPointMs(c.getOutPointMs());
            a.setSpeed(c.getSpeedMultiplier());
            a.setOffsetMs(c.getOverlayStartMs());
            a.setLayerId("pip:" + c.getLayerId());   // never a sound's lane; the pieces of one stay on one lane
            a.setLocked(c.isLockedObject());
            a.getTranscripts().addAll(c.getTranscripts());
            a.setActiveTranscriptIndex(c.getActiveTranscriptIndex());   // without it, it would count as having no words
            p.mine.put(a, c);
        }
        return p;
    }

    /** The stand-ins, one for each. */
    @NonNull public List<AudioClip> sounds() { return new ArrayList<>(mine.keySet()); }

    /** These sounds and the stand-ins. */
    @NonNull
    public List<AudioClip> among(@NonNull List<AudioClip> sounds) {
        List<AudioClip> out = new ArrayList<>(sounds);
        out.addAll(mine.keySet());
        return out;
    }

    public boolean has(@NonNull AudioClip a) { return mine.containsKey(a); }

    /** The id of the thing on the timeline: the picture-in-picture's own for a stand-in. */
    @NonNull
    public String idOf(@NonNull AudioClip a) {
        Clip c = mine.get(a);
        return c == null ? a.getId() : c.getId();
    }

    /** True while every one is still on the timeline as it was looked at. */
    public boolean stillThere(@NonNull Timeline tl, @NonNull Collection<AudioClip> of) {
        for (AudioClip a : of) {
            Clip c = mine.get(a);
            if (c == null) continue;
            if (!tl.getOverlayClips().contains(c) || c.getOverlayStartMs() != a.getOffsetMs()
                    || c.getInPointMs() != a.getInPointMs() || c.getOutPointMs() != a.getOutPointMs()) return false;
        }
        return true;
    }

    /** The timeline's picture-in-pictures before and after: both ways as often as asked. */
    public static final class Swap {
        private final List<Clip> before, after;
        /** The new pieces: they are where they belong, whatever the layers do. */
        @NonNull public final List<Clip> made;

        private Swap(@NonNull List<Clip> before, @NonNull List<Clip> after, @NonNull List<Clip> made) {
            this.before = before;
            this.after = after;
            this.made = made;
        }

        public void in(@NonNull Timeline tl) { if (!made.isEmpty() || before.size() != after.size()) tl.setOverlayClips(after); }

        public void out(@NonNull Timeline tl) { if (!made.isEmpty() || before.size() != after.size()) tl.setOverlayClips(before); }
    }

    /** Those among {@code with} without these stretches of the timeline (in order, apart), and closed up. */
    @NonNull
    public Swap cut(@NonNull Timeline tl, @NonNull Collection<AudioClip> with, @NonNull List<long[]> spans) {
        List<AudioClip> all = sounds();
        Set<Clip> go = new LinkedHashSet<>();
        // The rest of the same recording closes up with it whatever the layers do.
        for (AudioClip a : with) {
            if (has(a)) for (AudioClip w : Seams.whole(all, a)) go.add(mine.get(w));
            else if (!tl.getAudioClips().contains(a)) {   // the film clip's own stand-in
                Clip webcam = filmedWith(tl, a);
                if (webcam != null) go.add(webcam);
            }
        }
        Map<Clip, List<Clip>> now = new LinkedHashMap<>();
        for (Clip c : go) {
            List<Clip> pieces = without(c, spans);
            if (pieces != null) now.put(c, pieces);
        }
        return swap(tl, now);
    }

    /** How far a webcam may start from its film clip and still be in step with it; further off, somebody put it there. */
    private static final long IN_STEP_MS = 40;

    /**
     * Whether this film clip, cut to these stretches of its recording without the webcam filmed with it, leaves the webcam behind: it
     * was in step, and not only the end goes. Where things follow, closing the edit cuts it along ({@code CutPieces}), but not one that
     * repeats, or whose film repeats before its start.
     */
    public static boolean leftBehind(@NonNull Timeline tl, @NonNull Clip film, @NonNull List<long[]> keep) {
        if (keep.isEmpty() || keep.size() == 1 && keep.get(0)[0] <= film.getInPointMs()) return false;
        int i = tl.getClips().indexOf(film);
        Clip pip = i < 0 ? null : tl.findLinkedClip(film);
        if (pip != null && !"gap".equals(tl.getRippleMode()) && !pip.hasLoopExtension() && film.getLoopBeforeMs() == 0) return false;
        return pip != null && tl.getOverlayClips().contains(pip) && Math.abs(pip.getOverlayStartMs() - tl.getClipStartMs(i)) <= IN_STEP_MS;
    }

    /** The webcam that is one recording with this film clip: silent or heard, it is cut where the film is (STU-cleanwebcam). */
    @Nullable
    private static Clip filmedWith(@NonNull Timeline tl, @NonNull AudioClip standIn) {
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip film = tl.getClip(i);
            if (tl.getClipStartMs(i) != standIn.getOffsetMs() || film.getInPointMs() != standIn.getInPointMs()) continue;
            Clip pip = tl.findLinkedClip(film);
            return pip == null || !tl.getOverlayClips().contains(pip) || pip.hasLoopExtension()
                    || Math.abs(pip.getOverlayStartMs() - standIn.getOffsetMs()) > IN_STEP_MS ? null : pip;
        }
        return null;
    }

    /** {@code pip}, filmed with a film clip, without the stretches taken out of that clip: silent or heard, it is one recording with it. */
    @NonNull
    public static Swap filmed(@NonNull Timeline tl, @NonNull Clip pip, @NonNull List<long[]> spans) {
        List<Clip> pieces = without(pip, spans);
        return swap(tl, pieces == null ? Collections.emptyMap() : Collections.singletonMap(pip, pieces));
    }

    /** The stretch that is missing at a cut comes back, in those that were cut there too. */
    @NonNull
    public Swap back(@NonNull Timeline tl, long atMs, long goneMs) {
        List<AudioClip> all = sounds();
        Map<Clip, List<Clip>> now = new LinkedHashMap<>();
        for (Seams.Seam s : Seams.of(all, null)) {
            if (Math.abs(s.atMs - atMs) > Seams.TOUCH_MS || Math.abs(s.goneMs - goneMs) > Seams.TOUCH_MS) continue;
            Clip l = mine.get(s.left);
            Clip whole = new Clip(l, l.getId());
            whole.setLinkedClipId(l.getLinkedClipId());
            // The left piece kept its curves past the cut, so growing it is enough.
            ItemOps.Window w = ItemOpsBind.of(whole);
            ItemOpsBind.trim(whole, ItemOpsBind.state(whole), new ItemOps.Window(w.startMs, w.inMs, s.right.getInPointMs(),
                    whole.getSpeedMultiplier(), whole.getSourceDurationMs(), false));
            now.put(l, Collections.singletonList(whole));
            for (AudioClip a : Seams.whole(all, s.right)) {
                if (a.getOffsetMs() >= s.atMs) now.put(mine.get(a), Collections.singletonList(moved(mine.get(a), goneMs)));
            }
        }
        return swap(tl, now);
    }

    @NonNull
    private static Swap swap(@NonNull Timeline tl, @NonNull Map<Clip, List<Clip>> now) {
        List<Clip> before = new ArrayList<>(tl.getOverlayClips()), after = new ArrayList<>(), made = new ArrayList<>();
        for (Clip c : before) {
            List<Clip> pieces = now.get(c);
            if (pieces == null) { after.add(c); continue; }
            after.addAll(pieces);
            made.addAll(pieces);
            for (Clip p : pieces) if (!p.getId().equals(c.getId())) tl.carryLinks(c.getId(), p.getId());
        }
        return new Swap(before, after, made);
    }

    /** {@code c} without the stretches, each piece at its new place; null when none begins before its end. */
    @Nullable
    private static List<Clip> without(@NonNull Clip c, @NonNull List<long[]> spans) {
        final long start = c.getOverlayStartMs(), end = endOf(c);
        List<Clip> out = new ArrayList<>();
        Clip rest = new Clip(c, c.getId());   // the first piece keeps the name others know it by (a matte, a group)
        rest.setLinkedClipId(c.getLinkedClipId());
        long gone = 0;
        for (long[] g : spans) {
            if (g[0] >= end) break;
            if (g[1] > start) {
                if (g[0] > rest.getOverlayStartMs()) {
                    Clip right = ItemOpsBind.cut(rest, g[0], newId());
                    if (right != null) {
                        out.add(moved(rest, -gone));
                        rest = right;
                    }
                }
                if (g[1] >= end) { rest = null; break; }
                Clip right = ItemOpsBind.cut(rest, g[1], out.isEmpty() ? c.getId() : newId());
                if (right != null) rest = right;
            }
            gone += g[1] - g[0];
        }
        if (rest != null) {
            if (gone == 0) return null;
            out.add(moved(rest, -gone));
        }
        return out;
    }

    @NonNull private static String newId() { return java.util.UUID.randomUUID().toString(); }

    private static long endOf(@NonNull Clip c) { return ItemOpsBind.of(c).endMs(); }

    /** A copy that much later, its motion with it: a cut takes time out, it does not slide the picture under its motion. */
    @NonNull
    private static Clip moved(@NonNull Clip c, long by) {
        Clip m = new Clip(c, c.getId());
        m.setLinkedClipId(c.getLinkedClipId());
        m.setOverlayStartMs(c.getOverlayStartMs() + by);
        if (m.getOverlayTransform() != null) m.getOverlayTransform().shiftAll(by);
        if (m.getFx() != null && m.getFx().keys != null) m.getFx().keys.shiftAll(by);
        return m;
    }
}
