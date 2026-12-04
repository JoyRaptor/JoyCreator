package com.fadcam.ui.faditor.markers;

/** Plain-JVM checks for the always-there previous/next mark chip. Run: tools/jvm-harness/markers/run-step.sh */
public final class MarkStepChecks {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }
    public static void main(String[] a) {
        MarkerWorkspace.State s = new MarkerWorkspace.State();
        check(MarkStep.total(s, -1) == 0, "no marks: total 0");
        check(MarkStep.step(s, 0, true, -1) == null, "no marks: nothing to step to");
        s.points.add(new MarkerWorkspace.Point("Intro", 1000, 0));
        s.points.add(new MarkerWorkspace.Point("Joke", 6000, 0));
        s.regions.add(new MarkerWorkspace.Region("Verse", 3000, 8000, 3));
        check(MarkStep.total(s, -1) == 4, "four marks: two bookmarks plus region start and end");
        MarkStep.Hit h = MarkStep.step(s, 0, true, -1);
        check(h != null && h.timeMs == 1000 && h.kind == MarkStep.Kind.BOOKMARK && "Intro".equals(h.name), "next from 0 is bookmark Intro");
        check(h != null && h.index == 1 && h.total == 4, "Intro is mark 1 of 4");
        h = MarkStep.step(s, 1000, true, -1);
        check(h != null && h.timeMs == 3000 && h.kind == MarkStep.Kind.REGION_START && "Verse".equals(h.name), "next is Verse start");
        check(h != null && h.index == 2, "Verse start is mark 2");
        h = MarkStep.step(s, 6000, true, -1);
        check(h != null && h.timeMs == 8000 && h.kind == MarkStep.Kind.REGION_END && h.index == 4, "next is Verse end, mark 4");
        check(MarkStep.step(s, 8000, true, -1) == null, "none after the last");
        h = MarkStep.step(s, 6000, false, -1);
        check(h != null && h.timeMs == 3000 && h.kind == MarkStep.Kind.REGION_START, "prev from Joke is Verse start");
        check(MarkStep.step(s, 1000, false, -1) == null, "none before the first");
        h = MarkStep.step(s, 2900, false, 2000);
        check(h != null && h.timeMs == 2000 && h.kind == MarkStep.Kind.PENDING, "a waiting flag is a mark too");
        check(MarkStep.total(s, 2000) == 5, "waiting flag counts in the total");
        // where am I: which mark number is the playhead on / how many are behind it
        check(MarkStep.position(s, 3000, -1) == 2, "playhead on Verse start is at mark 2");
        check(MarkStep.position(s, 3500, -1) == 2, "between marks, shows the mark just passed");
        check(MarkStep.position(s, 500, -1) == 0, "before the first mark is 0");
        // same time twice counts once
        s.points.add(new MarkerWorkspace.Point("Same", 3000, 0));
        check(MarkStep.total(s, -1) == 4, "two marks at one time count once");
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }
}
