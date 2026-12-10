import com.fadcam.ui.faditor.sprite.SheetReloadDecision;
import com.fadcam.ui.faditor.sprite.SheetReloadDecision.Verdict;

/** P063: SpriteLab coming back after a Joybot job changed the file: reload only when nothing unsaved would be lost. */
public class SheetReloadDecisionTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }

    public static void main(String[] a) {
        check("same file: nothing to do",
                SheetReloadDecision.decide(false, false, "{a}", "{a}") == Verdict.NOTHING);
        check("same file with unsaved edits: nothing to do",
                SheetReloadDecision.decide(false, true, "{a}", "{a}") == Verdict.NOTHING);
        check("Joybot changed the file, nothing unsaved: reload",
                SheetReloadDecision.decide(false, false, "{a}", "{b}") == Verdict.RELOAD);
        check("Joybot changed the file, unsaved edits here: keep mine, never reload over them",
                SheetReloadDecision.decide(false, true, "{a}", "{b}") == Verdict.KEEP_MINE);
        check("a brand-new sheet is not in the file yet: nothing",
                SheetReloadDecision.decide(true, false, "{a}", "{b}") == Verdict.NOTHING);
        check("unreadable file: nothing",
                SheetReloadDecision.decide(false, false, "{a}", null) == Verdict.NOTHING);
        check("no held copy: nothing",
                SheetReloadDecision.decide(false, false, null, "{b}") == Verdict.NOTHING);
        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
