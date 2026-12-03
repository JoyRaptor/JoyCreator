package com.fadcam.ui.faditor.markers;

/** Plain-JVM checks for the half-made region and mark jumping. Run: tools/jvm-harness/markers/run-draft.sh */
public final class RegionDraftChecks {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }
    public static void main(String[] a) {
        RegionDraft d = new RegionDraft();
        check(!d.isPending() && !d.isComplete(), "new draft is empty");
        d.setIn(2000);
        check(d.isPending() && !d.isComplete() && d.inMs() == 2000, "start flag makes it pending");
        MarkerWorkspace.State s = new MarkerWorkspace.State();
        check(d.finish(s, "R", 3, 10000) == null, "cannot finish without an end");
        d.setOut(8000);
        check(d.isComplete(), "end completes it");
        MarkerWorkspace.State n = d.finish(s, "R", 3, 10000);
        check(n != null && n.regions.size() == 1 && s.regions.isEmpty(), "finish returns a new state, old untouched");
        MarkerWorkspace.Region r = n.regions.get(0);
        check(r.inMs == 2000 && r.outMs == 8000 && r.exportEnabled && n.activeRegionId.equals(r.id), "region 2s..8s, active, exportable");
        // end before start: ordered, not rejected
        RegionDraft e = new RegionDraft();
        e.setOut(9000); e.setIn(4000);
        MarkerWorkspace.State m = e.finish(s, "R", 3, 10000);
        check(m != null && m.regions.get(0).inMs == 4000 && m.regions.get(0).outMs == 9000, "end set first still orders");
        RegionDraft z = new RegionDraft();
        z.setIn(5000); z.setOut(5000);
        check(z.finish(s, "R", 3, 10000) == null, "zero-length region refused");
        d.clear();
        check(!d.isPending(), "cancel clears");
        // jumping
        MarkerWorkspace.State j = new MarkerWorkspace.State();
        j.points.add(new MarkerWorkspace.Point("a", 1000, 0));
        j.points.add(new MarkerWorkspace.Point("b", 6000, 0));
        j.regions.add(new MarkerWorkspace.Region("r", 3000, 8000, 3));
        check(MarkJump.next(j, 0) == 1000, "next from 0 is 1000");
        check(MarkJump.next(j, 1000) == 3000, "next skips the mark we are on");
        check(MarkJump.next(j, 6000) == 8000, "next reaches region end");
        check(MarkJump.next(j, 8000) == -1, "no next after last");
        check(MarkJump.prev(j, 6000) == 3000, "prev from 6000 is region start");
        check(MarkJump.prev(j, 1000) == -1, "no prev before first");
        check(MarkJump.prev(j, 9000) == 8000, "prev from the end");
        // pending flag counts as a mark to jump to
        check(MarkJump.next(j, 0, 500) == 500, "pending start is jumpable");
        // bands: all regions, sorted, clipped
        check(RegionBands.visible(n, 0, 1000).isEmpty(), "band outside window hidden");
        check(RegionBands.visible(n, 0, 3000).size() == 1, "band inside window shown");
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        if (failed > 0) System.exit(1);
    }
}
