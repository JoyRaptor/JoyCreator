import com.fadcam.ui.faditor.markers.ChapterRegions;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;

import java.util.ArrayList;
import java.util.List;

/** Chapter regions from bookmarks. Run: bash tools/jvm-harness/run-chapters.sh */
public class ChapterRegionsTest {
    static int pass, fail;
    static void eq(String name, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) pass++;
        else { fail++; System.out.println("FAIL  " + name + ": want " + want + " got " + got); }
    }
    static MarkerWorkspace.State st(long... pts) {
        MarkerWorkspace.State s = new MarkerWorkspace.State();
        for (int i = 0; i < pts.length; i++) s.points.add(new MarkerWorkspace.Point("M" + i, pts[i], 0));
        return s;
    }
    static String desc(List<MarkerWorkspace.Region> r) {
        StringBuilder b = new StringBuilder();
        for (MarkerWorkspace.Region x : r) b.append(x.name).append('[').append(x.inMs).append('-').append(x.outMs).append(']');
        return b.toString();
    }

    public static void main(String[] a) {
        // marks at 10 s and 30 s in a 60 s project: Intro, then one chapter per mark, last runs to the end
        List<MarkerWorkspace.Region> r = ChapterRegions.plan(st(30_000, 10_000), 60_000, 1_000);
        eq("three chapters", "Intro[0-10000]M1[10000-30000]M0[30000-60000]".replace("M1", "M1").replace("M0", "M0"), desc(r));

        // a mark at 0 means no Intro
        eq("no intro when mark at start", "M0[0-20000]M1[20000-60000]", desc(ChapterRegions.plan(st(0, 20_000), 60_000, 1_000)));

        // marks closer than the minimum merge into the earlier chapter
        eq("tiny chapter dropped", "Intro[0-10000]M0[10000-60000]", desc(ChapterRegions.plan(st(10_000, 10_300), 60_000, 1_000)));

        // marks past the end are ignored; nothing to do with no marks
        eq("past end ignored", "Intro[0-10000]M0[10000-60000]", desc(ChapterRegions.plan(st(10_000, 70_000), 60_000, 1_000)));
        eq("no marks", 0, ChapterRegions.plan(st(), 60_000, 1_000).size());
        eq("no duration", 0, ChapterRegions.plan(st(5_000), 0, 1_000).size());

        // a chapter that already exists (same in/out) is not added twice
        MarkerWorkspace.State s = st(10_000);
        s.regions.add(new MarkerWorkspace.Region("Mine", 10_000, 60_000, 1));
        eq("existing skipped", "Intro[0-10000]", desc(ChapterRegions.plan(s, 60_000, 1_000)));

        // colours rotate 0..3 and are valid; export is off
        List<MarkerWorkspace.Region> many = ChapterRegions.plan(st(1_000, 2_000, 3_000, 4_000, 5_000), 60_000, 500);
        boolean ok = true;
        for (MarkerWorkspace.Region x : many) ok &= x.color >= 0 && x.color <= 3 && !x.exportEnabled;
        eq("colours valid", true, ok);
        eq("colours rotate", 1, many.get(1).color);
        System.out.println(pass + " passed, " + fail + " failed");
        System.exit(fail == 0 ? 0 : 1);
    }
}
