import com.fadcam.ui.faditor.sprite.SourceRail;
import java.util.*;

/** The Bake rail's sheet chips: all, none, and range select between two chips. Pure Java. */
public class SourceRailTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }
    static Set<String> set(String... s) { return new HashSet<>(Arrays.asList(s)); }

    public static void main(String[] a) {
        List<String> order = Arrays.asList("a", "b", "c", "d", "e");
        check("toggle adds", SourceRail.toggle(set("a"), "b").equals(set("a", "b")));
        check("toggle removes", SourceRail.toggle(set("a", "b"), "b").equals(set("a")));
        check("all lights every chip", SourceRail.all(order).equals(set("a", "b", "c", "d", "e")));
        check("none clears", SourceRail.none().isEmpty());
        check("range lights b..d from anchor b to d", SourceRail.range(order, "b", "d", true, set("a")).equals(set("a", "b", "c", "d")));
        check("range works backwards", SourceRail.range(order, "d", "b", true, set()).equals(set("b", "c", "d")));
        check("range off greys the span, keeps others",
                SourceRail.range(order, "b", "c", false, set("a", "b", "c", "e")).equals(set("a", "e")));
        check("no anchor: just that chip", SourceRail.range(order, null, "c", true, set()).equals(set("c")));
        check("unknown anchor: just that chip", SourceRail.range(order, "zz", "c", true, set()).equals(set("c")));
        check("unknown target changes nothing", SourceRail.range(order, "a", "zz", true, set("e")).equals(set("e")));
        Set<String> in = set("a"); SourceRail.range(order, "a", "c", true, in);
        check("input set is not mutated", in.equals(set("a")));
        check("tap on a lit chip with range: state follows the tapped chip",
                SourceRail.rangeOn(set("c"), "c") == false && SourceRail.rangeOn(set(), "c") == true);
        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
