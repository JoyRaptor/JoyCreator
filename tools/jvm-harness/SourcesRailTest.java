import com.fadcam.ui.faditor.sprite.SourcesRail;
import java.util.*;

/** SourcesRailTest: the merge-in rail's range select, All, None and Flip, off device. */
public class SourcesRailTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL " + what); } }
    static Set<String> s(String... a) { return new HashSet<>(Arrays.asList(a)); }

    public static void main(String[] x) {
        List<String> order = Arrays.asList("a", "b", "c", "d", "e");

        check(SourcesRail.toggle(s("a"), "b").equals(s("a", "b")), "toggle adds");
        check(SourcesRail.toggle(s("a", "b"), "b").equals(s("a")), "toggle removes");

        check(SourcesRail.range(order, "b", "d", s()).equals(s("b", "c", "d")), "range forward");
        check(SourcesRail.range(order, "d", "b", s()).equals(s("b", "c", "d")), "range backward");
        check(SourcesRail.range(order, "b", "d", s("a")).equals(s("a", "b", "c", "d")), "range keeps others");
        check(SourcesRail.range(order, null, "c", s()).equals(s("c")), "no anchor = just the chip");
        check(SourcesRail.range(order, "zz", "c", s()).equals(s("c")), "stale anchor = just the chip");
        check(SourcesRail.range(order, "c", "zz", s("a")).equals(s("a")), "unknown target changes nothing");

        check(SourcesRail.all(order).equals(s("a", "b", "c", "d", "e")), "all");
        check(SourcesRail.none().isEmpty(), "none");
        check(SourcesRail.flip(order, s("a", "c")).equals(s("b", "d", "e")), "flip");

        // Sheets that left the project drop out of the selection.
        check(SourcesRail.prune(order, s("a", "gone")).equals(s("a")), "prune");

        // Inputs are never changed.
        Set<String> in = s("a");
        SourcesRail.toggle(in, "b"); SourcesRail.range(order, "a", "c", in);
        check(in.equals(s("a")), "inputs untouched");

        System.out.println(fails == 0 ? "SourcesRailTest: all passed" : "SourcesRailTest: " + fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
