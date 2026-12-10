import com.fadcam.ui.faditor.sprite.ReloadBenchJudge;

/** W1-P063 device check's verdict (SpriteLabBenchActivity): PASS only with the Joybot change AND the edit on show. */
public class SpriteLabBenchJudgeTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }

    public static void main(String[] a) {
        check("pivot the job set is on show", ReloadBenchJudge.joybotVisible(0.2f, 0.3f, 0.2f, 0.3f));
        check("old pivot (no reload) is not", !ReloadBenchJudge.joybotVisible(0.2f, 0.3f, 0.5f, 1f));
        check("one axis off is not", !ReloadBenchJudge.joybotVisible(0.2f, 0.3f, 0.2f, 0.35f));
        check("pinned ghost kept", ReloadBenchJudge.editSurvived("pin", 0, null, "x"));
        check("pinned ghost lost (back to -1)", !ReloadBenchJudge.editSurvived("pin", -1, null, "x"));
        check("typed name kept", ReloadBenchJudge.editSurvived("name", -1, "TEST n", "TEST n"));
        check("typed name lost to the old one", !ReloadBenchJudge.editSurvived("name", -1, "TEST n", "TEST bench sheet (agent)"));
        check("unknown edit never passes", !ReloadBenchJudge.editSurvived("other", 3, "a", "a"));
        check("both: PASS", "PASS".equals(ReloadBenchJudge.verdict(true, true)));
        check("no reload (fault noreload): FAIL", "FAIL".equals(ReloadBenchJudge.verdict(false, true)));
        check("edit lost (fault stalejob): FAIL", "FAIL".equals(ReloadBenchJudge.verdict(true, false)));
        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
