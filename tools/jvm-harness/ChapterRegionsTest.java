import com.fadcam.ui.faditor.markers.ChapterRegions;
import com.fadcam.ui.faditor.markers.MarkerWorkspace.Point;
import com.fadcam.ui.faditor.markers.MarkerWorkspace.Region;

import java.util.ArrayList;
import java.util.List;

/** Chapter regions made from marks. Run: bash tools/jvm-harness/run-chapters.sh */
public class ChapterRegionsTest {
    static int pass, fail;

    static void eq(String name, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) pass++;
        else { fail++; System.out.println("FAIL  " + name + ": want " + want + " got " + got); }
    }

    static List<Point> pts(long... t) {
        List<Point> l = new ArrayList<>();
        for (long v : t) l.add(new Point("m", v, 0));
        return l;
    }

    public static void main(String[] x) {
        List<Region> none = new ArrayList<>();
        // marks at 10 s and 25 s in a 40 s project: three chapters that tile it
        List<Region> r = ChapterRegions.make(pts(25_000, 10_000), none, 40_000, 1_000);
        eq("three chapters", 3, r.size());
        eq("first 0-10", "0-10000", r.get(0).inMs + "-" + r.get(0).outMs);
        eq("second 10-25", "10000-25000", r.get(1).inMs + "-" + r.get(1).outMs);
        eq("third 25-40", "25000-40000", r.get(2).inMs + "-" + r.get(2).outMs);
        eq("named in order", "Chapter 1,Chapter 2,Chapter 3", r.get(0).name + "," + r.get(1).name + "," + r.get(2).name);
        eq("colours rotate", "0,1,2", r.get(0).color + "," + r.get(1).color + "," + r.get(2).color);

        // no marks: nothing to cut at
        eq("no marks none", 0, ChapterRegions.make(pts(), none, 40_000, 1_000).size());

        // a mark at the very start or end adds no empty chapter
        List<Region> edge = ChapterRegions.make(pts(0, 20_000, 40_000), none, 40_000, 1_000);
        eq("edge marks", 2, edge.size());

        // marks too close together do not make slivers
        List<Region> close = ChapterRegions.make(pts(10_000, 10_300, 30_000), none, 40_000, 1_000);
        eq("no sliver", 3, close.size());
        eq("sliver mark dropped", 10_000L, close.get(1).inMs);

        // a mark past the end of the project is ignored
        eq("past end ignored", 2, ChapterRegions.make(pts(10_000, 99_000), none, 40_000, 1_000).size());

        // adding twice does not double: a chapter already there is skipped; names carry on after existing chapters
        List<Region> have = new ArrayList<>(r);
        eq("again adds none", 0, ChapterRegions.make(pts(25_000, 10_000), have, 40_000, 1_000).size());
        List<Region> some = new ArrayList<>();
        some.add(new Region("Intro", 0, 10_000, 0));
        List<Region> rest = ChapterRegions.make(pts(10_000, 25_000), some, 40_000, 1_000);
        eq("only the missing two", 2, rest.size());
        eq("numbering follows the chapter's place", "Chapter 2", rest.get(0).name);

        // colours stay within the four swatches
        List<Region> many = ChapterRegions.make(pts(1_000, 2_000, 3_000, 4_000, 5_000, 6_000), none, 10_000, 500);
        eq("seven chapters", 7, many.size());
        eq("fifth wraps to 0", 0, many.get(4).color);
        eq("each has an id", true, many.get(0).id != null && !many.get(0).id.equals(many.get(1).id));

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
