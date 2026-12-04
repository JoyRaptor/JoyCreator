package com.fadcam.ui.faditor.markers;

/** Plain-JVM checks for the name a pen or mouse reads when hovering a mark on the ruler. Run: run-tip.sh */
public final class MarkTipChecks {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }
    public static void main(String[] a) {
        MarkerWorkspace.State s = new MarkerWorkspace.State();
        s.points.add(new MarkerWorkspace.Point("Verse", 5000, 0));
        s.regions.add(new MarkerWorkspace.Region("Whole song", 1000, 20000, 1));
        s.regions.add(new MarkerWorkspace.Region("Chorus", 4000, 9000, 2));
        check(MarkTip.at(s, 500, 200) == null, "nothing before the first mark");
        MarkTip.Hit flag = MarkTip.at(s, 5150, 200);
        check(flag != null && !flag.region && flag.name.equals("Verse") && flag.startMs == 5000, "a flag wins over the bands under it");
        MarkTip.Hit inner = MarkTip.at(s, 7000, 200);
        check(inner != null && inner.region && inner.name.equals("Chorus") && inner.startMs == 4000 && inner.endMs == 9000,
                "inside two regions the shortest is named");
        MarkTip.Hit outer = MarkTip.at(s, 15000, 200);
        check(outer != null && outer.name.equals("Whole song"), "outside the short one the long one is named");
        MarkTip.Hit edge = MarkTip.at(s, 20150, 200);
        check(edge != null && edge.name.equals("Whole song"), "a region end can be hovered with the same slack");
        check(MarkTip.at(s, 21000, 200) == null, "nothing past the last region");
        s.points.add(new MarkerWorkspace.Point("Closer", 5300, 0));
        MarkTip.Hit nearest = MarkTip.at(s, 5250, 400);
        check(nearest != null && nearest.name.equals("Closer"), "of two flags the nearer one is named");
        check(MarkTip.at(null, 100, 100) == null, "no marks, no tip");
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
