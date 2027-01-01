import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.EditBracket;
import com.fadcam.ui.faditor.model.RiderPositions;
import com.fadcam.ui.faditor.model.SilenceTap;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.undo.EditActions;
import com.fadcam.ui.faditor.undo.UndoManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * STU-8 C-3, the one edit bracket, on the real Timeline, UndoManager and undo actions, in the editor's own order
 * (open the bracket, change, record the step, close it and check; Undo = open, undo, close, restore the recorded layer
 * times).
 *
 * <p>Fails first: the old path for replacing a clip's file and re-rendering a slide (no bracket) is run beside the new
 * one as a control, and the bracket's own check must see that the layers are over the wrong footage. Planted faults
 * that must turn it red are listed in tasks/jobs/STU-8_studio_pattern_fixes.md (STU-8h).</p>
 *
 * Run: bash tools/jvm-harness/run-editbracket.sh
 */
public class EditBracketTest {
    static int fails = 0, checks = 0;

    static void check(boolean c, String n) {
        checks++;
        if (!c) { fails++; System.out.println("FAIL  " + n); }
        else if (!quiet) System.out.println("PASS  " + n);
    }

    static void eq(long got, long want, String n) { check(got == want, n + "  (got " + got + ", want " + want + ")"); }

    static boolean quiet = false;

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    static TextOverlayItem text(long start, long end) {
        TextOverlayItem t = new TextOverlayItem("t", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(start, end);
        return t;
    }

    static UndoManager manager(Timeline tl) {
        UndoManager um = new UndoManager();
        um.setPositionKeeper(new UndoManager.PositionKeeper() {
            public Object capturePositions() { return RiderPositions.capture(tl); }
            public void restorePositions(Object p) { ((RiderPositions) p).restore(tl); }
        });
        um.resetBaseline();
        return um;
    }

    /** The editor's performUndo / performRedo, in their order. */
    static void undo(Timeline tl, UndoManager um) {
        Map<String, Long> b = tl.beginStructural();
        um.undo();
        tl.endStructural(b);
        um.applyPendingPositionRestore();
    }

    static void redo(Timeline tl, UndoManager um) {
        Map<String, Long> b = tl.beginStructural();
        um.redo();
        tl.endStructural(b);
        um.applyPendingPositionRestore();
    }

    // ── the project: two 10 s clips; layers over the second clip and one over the first ──────────────────────────
    static Timeline tl;
    static UndoManager um;
    static TextOverlayItem early, floating, anchored;
    static AudioClip song;
    static Clip pip;
    static AdjustmentLayer grade;

    static void project(String mode) {
        tl = new Timeline();
        tl.addClip(clip(10_000));
        tl.addClip(clip(10_000));
        tl.setRippleMode(mode);
        early = text(2_000, 4_000);
        floating = text(14_000, 16_000);
        anchored = text(11_000, 12_000);
        tl.addTextOverlay(early);
        tl.addTextOverlay(floating);
        tl.addTextOverlay(anchored);
        anchored.setHostAnchor(tl.getClip(1).getId(), 1_000);
        song = new AudioClip(null, 30_000);
        song.setOffsetMs(15_000);
        tl.addAudioClip(song);
        pip = clip(3_000);
        pip.setOverlayStartMs(12_000);
        tl.addOverlayClip(pip);
        grade = new AdjustmentLayer();
        grade.setStartMs(13_000);
        grade.setDurationMs(2_000);
        tl.addAdjustmentLayer(grade);
        um = manager(tl);
    }

    /** One bracketed press in the editor's order; returns the check's report. */
    static EditBracket.Report press(String where, Runnable change) {
        EditBracket.Timing before = EditBracket.Timing.capture(tl);
        Map<String, Long> anchors = tl.beginStructural();
        change.run();
        tl.endStructural(anchors);
        EditBracket.Report r = EditBracket.check(where, tl, before);
        um.resetBaseline();        // the tick after an edit: the next step's layer record
        return r;
    }

    /** Replace clip [i]'s file with one of [newOutMs] (the editor's applyRelink: same id, out point clamped). */
    static void replaceSource(int i, long newOutMs) {
        Clip old = tl.getClip(i);
        Clip now = old.relinked(null);
        now.setSourceDurationMs(newOutMs);
        now.setOutPointMs(Math.min(old.getOutPointMs(), newOutMs));
        um.recordAction(new EditActions.ReplaceClipSourceAction(tl, i, old, now));
        tl.removeClip(i);
        tl.addClip(i, now);
    }

    public static void main(String[] args) {
        // ── 1. Replace a clip's file with a shorter one: the layers after it move with their footage ─────────────
        project("ripple");
        EditBracket.Report r = press("replaceSource", () -> replaceSource(0, 6_000));
        eq(tl.getClipStartMs(1), 6_000, "replace: the second clip now starts at 6 s");
        eq(r.lengthChangeMs, -4_000, "replace: the report says 4 s shorter");
        eq(floating.getStartMs(), 10_000, "replace: a text over the second clip moved 4 s with it");
        eq(floating.getEndMs(), 12_000, "replace: ...and kept its length");
        eq(anchored.getStartMs(), 7_000, "replace: a text anchored to the second clip is at its start + 1 s");
        eq(song.getOffsetMs(), 11_000, "replace: the song moved");
        eq(pip.getOverlayStartMs(), 8_000, "replace: the picture-in-picture moved");
        eq(grade.getStartMs(), 9_000, "replace: the adjustment layer moved");
        eq(early.getStartMs(), 2_000, "replace: the text over the replaced clip itself stayed");
        check(r.ok(), "replace: the bracket's check finds nothing wrong (" + r.line() + ")");
        eq(r.layersMoved, 5, "replace: five layers moved");

        undo(tl, um);
        eq(tl.getClip(0).getOutPointMs(), 10_000, "replace undo: the clip is 10 s again");
        eq(floating.getStartMs(), 14_000, "replace undo: the text is back exactly");
        eq(anchored.getStartMs(), 11_000, "replace undo: the anchored text is back exactly");
        eq(song.getOffsetMs(), 15_000, "replace undo: the song is back exactly");
        eq(pip.getOverlayStartMs(), 12_000, "replace undo: the PiP is back exactly");
        eq(grade.getStartMs(), 13_000, "replace undo: the adjustment layer is back exactly");
        redo(tl, um);
        eq(floating.getStartMs(), 10_000, "replace redo: the text moves again");
        eq(song.getOffsetMs(), 11_000, "replace redo: the song moves again");

        // The old path, as a control: no bracket. The layers stay over the wrong footage, and the check sees it.
        project("ripple");
        EditBracket.Timing before = EditBracket.Timing.capture(tl);
        replaceSource(0, 6_000);
        EditBracket.Report old = EditBracket.check("replaceSource", tl, before);
        eq(floating.getStartMs(), 14_000, "control (no bracket): the text stayed at 14 s, 4 s past its footage");
        check(!old.ok(), "control (no bracket): the check reports the layers off their footage");
        check(old.problems.size() >= 5, "control: every layer after the clip is reported (" + old.problems.size() + ")");

        // ── 2. Re-render an edited slide that is longer: the layers after it move later ──────────────────────────
        project("ripple");
        final Clip slide = clip(3_000);
        tl.addClip(0, slide);                 // a 3 s slide first: the clips start at 0, 3 s and 13 s
        floating.setTimeRange(17_000, 19_000);
        anchored.setTimeRange(14_000, 15_000);           // its clip now starts at 13 s; offset 1 s as before
        um.resetBaseline();
        r = press("slideCode", () -> {
            Clip fresh = slide.relinked(null);
            fresh.setOutPointMs(5_000);
            um.recordAction(new EditActions.ReplaceClipSourceAction(tl, 0, slide, fresh));
            tl.removeClip(0);
            tl.addClip(0, fresh);
        });
        eq(r.lengthChangeMs, 2_000, "slide: 2 s longer");
        eq(floating.getStartMs(), 19_000, "slide: a text over the clip after it moved 2 s later");
        eq(anchored.getStartMs(), 16_000, "slide: the anchored text moved with its clip");
        check(r.ok(), "slide: the check finds nothing wrong (" + r.line() + ")");
        undo(tl, um);
        eq(floating.getStartMs(), 17_000, "slide undo: back exactly");

        // ── 3. A silence tap: a jump, not a length change. The step comes from the timing difference ─────────────
        project("ripple");
        final Clip first = tl.getClip(0);
        first.setSilenceCandidates(new ArrayList<>(List.of(new long[]{2_000, 3_000}, new long[]{5_000, 6_500})));
        um.resetBaseline();
        EditBracket.Timing t0 = EditBracket.Timing.capture(tl);
        Map<String, Long> anchors = tl.beginStructural();
        SilenceTap.Result tap = SilenceTap.toggle(first.getRemovedSpans(), first.getSilenceCandidates(), 5_000, 6_500, true);
        first.setRemovedSpans(tap.cuts);
        first.setSilenceCandidates(tap.marks);
        EditBracket.TimingStep step = EditBracket.stepBetween(tl, t0, EditBracket.Timing.capture(tl));
        um.recordAction(new EditActions.LambdaAction("Cut silence", step::redo, step::undo));
        tl.endStructural(anchors);
        r = EditBracket.check("silenceTap", tl, t0);
        check(!tap.putBack, "silence: the tap cut the candidate");
        eq(first.getRemovedSpans().size(), 1, "silence: one cut span");
        eq(first.getSilenceCandidates().size(), 1, "silence: the tapped candidate is no longer a mark");
        eq(tl.getClipStartMs(1), 10_000, "silence: the clip keeps its length on the timeline (playback jumps the cut)");
        eq(r.lengthChangeMs, 0, "silence: no length change");
        eq(r.layersMoved, 0, "silence: no layer moved (the whole program jumps together, STU-B3)");
        check(r.ok(), "silence: the check finds nothing wrong");
        check(!step.isEmpty(), "silence: a derived undo step");
        undo(tl, um);
        eq(first.getRemovedSpans().size(), 0, "silence undo: the cut is gone");
        eq(first.getSilenceCandidates().size(), 2, "silence undo: both marks are back");
        redo(tl, um);
        eq(first.getRemovedSpans().size(), 1, "silence redo: the cut is back");
        eq(first.getRemovedSpans().get(0)[0], 5_000, "silence redo: the right span");
        SilenceTap.Result back = SilenceTap.toggle(first.getRemovedSpans(), first.getSilenceCandidates(), 5_000, 6_500, true);
        check(back.putBack && back.cuts.isEmpty() && back.marks.size() == 2, "silence: a second tap puts the cut back as a mark");
        SilenceTap.Result touching = SilenceTap.toggle(List.of(new long[]{1_000, 2_000}), List.of(), 2_001, 2_500, false);
        check(touching.cuts.size() == 1 && touching.cuts.get(0)[1] == 2_500, "silence: a cut touching another merges into one");
        check(EditBracket.stepBetween(tl, EditBracket.Timing.capture(tl), EditBracket.Timing.capture(tl)).isEmpty(),
                "no change: no step (one press, one step; no press, no step)");

        // ── 4. A word strike: cut spans change, nothing moves ─────────────────────────────────────────────────────
        project("ripple");
        r = press("wordCut", () -> tl.getClip(1).setRemovedSpans(new ArrayList<>(List.of(new long[]{4_000, 4_400}))));
        eq(r.layersMoved, 0, "word: no layer moved");
        check(r.ok() && r.clipsChanged == 1, "word: one clip changed, nothing wrong");

        // ── 5. Insert, then Undo: through the bracket, back exactly ───────────────────────────────────────────────
        project("ripple");
        final Clip added = clip(5_000);
        r = press("insert", () -> {
            tl.addClip(1, added);
            um.recordAction(new EditActions.AddClipAction(tl, added, 1));
        });
        eq(floating.getStartMs(), 19_000, "insert: the text over the second clip moved 5 s");
        check(r.ok(), "insert: nothing wrong (" + r.line() + ")");
        undo(tl, um);
        eq(floating.getStartMs(), 14_000, "insert undo: back exactly");
        eq(song.getOffsetMs(), 15_000, "insert undo: the song back exactly");

        // ── 6. The check sees what is wrong ──────────────────────────────────────────────────────────────────────
        project("ripple");
        before = EditBracket.Timing.capture(tl);
        Map<String, Long> b6 = tl.beginStructural();
        tl.getClip(0).setOutPointMs(8_000);
        tl.endStructural(b6);
        tl.applyAnchorShift(captureStartsBefore());       // the shift applied a second time
        EditBracket.Report twice = EditBracket.check("trim", tl, before);
        check(!twice.ok(), "check: layers moved twice as far as their footage are reported (" + twice.problems.size() + ")");

        project("ripple");
        before = EditBracket.Timing.capture(tl);
        anchored.setTimeRange(11_500, 12_500);           // off its anchor, nothing else changed
        check(!EditBracket.check("trim", tl, before).ok(), "check: a text off its anchor is reported");

        project("ripple");
        before = EditBracket.Timing.capture(tl);
        tl.getClip(0).setOutPointMs(1);                   // 1 ms of film at ten times speed: no length at all
        tl.getClip(0).setSpeedMultiplier(10f);
        EditBracket.Report zero = EditBracket.check("trim", tl, before);
        check(zero.problems.stream().anyMatch(p -> p.contains("no length")), "check: a clip with no length is reported");

        // A clip's own start dragged in: what lies over it goes with its footage, and that is right.
        project("ripple");
        r = press("trim", () -> tl.getClip(0).setInPointMs(1_500));
        eq(early.getStartMs(), 500, "start dragged in: the text over the clip went with its footage");
        check(r.ok(), "start dragged in: nothing reported (" + r.line() + ")");
        r = press("trim", () -> tl.getClip(0).setInPointMs(3_000));
        eq(early.getStartMs(), 0, "start dragged past it: the text begins with the clip");
        check(r.ok(), "start dragged past it: nothing reported (" + r.line() + ")");
        r = press("trim", () -> tl.getClip(0).setInPointMs(0));
        eq(early.getStartMs(), 2_000, "start dragged out again: the text is where it was");
        check(r.ok(), "start dragged out again: nothing reported (" + r.line() + ")");
        before = EditBracket.Timing.capture(tl);
        Map<String, Long> still = tl.beginStructural();
        tl.getClip(0).setInPointMs(1_500);
        tl.endStructural(still);
        early.setTimeRange(2_000, 4_000);                 // as it was before: left behind by its footage
        check(!EditBracket.check("trim", tl, before).ok(), "start dragged in: a text left behind is reported");

        project("gap");
        r = press("trim", () -> tl.getClip(0).setOutPointMs(6_000));
        eq(floating.getStartMs(), 14_000, "gap project: the floating text stays at its time");
        check(r.ok(), "gap project: staying is right, nothing reported (" + r.line() + ")");
        before = EditBracket.Timing.capture(tl);
        song.setOffsetMs(15_500);
        check(!EditBracket.check("trim", tl, before).ok(), "gap project: a layer that moved anyway is reported");

        project("ripple");
        before = EditBracket.Timing.capture(tl);
        floating.setTimeRange(1_000, 3_000);
        check(EditBracket.check("undo", tl, before).ok(), "check: an undo is not judged by the ripple rule (it puts a record back)");

        // ── 7. Silence removal (the clip cut into keeps with new ids): the layers after it move by what was cut ──
        project("ripple");
        r = press("silenceCuts", () -> {
            Clip orig = tl.getClip(0);
            Clip a = new Clip(orig);
            a.setOutPointMs(3_000);
            Clip b = new Clip(orig);
            b.setInPointMs(5_000);
            tl.removeClip(0);
            tl.addClip(0, b);
            tl.addClip(0, a);
        });
        eq(floating.getStartMs(), 12_000, "silence removal: the text over the next clip moved 2 s earlier");
        check(r.ok(), "silence removal: nothing wrong (the layer over the cut clip is not judged: its clip went)");

        // ── 8. 3,000 random presses (replace, trim, speed, insert, delete) in ripple and gap projects ────────────
        Random rnd = new Random(20261216L);
        int edits = 0, roundTrips = 0;
        quiet = true;
        for (int run = 0; run < 300; run++) {
            project(rnd.nextBoolean() ? "ripple" : "gap");
            for (int k = 0; k < 2 + rnd.nextInt(3); k++) tl.addClip(clip(1_000 + rnd.nextInt(9_000)));
            for (int k = 0; k < 4; k++) {
                long s = rnd.nextInt((int) tl.getVideoTrackDurationMs() + 5_000);
                TextOverlayItem t = text(s, s + 500);
                tl.addTextOverlay(t);
                if (rnd.nextBoolean()) tl.attachOverlayToHostUnderStart(t);
            }
            um = manager(tl);
            for (int e = 0; e < 10; e++) {
                RiderPositions held = RiderPositions.capture(tl);
                List<Long> startsHeld = clipStarts();
                final int n = tl.getClipCount();
                final int i = rnd.nextInt(n);
                final int kind = rnd.nextInt(5);
                final long len = 500 + rnd.nextInt(12_000);
                EditBracket.Report rep = press("edit" + kind, () -> {
                    Clip c = tl.getClip(i);
                    switch (kind) {
                        case 0: replaceSource(i, Math.max(200, len)); break;
                        case 1: {
                            Clip was = new Clip(c);
                            long out = Math.max(c.getInPointMs() + 200, Math.min(len, c.getSourceDurationMs()));
                            c.setOutPointMs(out);
                            um.recordAction(new EditActions.LambdaAction("trim",
                                    () -> c.setOutPointMs(out), () -> c.setOutPointMs(was.getOutPointMs())));
                            break;
                        }
                        case 2: {
                            float was = c.getSpeedMultiplier(), now = 0.5f + rnd.nextInt(4) * 0.5f;
                            c.setSpeedMultiplier(now);
                            um.recordAction(new EditActions.LambdaAction("speed",
                                    () -> c.setSpeedMultiplier(now), () -> c.setSpeedMultiplier(was)));
                            break;
                        }
                        case 3: {
                            Clip add = clip(len);
                            tl.addClip(i, add);
                            um.recordAction(new EditActions.AddClipAction(tl, add, i));
                            break;
                        }
                        default: {
                            if (n < 2) break;
                            tl.removeClip(i);
                            um.recordAction(new EditActions.LambdaAction("delete",
                                    () -> tl.removeClip(i), () -> tl.addClip(i, c)));
                        }
                    }
                });
                edits++;
                check(rep.ok(), "random " + run + "." + e + " kind " + kind + ": " + rep.line());
                if (rnd.nextInt(3) == 0 && um.canUndo()) {
                    undo(tl, um);
                    roundTrips++;
                    check(sameAsHeld(held), "random " + run + "." + e + " undo: every layer back exactly");
                    check(clipStarts().equals(startsHeld), "random " + run + "." + e + " undo: every clip back");
                    um.resetBaseline();
                }
            }
        }
        quiet = false;
        check(edits == 3_000, "random: " + edits + " presses, " + roundTrips + " undone, all checked");

        System.out.println("\nEditBracketTest: " + (checks - fails) + " pass, " + fails + " fail");
        if (fails > 0) System.exit(1);
    }

    static List<Long> clipStarts() {
        List<Long> out = new ArrayList<>();
        for (int i = 0; i < tl.getClipCount(); i++) out.add(tl.getClipStartMs(i));
        return out;
    }

    /** The clip starts of section 6's project before its trim (two 10 s clips). */
    static Map<String, Long> captureStartsBefore() {
        Map<String, Long> m = new java.util.LinkedHashMap<>();
        m.put(tl.getClip(0).getId(), 0L);
        m.put(tl.getClip(1).getId(), 10_000L);
        return m;
    }

    static boolean sameAsHeld(RiderPositions held) {
        for (TextOverlayItem t : tl.getTextOverlays()) {
            Long s = held.startOf(t.getId());
            if (s != null && s != t.getStartMs()) return false;
        }
        Long s = held.startOf(song.getId());
        if (s != null && s != song.getOffsetMs()) return false;
        s = held.startOf(pip.getId());
        return s == null || s == pip.getOverlayStartMs();
    }
}
