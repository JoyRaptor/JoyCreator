import com.fadcam.ui.faditor.sprite.SourcesRail;
import java.util.*;

/** SpriteLab Sources rail: tap greys/restores a merged sheet, long-press ranges, All/None. */
public class SourcesRailTest {
    static int fails = 0;
    static void check(String n, boolean ok) { if (!ok) fails++; System.out.println((ok ? "PASS " : "FAIL ") + n); }
    public static void main(String[] a) {
        List<String> ids = Arrays.asList("a", "b", "c", "d", "e");
        Set<String> on = new HashSet<>();

        SourcesRail.tap(on, ids, "b");
        check("tap lights a grey sheet", on.equals(set("b")));
        SourcesRail.tap(on, ids, "b");
        check("tap again greys it", on.isEmpty());

        SourcesRail.tap(on, ids, "b");
        SourcesRail.rangeTo(on, ids, "b", "d");
        check("range from last tap lights b..d", on.equals(set("b", "c", "d")));

        on.clear();
        SourcesRail.rangeTo(on, ids, "d", "b");
        check("range works backwards", on.equals(set("b", "c", "d")));

        on.clear();
        SourcesRail.rangeTo(on, ids, null, "c");
        check("range with no anchor lights just that one", on.equals(set("c")));

        on.clear();
        SourcesRail.rangeTo(on, ids, "gone", "c");
        check("range from a removed sheet lights just the target", on.equals(set("c")));

        on = set("a", "e", "zzz");
        SourcesRail.all(on, ids);
        check("all lights every sheet", on.equals(set("a", "b", "c", "d", "e")));
        SourcesRail.none(on, ids);
        check("none greys every sheet", on.isEmpty());

        on = set("a", "zzz");
        SourcesRail.prune(on, ids);
        check("prune drops ids no longer in the project", on.equals(set("a")));

        check("colours cycle cyan violet yellow pink", SourcesRail.colourIndex(0) == 0
                && SourcesRail.colourIndex(3) == 3 && SourcesRail.colourIndex(4) == 0
                && SourcesRail.colourIndex(-1) == 0);

        check("summary counts lit of total", SourcesRail.summary(2, 5).equals("2 of 5 sheets")
                && SourcesRail.summary(1, 1).equals("1 of 1 sheet"));
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
    static Set<String> set(String... s) { return new HashSet<>(Arrays.asList(s)); }
}
