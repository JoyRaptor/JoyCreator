import com.fadcam.ui.faditor.export.ExportProfilePlan;
import com.fadcam.ui.faditor.model.ExportSettings.Quality;

/** Low-bandwidth export asks for H.264 Baseline (STU-G8); other qualities keep the default. */
public class ExportProfilePlanTest {
    static int failed = 0, passed = 0;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL " + n); } }
    public static void main(String[] a) {
        check("Low asks for Baseline", ExportProfilePlan.wantsBaseline(Quality.LOW));
        check("Medium keeps default", !ExportProfilePlan.wantsBaseline(Quality.MEDIUM));
        check("High keeps default", !ExportProfilePlan.wantsBaseline(Quality.HIGH));
        check("no quality keeps default", !ExportProfilePlan.wantsBaseline(null));
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
