package com.fadcam.ui.faditor.markers;

/** Plain-JVM checks for naming the mark(s) at a time. Run: tools/jvm-harness/markers/run-marknames.sh */
public final class MarkNameChecks {
    static int failed = 0;
    static void check(boolean ok, String what) {
        if (!ok) { failed++; System.out.println("FAIL " + what); } else System.out.println("ok   " + what);
    }
    public static void main(String[] a) {
        MarkerWorkspace.State s = new MarkerWorkspace.State();
        s.points.add(new MarkerWorkspace.Point("Drop", 5000, 0));
        s.points.add(new MarkerWorkspace.Point("Drop", 5000, 1));
        s.regions.add(new MarkerWorkspace.Region("Verse", 8000, 12000, 2));
        s.regions.add(new MarkerWorkspace.Region("  ", 12000, 15000, 2));
        check(MarkNames.at(s, 5000, 40).equals("Drop"), "a bookmark names itself; twins at one time say it once");
        check(MarkNames.at(s, 5030, 40).equals("Drop"), "within tolerance still finds it");
        check(MarkNames.at(s, 5100, 40) == null, "outside tolerance finds nothing");
        check(MarkNames.at(s, 8000, 40).equals("Verse (start)"), "a region start says start");
        check(MarkNames.at(s, 12000, 40).equals("Verse (end), Region (start)"), "an end and a start at one time list both; blank name falls back");
        check(MarkNames.at(s, 15000, 40).equals("Region (end)"), "blank region name falls back to Region");
        check(MarkNames.at(new MarkerWorkspace.State(), 0, 40) == null, "empty workspace names nothing");
        check(MarkNames.at(null, 0, 40) == null, "null workspace is safe");
        System.out.println(failed == 0 ? "ALL PASS" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
