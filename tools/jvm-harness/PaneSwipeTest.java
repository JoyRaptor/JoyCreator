import com.fadcam.ui.faditor.sprite.PaneSwipe;

/** P060: a sideways swipe turns SpriteLab's pane; a scroll, a slow drag, a short flick or an end-stop never does. */
public class PaneSwipeTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }
    static final String[] O = {"slice", "play", "clips", "out"};
    static final float MIN = 150f;

    static String t(String cur, float dx, float dy, long ms) { return PaneSwipe.target(O, cur, dx, dy, ms, MIN); }

    public static void main(String[] a) {
        check("swipe left goes to the next pane", "play".equals(t("slice", -300, 10, 200)));
        check("swipe right goes to the previous pane", "slice".equals(t("play", 300, -10, 200)));
        check("swipe left from the last pane stays", t("out", -300, 0, 200) == null);
        check("swipe right from the first pane stays", t("slice", 300, 0, 200) == null);
        check("a vertical scroll never turns the page", t("play", -40, 400, 200) == null);
        check("a diagonal drag (not mostly sideways) stays", t("play", -200, 150, 200) == null);
        check("a short flick stays", t("play", -80, 0, 100) == null);
        check("a slow drag stays", t("play", -300, 0, 2000) == null);
        check("an unknown pane stays", t("nope", -300, 0, 200) == null);
        check("middle panes walk the whole row", "out".equals(t("clips", -300, 0, 200)) && "play".equals(t("clips", 300, 0, 200)));
        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
