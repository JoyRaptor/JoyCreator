import com.fadcam.ui.faditor.markers.AutoMarkMapper.Mark;
import com.fadcam.ui.faditor.markers.MomentChapters;

import java.util.ArrayList;
import java.util.List;

/** Auto-markers: a busy stretch of moments becomes one chapter region. Run: bash tools/jvm-harness/run-momentchapters.sh */
public class MomentChaptersTest {
    static int pass, fail;

    static void eq(String name, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) pass++;
        else { fail++; System.out.println("FAIL  " + name + ": want " + want + " got " + got); }
    }

    static List<Mark> at(long... ms) {
        List<Mark> l = new ArrayList<>();
        for (long t : ms) l.add(new Mark(t, "Moment"));
        return l;
    }

    public static void main(String[] x) {
        // a busy minute (5 moments, never more than 10 s apart), then two stragglers far away
        List<Mark> marks = at(60_000, 65_000, 70_000, 74_000, 80_000, 200_000, 400_000);
        MomentChapters.Result r = MomentChapters.group(marks, 15_000, 3, 2_000);
        eq("one chapter", 1, r.chapters.size());
        eq("chapter starts at first moment", 60_000L, r.chapters.get(0).inMs);
        eq("chapter ends a little after the last", 82_000L, r.chapters.get(0).outMs);
        eq("chapter counts its moments", 5, r.chapters.get(0).count);
        eq("stragglers stay marks", 2, r.loose.size());
        eq("first straggler", 200_000L, r.loose.get(0).timelineMs);

        // two busy stretches far apart: two chapters, nothing loose
        r = MomentChapters.group(at(1_000, 3_000, 5_000, 100_000, 102_000, 104_000), 15_000, 3, 2_000);
        eq("two chapters", 2, r.chapters.size());
        eq("none loose", 0, r.loose.size());
        eq("second chapter in", 100_000L, r.chapters.get(1).inMs);

        // too few close together is not a chapter
        r = MomentChapters.group(at(1_000, 3_000, 100_000), 15_000, 3, 2_000);
        eq("pair is not a chapter", 0, r.chapters.size());
        eq("pair stays marks", 3, r.loose.size());

        // input order does not matter, and the input list is left alone
        List<Mark> shuffled = at(80_000, 60_000, 70_000);
        r = MomentChapters.group(shuffled, 15_000, 3, 2_000);
        eq("shuffled still one chapter", 1, r.chapters.size());
        eq("shuffled in", 60_000L, r.chapters.get(0).inMs);
        eq("input not reordered", 80_000L, shuffled.get(0).timelineMs);

        // a chain counts: each gap small even though the whole stretch is long
        r = MomentChapters.group(at(0, 10_000, 20_000, 30_000, 40_000, 50_000), 15_000, 3, 2_000);
        eq("chain is one chapter", 1, r.chapters.size());
        eq("chain out", 52_000L, r.chapters.get(0).outMs);

        // a chapter is never zero length, even with no padding
        r = MomentChapters.group(at(5_000, 5_000, 5_000), 15_000, 3, 0);
        eq("chapter has length", true, r.chapters.get(0).outMs > r.chapters.get(0).inMs);

        // nothing and null never throw
        eq("empty", 0, MomentChapters.group(new ArrayList<>(), 15_000, 3, 2_000).chapters.size());
        eq("null", 0, MomentChapters.group(null, 15_000, 3, 2_000).chapters.size());
        // minCount below 2 is clamped: one moment alone is never a chapter
        r = MomentChapters.group(at(1_000), 15_000, 1, 2_000);
        eq("one moment is a mark", 1, r.loose.size());

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
