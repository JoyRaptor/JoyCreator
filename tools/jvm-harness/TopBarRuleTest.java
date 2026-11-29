import com.fadcam.ui.faditor.tools.TopBarRule;

/** UI-TOPBAR placement rule: phone upright keeps the bar; every other case moves the controls into the play row. */
public class TopBarRuleTest {
    static int fails = 0;
    static void eq(boolean want, boolean got, String what) {
        if (want != got) { fails++; System.out.println("FAIL  " + what + ": wanted " + want + ", got " + got); }
        else System.out.println("PASS  " + what);
    }
    public static void main(String[] a) {
        eq(false, TopBarRule.inPlayRow(411, true), "Note 9 upright: the bar stays as it is");
        eq(true, TopBarRule.inPlayRow(411, false), "Note 9 on its side: controls in the play row");
        eq(true, TopBarRule.inPlayRow(800, true), "tablet upright: controls in the play row");
        eq(true, TopBarRule.inPlayRow(800, false), "tablet on its side: controls in the play row");
        eq(false, TopBarRule.inPlayRow(599, true), "just under 600 dp upright is still a phone");
        eq(true, TopBarRule.inPlayRow(600, true), "exactly 600 dp upright is a tablet");
        eq(true, TopBarRule.titleMaxDp(411) < TopBarRule.titleMaxDp(1000), "the title gets less room on a narrow screen");
        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
