import com.fadcam.ui.faditor.markers.MarkerClockShift;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.OverlapMigration;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;

import java.util.Map;

/**
 * STU-5h: timeline marks move with the footage when a project moves onto the overlap clock.
 *
 * <p>Marks live in their own sidecar at absolute times, so OverlapMigration moved every layer and left the marks: a mark
 * after a transition in an older project landed up to one blend late. Real model classes (run-overlapclock classpath):
 * the migration records the clip starts it changed, MarkerClockShift moves each mark by the delta an unanchored layer at
 * that time gets, and the editor applies it on load (saved once) and inside the Settings switch's undo step.</p>
 *
 * <p>Run: {@code bash tools/jvm-harness/run-markerclock.sh}</p>
 */
public class MarkerClockShiftTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(long got, long want, String name) { check(got == want, name + "  (got " + got + ", want " + want + ")"); }

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    /** 10 s and 8 s with a 1 s blend between, then a 6 s clip with a 2 s blend: the older clock (end to end). */
    static Timeline older() {
        Timeline tl = new Timeline();
        tl.addClip(clip(10_000));
        tl.addClip(clip(8_000));
        tl.addClip(clip(6_000));
        tl.addTransition(new Transition(Transition.Type.values()[0], 1_000, 0));
        tl.addTransition(new Transition(Transition.Type.values()[0], 2_000, 1));
        tl.setClipsOverlapAtTransitions(false);
        return tl;
    }

    static String read(String path) {
        try {
            return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
        } catch (java.io.IOException e) {
            return "";
        }
    }

    public static void main(String[] args) {
        // 1. The migration hands over the clip starts it changed, once.
        Timeline tl = older();
        Map<String, Long> oldStarts = tl.captureClipStarts();
        check(OverlapMigration.on(tl), "the older project moves onto the overlap clock");
        Map<String, Long>[] change = tl.takeClockChange();
        check(change != null, "the migration records the clock change");
        check(tl.takeClockChange() == null, "taking the clock change clears it (marks move once)");
        if (change == null) { report(); return; }
        Map<String, Long> newStarts = tl.captureClipStarts();
        check(change[0].equals(oldStarts) && change[1].equals(newStarts), "the change holds the starts before and after");

        // 2. Marks follow the clip whose old span held them.
        MarkerWorkspace.State s = new MarkerWorkspace.State();
        s.points.add(new MarkerWorkspace.Point("in clip 1", 4_000, 0));
        s.points.add(new MarkerWorkspace.Point("in clip 2", 12_000, 0));
        s.points.add(new MarkerWorkspace.Point("in clip 3", 20_000, 0));
        s.regions.add(new MarkerWorkspace.Region("across the first seam", 9_000, 11_000, 1));
        check(MarkerClockShift.apply(s, change[0], change[1]), "something moved");
        eq(s.points.get(0).timeMs, 4_000, "a mark before every transition stays");
        eq(s.points.get(1).timeMs, 11_000, "a mark in clip 2 moves one blend earlier");
        eq(s.points.get(2).timeMs, 17_000, "a mark in clip 3 moves both blends earlier");
        eq(s.regions.get(0).inMs, 9_000, "a region's in point in clip 1 stays");
        eq(s.regions.get(0).outMs, 10_000, "its out point in clip 2 moves one blend earlier");

        // 3. Back to the older clock puts them back.
        check(OverlapMigration.off(tl), "the project moves back to the older clock");
        Map<String, Long>[] back = tl.takeClockChange();
        check(back != null && MarkerClockShift.apply(s, back[0], back[1]), "the marks move back");
        eq(s.points.get(1).timeMs, 12_000, "the clip 2 mark is back at 12 s");
        eq(s.points.get(2).timeMs, 20_000, "the clip 3 mark is back at 20 s");
        eq(s.regions.get(0).outMs, 11_000, "the region's out point is back");

        // 4. A project already on the clock is untouched.
        check(!OverlapMigration.on(tl) || tl.takeClockChange() != null, "a real change is recorded");
        check(!OverlapMigration.on(tl), "no second migration");
        check(tl.takeClockChange() == null, "no clock change without a migration");

        // 5. The editor applies it in both places (source checks).
        String act = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        int wire = act.indexOf("private void wireBookmarks()");
        String wireBody = wire < 0 ? "" : act.substring(wire, act.indexOf("private void applyBookmarks(", wire));
        check(wireBody.contains("takeClockChange()") && wireBody.contains("MarkerClockShift.apply(markerState"),
                "opening a migrated project moves its marks");
        check(wireBody.contains("MarkerWorkspaceStore.save(markerDir, markerState)") && wireBody.contains("saveProjectNow()"),
                "the moved marks and the migrated project are saved together, so the next open moves nothing");
        int sw = act.indexOf("private void setClipsOverlapAtTransitions(boolean overlap)");
        String swBody = sw < 0 ? "" : act.substring(sw, act.indexOf("recordSnapshotStep(", sw));
        check(swBody.contains("takeClockChange()") && swBody.contains("MarkerClockShift.apply(") && swBody.contains("applyMarkerState("),
                "the Settings switch moves the marks before its undo step is recorded");
        report();
    }

    static void report() {
        System.out.println("MarkerClockShiftTest: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
