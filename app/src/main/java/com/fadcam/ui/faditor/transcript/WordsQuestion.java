package com.fadcam.ui.faditor.transcript;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.undo.UndoManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * "3 words here are cut out of the film, but not struck out.", with Put back and Keep the cut; and the other way round. Projects of
 * older versions can hold both ({@link WordsApart}). Asked once for each clip or sound in each opening of the project, when its words
 * are open and nothing plays; the words meant are marked on the page while the line stands. Nothing changes without a tap, and a tap
 * is one Undo step.
 */
public final class WordsQuestion {
    /** The page has slid in and knows by then whether it shows a sound's own words. */
    private static final long SETTLED_MS = 700, LOOK_MS = 150;

    private final Activity screen;
    private final TranscriptPanelView page;
    private final Supplier<FaditorProject> project;
    private final Supplier<String> whose;
    private final BooleanSupplier plays;
    private final UndoManager undo;
    private final Runnable changed;
    private final Set<String> asked = new HashSet<>();
    private final Runnable look = this::look, watch = this::watch;

    @Nullable private Transcript shown;
    @Nullable private ViewGroup line;

    /**
     * @param whose   the clip or sound whose words the page shows
     * @param changed brings the editor in line after an answer, and saves
     */
    public WordsQuestion(@NonNull Activity screen, @NonNull TranscriptPanelView page, @NonNull Supplier<FaditorProject> project,
                         @NonNull Supplier<String> whose, @NonNull BooleanSupplier plays, @NonNull UndoManager undo, @NonNull Runnable changed) {
        this.screen = screen;
        this.page = page;
        this.project = project;
        this.whose = whose;
        this.plays = plays;
        this.undo = undo;
        this.changed = changed;
    }

    /** Words came on the page. */
    void opened() {
        page.removeCallbacks(look);
        page.postDelayed(look, SETTLED_MS);
    }

    /** The cuts of a clip or sound and the part of its recording it plays. */
    private static final class Owner {
        final long in, out;
        final List<long[]> cuts;

        Owner(long in, long out, List<long[]> cuts) {
            this.in = in;
            this.out = out;
            this.cuts = cuts;
        }
    }

    /** The one that says these words, or null when it is gone or says others now. */
    @Nullable
    private Owner owner(@Nullable String id, @Nullable Transcript t) {
        FaditorProject p = project.get();
        if (p == null || id == null || t == null) return null;
        for (Clip c : p.getTimeline().getClips()) if (c.getId().equals(id)) return c.getTranscript() != t ? null : new Owner(c.getInPointMs(), c.getOutPointMs(), c.getRemovedSpans());
        for (AudioClip c : p.getTimeline().getAudioClips()) if (c.getId().equals(id)) return c.getTranscript() != t ? null : new Owner(c.getInPointMs(), c.getOutPointMs(), c.getRemovedSpans());
        return null;
    }

    private void look() {
        final Transcript t = page.getTranscript();
        final String id = whose.get();
        final FaditorProject p = project.get();
        if (screen.isFinishing() || screen.isDestroyed() || !page.isShown() || p == null) return;
        Owner o = owner(id, t);
        // A sound's own page strikes out what is cut already, and a tap there brings it back.
        if (o == null || page.inSoundMode() || asked.contains(p.getId() + id)) return;
        final List<Integer> lost = WordsApart.cutNotStruck(t, o.in, o.out, o.cuts);
        final List<Integer> heard = lost.isEmpty() ? WordsApart.struckNotCut(t, o.in, o.out, o.cuts) : Collections.emptyList();
        if (lost.isEmpty() && heard.isEmpty()) return;
        if (plays.getAsBoolean() || JoyBanner.showing() != null) { opened(); return; }   // another message first, and never while the film runs
        asked.add(p.getId() + id);

        final boolean cut = !lost.isEmpty();
        final int n = cut ? lost.size() : heard.size();
        final String yes = cut ? screen.getString(R.string.studio_words_put_back) : screen.getResources().getQuantityString(R.plurals.studio_words_cut_them, n);
        final String no = cut ? screen.getString(R.string.studio_words_keep_cut) : screen.getResources().getQuantityString(R.plurals.studio_words_bring_back, n);
        JoyToast.makeText(screen, screen.getResources().getQuantityString(cut ? R.plurals.studio_words_lost : R.plurals.studio_words_heard, n, n), JoyToast.LENGTH_LONG)
                .kind(JoyBanner.Kind.WORDS)
                .action(yes, () -> answer(id, t, cut, true, yes))
                .action2(no, () -> answer(id, t, cut, false, no))
                .show();
        shown = t;
        line = JoyBanner.showing();
        page.setAsked(cut ? lost : heard);
        page.removeCallbacks(watch);
        page.postDelayed(watch, LOOK_MS);
    }

    /** The mark goes with the line, and the line with the page. */
    private void watch() {
        ViewGroup now = JoyBanner.showing();
        if (now != null && now == line && page.isShown() && page.getTranscript() == shown) {
            page.postDelayed(watch, LOOK_MS);
            return;
        }
        if (now != null && now == line) JoyBanner.cancelShowing();
        line = null;
        shown = null;
        page.setAsked(Collections.emptyList());
    }

    /**
     * What is apart now is settled: not what was when the line came, should an Undo have come in between.
     *
     * @param cut  they are cut and not struck (else struck and heard)
     * @param film the film is changed to match the page (else the page to match the film)
     */
    private void answer(String id, Transcript t, boolean cut, boolean film, String step) {
        Owner o = owner(id, t);
        if (o == null) return;
        List<Integer> which = cut ? WordsApart.cutNotStruck(t, o.in, o.out, o.cuts) : WordsApart.struckNotCut(t, o.in, o.out, o.cuts);
        if (which.isEmpty()) return;
        com.fadcam.ui.faditor.model.Timeline tl = project.get().getTimeline();
        List<long[]> cutsBefore = EditActions.TranscriptStrikesAction.cutsOf(tl, id);
        List<Boolean> before = strikes(t);
        if (film) {
            List<long[]> cuts = cut ? WordsApart.putBack(t, o.in, o.out, cutsBefore, which) : WordsApart.with(t, o.in, o.out, cutsBefore, which);
            for (Clip c : tl.getClips()) if (c.getId().equals(id)) c.setRemovedSpans(cuts);
            for (AudioClip c : tl.getAudioClips()) if (c.getId().equals(id)) c.setRemovedSpans(cuts);
        } else {
            for (int i : which) t.setStruck(i, cut);
        }
        EditActions.TranscriptStrikesAction done = new EditActions.TranscriptStrikesAction(t, before, strikes(t), tl, id, cutsBefore);
        undo.recordAction(new EditActions.LambdaAction(step, done::execute, done::undo));
        changed.run();
    }

    private static List<Boolean> strikes(Transcript t) {
        List<Boolean> out = new ArrayList<>();
        for (TranscriptWord w : t.words) out.add(w.struck);
        return out;
    }
}
