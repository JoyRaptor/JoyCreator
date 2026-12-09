import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.TimeMap;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.util.Map;
import java.util.Random;

/**
 * STU-5 choice A, step 1: one rule for clip starts. With Timeline.isClipsOverlapAtTransitions on, clips overlap at a
 * transition by the export's own effective length, so the editor clock IS the file clock (TimeMap takes nothing away,
 * but still reports each blend for the export's head trim). Off, every start and length is exactly as before.
 */
public class OverlapClockTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(long got, long want, String name) { check(got == want, name + "  (got " + got + ", want " + want + ")"); }

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        } catch (java.io.IOException e) {
            return "";
        }
    }

    static TextOverlayItem text(long start, long end) {
        TextOverlayItem t = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        t.setTimeRange(start, end);
        return t;
    }

    /** The older editor clock, frozen: a plain sum of spans. */
    static long oldStart(Timeline tl, int idx) {
        long t = 0;
        for (int i = 0; i < idx && i < tl.getClipCount(); i++) {
            Clip c = tl.getClip(i);
            t += c.hasLoopExtension() ? c.getVisualDurationMs() : c.getTrimmedDurationMs();
        }
        return t;
    }

    /** 10 s and 8 s with a 1 s blend between, then a 6 s clip. */
    static Timeline three(boolean overlap) {
        Timeline tl = new Timeline();
        tl.addClip(clip(10_000));
        tl.addClip(clip(8_000));
        tl.addClip(clip(6_000));
        tl.addTransition(new Transition(Transition.Type.values()[0], 1_000, 0));
        tl.setClipsOverlapAtTransitions(overlap);
        return tl;
    }

    static Timeline random(Random r, boolean overlap) {
        Timeline tl = new Timeline();
        int n = 1 + r.nextInt(6);
        for (int i = 0; i < n; i++) {
            Clip c = clip(200 + r.nextInt(12_000));
            if (r.nextInt(4) == 0) {
                c.setLoopMode(Clip.LOOP_MODE_NORMAL);
                c.setLoopAfterMs(r.nextInt(3_000));
            }
            tl.addClip(c);
        }
        for (int s = 0; s < n - 1; s++) {
            if (r.nextBoolean()) tl.addTransition(new Transition(Transition.Type.values()[0], 50 + r.nextInt(4_000), s));
        }
        tl.setClipsOverlapAtTransitions(overlap);
        return tl;
    }

    public static void main(String[] args) {
        // 1. Off: the older clock exactly.
        Timeline off = three(false);
        eq(off.getClipStartMs(1), 10_000, "off: clip 2 starts at 10 s");
        eq(off.getClipStartMs(2), 18_000, "off: clip 3 starts at 18 s");
        eq(off.getVideoTrackDurationMs(), 24_000, "off: track 24 s");
        eq(off.getTotalDurationMs(), 24_000, "off: total 24 s");
        TimeMap offMap = TimeMap.of(off);
        eq(offMap.editorToFileMs(20_000), 19_000, "off: the export takes the blend away after the seam");
        eq(offMap.offsetBeforeClip(2), 1_000, "off: clip 3 is 1 s earlier in the file");

        // 2. On: clips overlap by the blend; the project is 1 s shorter.
        Timeline on = three(true);
        eq(on.getClipStartMs(1), 9_000, "on: clip 2 starts 1 s before clip 1 ends");
        eq(on.getClipStartMs(2), 17_000, "on: clip 3 follows clip 2's end");
        eq(on.getVideoTrackDurationMs(), 23_000, "on: track 23 s");
        eq(on.getTotalDurationMs(), 23_000, "on: total 23 s");
        Map<String, Long> starts = on.captureClipStarts();
        eq(starts.get(on.getClip(1).getId()), 9_000, "on: the anchor snapshot uses the overlapped starts");

        // 3. On: TimeMap is the identity (nothing taken away) but still reports the blend for the head trim.
        TimeMap onMap = TimeMap.of(on);
        eq(onMap.editorToFileMs(20_000), 20_000, "on: editor time is file time");
        eq(onMap.offsetBeforeClip(2), 0, "on: nothing before clip 3 to take away");
        eq(onMap.totalSwallowedMs(), 0, "on: the file is as long as the timeline");
        eq(onMap.seamMs(0), 1_000, "on: the blend is still 1 s (export head trim)");
        eq(onMap.headMs(1), 1_000, "on: clip 2's head plays under the blend");
        eq(onMap.clipEditorStartMs(1), 9_000, "on: TimeMap's clip start agrees with the timeline's");
        eq(onMap.clipEditorStartMs(3), 23_000, "on: TimeMap's track end agrees");

        // 4. The blend is the export's clamped number: 3 s asked into a 1.5 s clip gives 1.5 s.
        Timeline clamp = new Timeline();
        clamp.addClip(clip(10_000));
        clamp.addClip(clip(1_500));
        clamp.addTransition(new Transition(Transition.Type.values()[0], 3_000, 0));
        clamp.setClipsOverlapAtTransitions(true);
        eq(clamp.getClipStartMs(1), 8_500, "on: an over-long blend is clamped as the export clamps it");

        // 5. Random timelines: the overlapped editor start of every clip is where the export starts that clip in the
        //    file, and with the flag off nothing moved.
        Random r = new Random(1205);
        int bad = 0, badOff = 0;
        for (int k = 0; k < 4_000; k++) {
            long seed = r.nextLong();
            Timeline a = random(new Random(seed), false);
            Timeline b = random(new Random(seed), true);
            TimeMap am = TimeMap.of(a);
            for (int i = 0; i <= a.getClipCount(); i++) {
                if (i < a.getClipCount() && a.getClipStartMs(i) != oldStart(a, i)) badOff++;
                // where the export starts clip i: its old start less every blend before it (TimeMap folds a clip's
                // first blend onto the blend's end, so editorToFileMs of the start itself lands at the blend's end)
                long want = oldStart(a, i) - am.offsetBeforeClip(i);
                long got = i < b.getClipCount() ? b.getClipStartMs(i) : b.getVideoTrackDurationMs();
                if (got != want) bad++;
            }
            if (a.getVideoTrackDurationMs() != oldStart(a, a.getClipCount())) badOff++;
        }
        eq(badOff, 0, "off: 4000 random timelines keep the older starts and length");
        eq(bad, 0, "on: 4000 random timelines start every clip where the export puts it");

        // 6. The black tail measures the overlapped clips: 10 s + 8 s with a 1 s blend is 17 s; a title to 18 s needs 1 s.
        Timeline tail = new Timeline();
        tail.addClip(clip(10_000));
        tail.addClip(clip(8_000));
        tail.addTransition(new Transition(Transition.Type.values()[0], 1_000, 0));
        tail.setClipsOverlapAtTransitions(true);
        TextOverlayItem title = new TextOverlayItem("Hi", 0xFFFFFFFF, 0.5f, 0.5f, 0.1f, 0f);
        title.setTimeRange(15_000, 18_000);
        tail.addTextOverlay(title);
        eq(SpineTail.plan(tail).neededMs, 1_000, "on: the black tail covers what the overlap uncovered");

        // 7. Step 2: where a clip ends is its own end, not the next start (they part by the blend when overlapping).
        eq(offMap.clipEditorEndMs(0), 10_000, "off: clip 1 ends where clip 2 starts");
        eq(onMap.clipEditorEndMs(0), 10_000, "on: clip 1 still ends at 10 s");
        eq(onMap.clipEditorStartMs(1), 9_000, "on: while clip 2 starts at 9 s");
        eq(onMap.clipEditorEndMs(1), 17_000, "on: clip 2 ends 8 s after its start");

        // 8. Step 2, source: the export takes every editor clip start from TimeMap (a sum of lengths would run late
        //    by the blends once clips overlap), and the preview's body window uses the clip's end.
        String exp = read("app/src/main/java/com/fadcam/ui/faditor/export/ExportManager.java");
        check(!exp.contains("editorCursorMs += "), "export: no editor cursor adds clip lengths");
        check(!exp.contains("masterEditorCursorMs"), "export: master sound starts come from TimeMap");
        check(!exp.contains("editorDur += tl.getClip(ci).getVisualDurationMs()"), "export: part spans come from TimeMap");
        check(!exp.contains("ed += timeline.getClip(i).getVisualDurationMs()"), "export: visualizer window from TimeMap");
        String fx = read("app/src/main/java/com/fadcam/ui/faditor/compositor/FxLivePreviewController.java");
        check(fx.contains("map.clipEditorEndMs(index) - map.seamMs(index)"), "preview body window ends at the clip's end");
        check(!fx.contains("map.clipEditorStartMs(index + 1) - map.seamMs(index)"), "no next-start-minus-blend left");

        // 9. Step 3: the preview hands over to clip 2 a blend's length into it (the export played its head under the blend),
        //    in clip 2's own media time, never past a frame before its end.
        eq(com.fadcam.ui.faditor.model.PreviewClock.headMediaMs(on, 1), 1_000, "on: clip 2 goes on 1 s in");
        eq(com.fadcam.ui.faditor.model.PreviewClock.headMediaMs(on, 2), 0, "on: no blend before clip 3, from its start");
        Timeline fast = three(true);
        fast.getClip(1).setSpeedMultiplier(2f);
        eq(com.fadcam.ui.faditor.model.PreviewClock.headMediaMs(fast, 1), 2_000, "on: a 2x clip goes on 2 s of its media in");
        eq(com.fadcam.ui.faditor.model.PreviewClock.headMediaMs(clamp, 1), 1_460, "on: a blend as long as the clip stops a frame short");
        String act = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        int handoffs = act.split("continueAfterBlend\\(transitionPlaybackSeam \\+ 1", -1).length - 1;
        eq(handoffs, 3, "preview: the three polled hand-overs go through continueAfterBlend");
        check(act.contains("continueAfterBlend(seam + 1, resume)"), "preview: the animated hand-over does too when clips overlap");

        // 10. Step 6: moving a project onto the overlap clock keeps every layer over the same footage.
        Timeline mig = three(false);
        TextOverlayItem early = text(3_000, 5_000);       // over clip 1: stays
        TextOverlayItem mid = text(12_000, 14_000);       // over clip 2: 1 s earlier, as the export put it
        TextOverlayItem head = text(10_500, 11_000);      // in clip 2's first second: over that head, inside the blend
        TextOverlayItem late = text(20_000, 22_000);      // over clip 3: 1 s earlier
        mig.addTextOverlay(early);
        mig.addTextOverlay(mid);
        mig.addTextOverlay(head);
        mig.addTextOverlay(late);
        com.fadcam.ui.faditor.model.AudioClip song = new com.fadcam.ui.faditor.model.AudioClip(null, 4_000);
        song.setOffsetMs(19_000);
        mig.addAudioClip(song);
        TimeMap before = TimeMap.of(mig);
        long midFile = before.editorToFileMs(12_000), lateFile = before.editorToFileMs(20_000);
        mig.setRippleMode("gap");
        check(com.fadcam.ui.faditor.model.OverlapMigration.on(mig), "migration: an older project moves onto the clock");
        check(mig.isClipsOverlapAtTransitions(), "migration: the flag is on");
        eq(early.getStartMs(), 3_000, "migration: a layer before the transition stays");
        eq(mid.getStartMs(), 11_000, "migration: a layer over clip 2 keeps its footage (1 s earlier)");
        eq(mid.getStartMs(), midFile, "migration: ...exactly where the export used to put it");
        eq(late.getStartMs(), lateFile, "migration: a layer over clip 3 too");
        eq(head.getStartMs(), 9_500, "migration: a layer on clip 2's head sits over that head inside the blend");
        eq(song.getOffsetMs(), 18_000, "migration: sounds move with their footage");
        check("gap".equals(mig.getRippleMode()), "migration: the project's own mode is put back (gap)");
        check(!com.fadcam.ui.faditor.model.OverlapMigration.on(mig), "migration: once only");
        eq(mid.getStartMs(), 11_000, "migration: a second run moves nothing");
        check(com.fadcam.ui.faditor.model.OverlapMigration.off(mig), "back to the older clock");
        eq(mid.getStartMs(), 12_000, "back: layers return to where they were");
        eq(song.getOffsetMs(), 19_000, "back: sounds too");

        // 11. Step 4, source: the timeline draws and seeks from each clip's own start (overlapping blocks overlap),
        //     and the editor's own lengths and loop playheads come from the timeline, not a running sum.
        String view = read("app/src/main/java/com/fadcam/ui/faditor/timeline/EditorTimelineView.java");
        check(view.contains("liveTimeline.overlapBeforeClipMs(i)"), "view: segment starts come from the one rule");
        check(!view.contains("cumulMs += segments.get(i).effectiveMs") && !view.contains("time += segments.get(i).effectiveMs")
                && !view.contains("totalEffectiveMs += sd.effectiveMs"), "view: no running sum of lengths places a clip");
        check(view.contains("edgePaddingPx + (sd.startMs / 1000f) * dpPerSecondPx"), "view: each block is drawn at its own start");
        check(view.contains("clamped - sd.startMs"), "view: a tap seeks inside the clip from its own start");
        check(act.contains("return project.getTimeline().getVideoTrackDurationMs();"), "editor: total length is the timeline's");
        eq(act.split("tl\\.getClipStartMs\\(selectedClipIndex\\)", -1).length - 1, 3, "editor: the loop playheads use the clip's start");
        check(!act.contains("clipStartMs += c.hasLoopExtension()"), "editor: no loop playhead sums lengths");

        // 12. Step 5: a transition's length is a length edit. Adding a 1 s blend inside a structural bracket moves a
        //     title over clip 2 1 s earlier with its footage (ripple mode); taking it away moves it back.
        Timeline five = new Timeline();
        five.addClip(clip(10_000));
        five.addClip(clip(8_000));
        five.setClipsOverlapAtTransitions(true);
        five.setRippleMode("ripple");
        TextOverlayItem after = text(12_000, 14_000);
        five.addTextOverlay(after);
        Transition blend = new Transition(Transition.Type.values()[0], 1_000, 0);
        Map<String, Long> b5 = five.beginStructural();
        five.addTransition(blend);
        five.endStructural(b5);
        eq(five.getClipStartMs(1), 9_000, "step 5: the blend pulls clip 2 in by 1 s");
        eq(after.getStartMs(), 11_000, "step 5: the title over clip 2 moves with its footage");
        b5 = five.beginStructural();
        five.setTransitionDuration(0, 2_000);
        five.endStructural(b5);
        eq(after.getStartMs(), 10_000, "step 5: a longer blend moves it again");
        b5 = five.beginStructural();
        five.removeTransition(0);
        five.endStructural(b5);
        eq(after.getStartMs(), 12_000, "step 5: taking the blend away puts it back");
        Timeline fiveOff = three(false);
        TextOverlayItem offTitle = text(12_000, 14_000);
        fiveOff.addTextOverlay(offTitle);
        b5 = fiveOff.beginStructural();
        fiveOff.removeTransition(0);
        fiveOff.endStructural(b5);
        eq(offTitle.getStartMs(), 12_000, "step 5: with the older clock a transition moves nothing");
        check(com.fadcam.ui.faditor.model.RippleCheck.asksAfter("transition"), "step 5: the ripple line follows a transition edit");
        eq(act.split("transitionLengthEdit\\(", -1).length - 1, 5, "step 5: add, delete, pickers and drag close as length edits (+ the helper)");
        check(act.contains("timeline.removeTransitionAtSeam(transition.clipIndex);"), "step 5: the old transition on the seam goes inside the same edit");
        check(act.contains("getString(R.string.faditor_transition_duration_title),"), "step 5: the timeline drag records an undo step");
        String aiAdd = read("app/src/main/java/com/fadcam/ui/faditor/ai/actions/TransitionActions.java");
        String aiExec = read("app/src/main/java/com/fadcam/ui/faditor/ai/AIToolExecutor.java");
        check(aiAdd.contains("tl.endStructural(anchorsBefore)"), "step 5: Joybot's transitions move the layers too");
        eq(aiExec.split("STU-5 choice A: (taking a blend away|a new blend)", -1).length - 1, 2, "step 5: the AI add and remove tools bracket");

        // 13. Step 7: the older clock stays selectable per project; switching keeps the picture (OverlapMigration),
        //     is one snapshot undo step (Undo never moves layers twice), and a project switched off stays off on load.
        String sheet = read("app/src/main/java/com/fadcam/ui/faditor/FaditorSettingsBottomSheet.java");
        String store = read("app/src/main/java/com/fadcam/ui/faditor/project/ProjectStorage.java");
        check(sheet.contains("R.string.studio_settings_overlap_title") && sheet.contains("if (onOverlapSwitch != null) addSwitchRow("),
                "step 7: a project-only tick box in Settings");
        check(act.contains("OverlapMigration.ENABLED) sheet.setOverlapClock(project.getTimeline().isClipsOverlapAtTransitions(),"), "step 7: the editor wires it, shown once the new clock is live");
        check(act.contains("else com.fadcam.ui.faditor.model.OverlapMigration.off(tl);")
                && act.contains("undoManager.recordSnapshotStep(getString(R.string.studio_settings_overlap_title), before);"),
                "step 7: switching runs the migration either way, one snapshot undo step");
        // Note 9 12-08: unticking moved the clips back end to end but the total still read 00:11 beside a 12 s project.
        String overlapSwitch = act.substring(act.indexOf("private void setClipsOverlapAtTransitions(boolean overlap)"));
        overlapSwitch = overlapSwitch.substring(0, overlapSwitch.indexOf("\n    }\n") > 0 ? overlapSwitch.indexOf("\n    }\n") : overlapSwitch.indexOf("\r\n    }\r\n"));
        check(overlapSwitch.contains("refreshTotalTimeDisplay();"), "step 7: switching the clock refreshes the total length");
        // STU-1o (Note 9 12-09): after removing a transition the total read 00:05 beside a 0:06 project until reopen.
        // Every transition add, removal, length change and their undo/redo pass the player resync; it refreshes the total.
        String resync = act.substring(act.indexOf("private void resyncPlayerForTransitionChange()"));
        resync = resync.substring(0, resync.indexOf("\n    }\n") > 0 ? resync.indexOf("\n    }\n") : resync.indexOf("\r\n    }\r\n"));
        check(resync.contains("refreshTotalTimeDisplay();"), "STU-1o: a transition change refreshes the total length");
        String delT = act.substring(act.indexOf("private void deleteTransition(int index)"));
        delT = delT.substring(0, delT.indexOf("\n    }\n") > 0 ? delT.indexOf("\n    }\n") : delT.indexOf("\r\n    }\r\n"));
        eq(delT.split("resyncPlayerForTransitionChange\\(\\)", -1).length - 1, 3,
                "STU-1o: removing a transition, its undo and its redo all resync (and so refresh the total)");
        Timeline lenT = three(true);
        long withBlend = lenT.getTotalDurationMs();
        lenT.removeTransition(0);
        check(lenT.getTotalDurationMs() > withBlend, "STU-1o: removing an overlapping blend makes the project longer ("
                + withBlend + " -> " + lenT.getTotalDurationMs() + ")");

        // STU-5h: bookmarks and regions (their own file, absolute times) move with the clock change like a layer.
        //   Clips 10 s, 8 s, 6 s with a 1 s blend at the first seam: clip 2 starts at 10 s end to end, 9 s overlapping.
        Timeline mk = three(false);
        com.fadcam.ui.faditor.model.OverlapMigration.on(mk);
        com.fadcam.ui.faditor.markers.MarkerWorkspace.State marks = new com.fadcam.ui.faditor.markers.MarkerWorkspace.State();
        marks.points.add(new com.fadcam.ui.faditor.markers.MarkerWorkspace.Point("before the blend", 5_000, 0));
        marks.points.add(new com.fadcam.ui.faditor.markers.MarkerWorkspace.Point("in clip 2", 12_000, 1));
        marks.regions.add(new com.fadcam.ui.faditor.markers.MarkerWorkspace.Region("across", 8_000, 20_000, 2));
        com.fadcam.ui.faditor.markers.MarkerWorkspace.State moved =
                com.fadcam.ui.faditor.markers.MarkerClock.onClockOf(marks, mk, true);
        check(moved != null, "STU-5h: an older project's marks move when it opens on the new clock");
        if (moved != null) {
            eq(moved.points.get(0).timeMs, 5_000, "STU-5h: a bookmark before the blend stays");
            eq(moved.points.get(1).timeMs, 11_000, "STU-5h: a bookmark in clip 2 moves with it (was a blend late)");
            eq(moved.regions.get(0).inMs, 8_000, "STU-5h: a region's in point in clip 1 stays");
            eq(moved.regions.get(0).outMs, 19_000, "STU-5h: its out point in clip 3 moves with the footage");
            check(Boolean.TRUE.equals(moved.overlapClock), "STU-5h: the file now records the clock");
            eq(marks.points.get(1).timeMs, 12_000, "STU-5h: the loaded state itself is not changed");
            check(com.fadcam.ui.faditor.markers.MarkerClock.onClockOf(moved, mk, true) == null,
                    "STU-5h: once recorded, opening again moves nothing (never twice)");
            com.fadcam.ui.faditor.model.OverlapMigration.off(mk);
            com.fadcam.ui.faditor.markers.MarkerWorkspace.State back =
                    com.fadcam.ui.faditor.markers.MarkerClock.onClockOf(moved, mk, false);
            check(back != null && back.points.get(1).timeMs == 12_000 && back.regions.get(0).outMs == 20_000
                    && Boolean.FALSE.equals(back.overlapClock), "STU-5h: switching back to the older clock puts them back");
        }
        Timeline fresh = three(true);
        com.fadcam.ui.faditor.markers.MarkerWorkspace.State same =
                com.fadcam.ui.faditor.markers.MarkerClock.onClockOf(marks, fresh, false);
        check(same != null && same.points.get(1).timeMs == 12_000 && Boolean.TRUE.equals(same.overlapClock),
                "STU-5h: an unrecorded file on a project already on the new clock only records it");
        String mstore = read("app/src/main/java/com/fadcam/ui/faditor/markers/MarkerWorkspaceStore.java");
        check(mstore.contains("root.put(CLOCK_KEY, state.overlapClock.booleanValue())")
                && mstore.contains("state.overlapClock = root.has(CLOCK_KEY)"), "STU-5h: the marks file saves and reads the clock");
        String ps = read("app/src/main/java/com/fadcam/ui/faditor/project/ProjectStorage.java");
        check(ps.contains("setMovedOntoOverlapOnLoad("), "STU-5h: the load says when it moved the project");
        check(act.contains("MarkerClock.onClockOf(\n                markerState, project.getTimeline(), project.getTimeline().isMovedOntoOverlapOnLoad())")
                || act.contains("MarkerClock.onClockOf(\r\n                markerState, project.getTimeline(), project.getTimeline().isMovedOntoOverlapOnLoad())"),
                "STU-5h: the editor moves the marks as it wires them");
        check(overlapSwitch.contains("moveMarksToProjectClock()"), "STU-5h: the Settings switch moves them too");
        check(store.contains("timelineJson.addProperty(\"clipsOverlapAtTransitions\", false);"),
                "step 7: once the new clock is the default, off is written as false");
        check(store.contains("hasValue(obj.getAsJsonObject(\"timeline\"), \"clipsOverlapAtTransitions\"))) {"),
                "step 7: only a project with no saved choice moves on load");
        Timeline back = three(false);
        TextOverlayItem backTitle = text(20_000, 22_000);
        back.addTextOverlay(backTitle);
        com.fadcam.ui.faditor.model.OverlapMigration.on(back);
        com.fadcam.ui.faditor.model.OverlapMigration.off(back);
        com.fadcam.ui.faditor.model.OverlapMigration.on(back);
        eq(backTitle.getStartMs(), 19_000, "step 7: on, off, on lands the title where one switch put it");
        eq(back.getTotalDurationMs(), 23_000, "step 7: and the length with it");

        // 14. Step 8 (the flip, 12-08): the last independent clip-start sums read the one rule, and the new clock is on.
        //     A struck word on clip 2 jumps at clip 2's overlapped start; with the older clock, where it always did.
        Timeline cutOn = three(true);
        java.util.List<long[]> span = new java.util.ArrayList<>();
        span.add(new long[]{3_000, 4_000});
        cutOn.getClip(1).setRemovedSpans(span);
        com.fadcam.ui.faditor.model.CutJumps jOn = com.fadcam.ui.faditor.model.CutJumps.of(cutOn);
        eq(jOn.count(), 1, "step 8: one jump on the overlapped clock");
        eq(jOn.count() > 0 ? jOn.startMs(0) : -1, 12_000, "step 8: the jump starts at clip 2's overlapped start + 3 s");
        eq(TimeMap.of(cutOn).editorToFileMs(14_000), 13_000, "step 8: the export takes the jump away at the same moment");
        Timeline cutOff = three(false);
        cutOff.getClip(1).setRemovedSpans(span);
        com.fadcam.ui.faditor.model.CutJumps jOff = com.fadcam.ui.faditor.model.CutJumps.of(cutOff);
        eq(jOff.count() > 0 ? jOff.startMs(0) : -1, 13_000, "step 8: the older clock's jump is unchanged");
        // A word struck inside the blend stays (no jump under a transition): the blend on the new clock is 9-10 s.
        Timeline blendCut = three(true);
        java.util.List<long[]> blendSpan = new java.util.ArrayList<>();
        blendSpan.add(new long[]{200, 800});
        blendCut.getClip(1).setRemovedSpans(blendSpan);
        eq(com.fadcam.ui.faditor.model.CutJumps.of(blendCut).count(), 0, "step 8: no jump under the overlapped blend");
        String mpe = read("app/src/main/java/com/fadcam/ui/faditor/compositor/MasterPlaybackEngine.java");
        String src = read("app/src/main/java/com/fadcam/ui/faditor/ai/actions/SourcesActions.java");
        String agent = read("app/src/main/java/com/fadcam/ui/faditor/ai/joybot/JoybotAgent.java");
        String facts = read("app/src/main/java/com/fadcam/ui/faditor/ai/joybot/ProjectFactsReader.java");
        check(fx.contains("TimeMap m = TimeMap.of(tl);"), "step 8: the live preview's caption clip reads TimeMap");
        check(mpe.contains("timeline.getClipStartMs(clipIdx)"), "step 8: the gapless clock reads the timeline's start");
        check(!src.contains("segStart += eff;") && !src.contains("cumul += eff;") && src.contains("tl.getVideoTrackDurationMs()"),
                "step 8: Joybot's add-a-source reads the timeline's starts");
        check(!aiExec.contains("at += c.getVisualDurationMs();"), "step 8: Joybot's tools read the timeline's starts");
        check(!agent.contains("clipAt += c.getVisualDurationMs();"), "step 8: Joybot's project summary reads the timeline's starts");
        check(!facts.contains("at += Math.max(0, c.getVisualDurationMs());"), "step 8: the project facts read the timeline's starts");
        check(read("app/src/main/java/com/fadcam/ui/faditor/model/OverlapMigration.java").contains("public static final boolean ENABLED = true;"), "step 8: the new clock is on");

        System.out.println("OverlapClockTest: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
