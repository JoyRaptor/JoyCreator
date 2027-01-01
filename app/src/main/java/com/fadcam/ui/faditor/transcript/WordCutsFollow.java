package com.fadcam.ui.faditor.transcript;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.undo.EditAction;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A struck word is out of the film. Slid, centred or emptied it takes its cut along, and the one Undo step brings word and cut back
 * together (STU-wordedit: the cut stayed where the word had been, and as no word's it was then kept for good).
 *
 * <p>Only the cuts of words that changed are touched. A silence cut with Clean stays; where it ran into the word's own cut the two had
 * become one, and it keeps what was not the word's. A word that is not struck, or is struck and was still heard, makes no cut by this.</p>
 */
public final class WordCutsFollow implements EditAction {
    /** One clip or sound that says these words: the halves of a split recording share them. */
    private static final class Owner {
        final String id;
        final List<long[]> before, after;

        Owner(@NonNull String id, @NonNull List<long[]> before, @NonNull List<long[]> after) {
            this.id = id;
            this.before = copy(before);
            this.after = copy(after);
        }
    }

    @NonNull private final EditAction words;
    @NonNull private final Timeline timeline;
    @NonNull private final List<Owner> owners;

    private WordCutsFollow(@NonNull EditAction words, @NonNull Timeline timeline, @NonNull List<Owner> owners) {
        this.words = words;
        this.timeline = timeline;
        this.owners = owners;
    }

    /** The words as they were when they started at these times: what {@link #edited} asks for after a slide. */
    @NonNull
    public static List<TranscriptWord> at(@NonNull Transcript t, @NonNull long[] before) {
        List<TranscriptWord> was = new ArrayList<>();
        for (int i = 0; i < t.words.size(); i++) {
            TranscriptWord w = t.words.get(i);
            long start = i < before.length ? before[i] : w.startMs;
            was.add(new TranscriptWord(w.text, start, start + w.endMs - w.startMs, w.struck));
        }
        return was;
    }

    /** The step for words that were changed just now: {@code did} puts the words back, and {@code was} is what they were. The cuts follow at once. */
    @NonNull
    public static EditAction edited(@NonNull EditAction did, @NonNull Transcript t, @NonNull List<TranscriptWord> was, @NonNull Timeline tl) {
        List<Owner> owners = new ArrayList<>();
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            if (!says(c.getTranscripts(), t)) continue;
            List<long[]> now = of(was, t.words, c.getInPointMs(), c.getOutPointMs(), c.getRemovedSpans());
            if (now != null) owners.add(new Owner(c.getId(), c.getRemovedSpans(), now));
        }
        for (AudioClip a : tl.getAudioClips()) {
            if (!says(a.getTranscripts(), t)) continue;
            List<long[]> now = of(was, t.words, a.getInPointMs(), a.getOutPointMs(), a.getRemovedSpans());
            if (now != null) owners.add(new Owner(a.getId(), a.getRemovedSpans(), now));
        }
        if (owners.isEmpty()) return did;
        WordCutsFollow step = new WordCutsFollow(did, tl, owners);
        step.put(false);
        return step;
    }

    /** For Joybot, whose Undo is the whole project: the cuts follow words that were changed just now, with no step of their own. */
    public static void follow(@NonNull Transcript t, @NonNull List<TranscriptWord> was, @NonNull Timeline tl) {
        edited(new EditAction() {
            @Override public void execute() { }
            @Override public void undo() { }
            @NonNull @Override public String getDescription() { return ""; }
        }, t, was, tl);
    }

    private static boolean says(@NonNull List<NamedTranscript> of, @NonNull Transcript t) {
        for (NamedTranscript n : of) if (n.transcript == t) return true;
        return false;
    }

    /**
     * The cuts of a clip that plays {@code inMs} to {@code outMs}, after its words went from {@code was} to {@code is}; null when none of
     * them changes. Pure.
     */
    static List<long[]> of(@NonNull List<TranscriptWord> was, @NonNull List<TranscriptWord> is, long inMs, long outMs, @NonNull List<long[]> now) {
        boolean slid = was.size() == is.size();
        List<TranscriptWord> left = new ArrayList<>(is);   // those no old word is the same as
        List<long[]> gone = new ArrayList<>(), stay = new ArrayList<>(), fresh = new ArrayList<>();
        for (int i = 0; i < was.size(); i++) {
            TranscriptWord w = was.get(i);
            int same = slid ? (same(w, is.get(i)) ? i : -1) : find(left, w);
            if (same >= 0 && !slid) left.remove(same);
            long[] s = w.struck ? WordCuts.span(w, inMs, outMs) : null;
            boolean cut = s != null && isCut(w, now);
            if (same >= 0) { if (cut) stay.add(s); continue; }
            if (cut) gone.add(s);
            if (slid && is.get(i).struck && (cut || s == null && w.struck)) add(fresh, is.get(i), inMs, outMs);
        }
        if (gone.isEmpty() && fresh.isEmpty()) return null;
        if (!slid) for (TranscriptWord w : left) if (w.struck) add(fresh, w, inMs, outMs);
        List<long[]> mine = new ArrayList<>(gone), out = copy(now);
        mine.addAll(stay);
        for (long[] run : WordCuts.joined(mine)) {
            if (!holds(run, gone)) continue;               // a run none of whose words changed is left as it is
            out = without(out, run);
            for (long[] s : stay) if (s[0] >= run[0] && s[1] <= run[1]) fresh.add(s);
        }
        for (long[] s : stay) if (!fresh.contains(s)) fresh.add(s);
        for (long[] run : WordCuts.joined(fresh)) if (!isIn(run, out)) out.add(run);   // one that came near another is one cut with it
        return merged(out);
    }

    private static boolean same(@NonNull TranscriptWord a, @NonNull TranscriptWord b) {
        return a.startMs == b.startMs && a.endMs == b.endMs && a.struck == b.struck;
    }

    private static int find(@NonNull List<TranscriptWord> in, @NonNull TranscriptWord w) {
        for (int i = 0; i < in.size(); i++) if (same(in.get(i), w)) return i;
        return -1;
    }

    private static void add(@NonNull List<long[]> to, @NonNull TranscriptWord w, long inMs, long outMs) {
        long[] s = WordCuts.span(w, inMs, outMs);
        if (s != null) to.add(s);
    }

    private static boolean isIn(@NonNull long[] s, @NonNull List<long[]> now) {
        for (long[] c : now) if (c[0] <= s[0] && c[1] >= s[1]) return true;
        return false;
    }

    private static boolean holds(@NonNull long[] run, @NonNull List<long[]> any) {
        for (long[] s : any) if (s[0] >= run[0] && s[1] <= run[1]) return true;
        return false;
    }

    private static boolean isCut(@NonNull TranscriptWord w, @NonNull List<long[]> now) {
        return isIn(new long[]{w.startMs, w.endMs}, now);
    }

    private static List<long[]> without(@NonNull List<long[]> from, @NonNull long[] s) {
        List<long[]> out = new ArrayList<>();
        for (long[] c : from) {
            if (c[1] <= s[0] || c[0] >= s[1]) { out.add(c); continue; }
            if (c[0] < s[0]) out.add(new long[]{c[0], s[0]});
            if (c[1] > s[1]) out.add(new long[]{s[1], c[1]});
        }
        return out;
    }

    private static List<long[]> merged(@NonNull List<long[]> of) {
        Collections.sort(of, (a, b) -> Long.compare(a[0], b[0]));
        List<long[]> out = new ArrayList<>();
        for (long[] s : of) {
            long[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && s[0] <= last[1]) last[1] = Math.max(last[1], s[1]);
            else out.add(s.clone());
        }
        return out;
    }

    private static List<long[]> copy(@NonNull List<long[]> of) {
        List<long[]> out = new ArrayList<>();
        for (long[] s : of) out.add(s.clone());
        return out;
    }

    private void put(boolean back) {
        for (Owner o : owners) {
            List<long[]> cuts = back ? o.before : o.after;
            for (int i = 0; i < timeline.getClipCount(); i++) if (timeline.getClip(i).getId().equals(o.id)) timeline.getClip(i).setRemovedSpans(copy(cuts));
            for (AudioClip a : timeline.getAudioClips()) if (a.getId().equals(o.id)) a.setRemovedSpans(copy(cuts));
        }
    }

    @Override public void execute() { words.execute(); put(false); }
    @Override public void undo() { words.undo(); put(true); }
    @NonNull @Override public String getDescription() { return words.getDescription(); }
}