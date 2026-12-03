import com.fadcam.ui.faditor.markers.AutoMarkMapper.Mark;
import com.fadcam.ui.faditor.markers.MomentChapters;

import java.util.ArrayList;
import java.util.List;

/** Auto-markers: clusters of moments become chapter regions. Run: bash tools/jvm-harness/run-momentchapters.sh */
public class MomentChaptersTest {
    static int pass, fail;

    static void eq(String name, Object want, Object got) {
        if (String.valueOf(want).equals(String.valueOf(got))) pass++;
        else { fail++; System.out.println("FAIL  " + name + ": want " + want + " got " + got); }
    }

    static List<Mark> at(long... ms) {
        List<Mark> l = new ArrayList<>();
        for (long t : ms) l.add(new Mark(t, "m"));
        return l;
    }

    public static void main(String[] x) {
        // two bursts: 10-14 s (3 moments) and 60-66 s (3 moments), one stray at 35 s
        List<MomentChapters.Chapter> c = MomentChapters.group(at(10_000, 12_000, 14_000, 35_000, 60_000, 63_000, 66_000), 8_000, 3, 1_000, 200_000);
        eq("two chapters, stray left out", 2, c.size());
        eq("first starts a second before the first moment", 9_000L, c.get(0).inMs);
        eq("first ends a second after the last moment", 15_000L, c.get(0).outMs);
        eq("first counts 3", 3, c.get(0).count);
        eq("second", 59_000L + "-" + 67_000L, c.get(1).inMs + "-" + c.get(1).outMs);
        eq("names are numbered", "Chapter 1,Chapter 2", c.get(0).name + "," + c.get(1).name);

        // input in any order gives the same answer
        List<Mark> shuffled = at(66_000, 10_000, 63_000, 14_000, 60_000, 12_000, 35_000);
        eq("order does not matter", 2, MomentChapters.group(shuffled, 8_000, 3, 1_000, 200_000).size());

        // padding never leaves the project
        c = MomentChapters.group(at(200, 1_000, 1_500), 5_000, 3, 1_000, 2_000);
        eq("clamped to start", 0L, c.get(0).inMs);
        eq("clamped to end", 2_000L, c.get(0).outMs);

        // a gap exactly equal to the limit still joins
        eq("gap at the limit joins", 1, MomentChapters.group(at(0, 8_000, 16_000), 8_000, 3, 0, 100_000).size());
        // too few moments: no chapter; empty and bad input never throw
        eq("two moments are not a chapter", 0, MomentChapters.group(at(1_000, 2_000), 8_000, 3, 0, 100_000).size());
        eq("empty", 0, MomentChapters.group(new ArrayList<>(), 8_000, 3, 0, 100_000).size());
        eq("null", 0, MomentChapters.group(null, 8_000, 3, 0, 100_000).size());

        // a chapter that already exists is not added twice
        List<MomentChapters.Chapter> two = MomentChapters.group(at(10_000, 12_000, 14_000), 8_000, 3, 1_000, 200_000);
        List<long[]> existing = new ArrayList<>();
        existing.add(new long[] {9_500, 15_200});
        eq("overlapping existing region hides it", 0, MomentChapters.withoutExisting(two, existing).size());
        existing.clear(); existing.add(new long[] {40_000, 50_000});
        eq("a far region does not", 1, MomentChapters.withoutExisting(two, existing).size());

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
