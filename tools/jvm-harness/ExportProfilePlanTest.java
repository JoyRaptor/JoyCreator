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
        check("1080p encodes at full speed", ExportProfilePlan.encoderPerf(1920L * 1080).equals("240,0"));
        check("an upright 1088-line film too", ExportProfilePlan.encoderPerf(1088L * 1920).equals("240,0"));
        check("4K leaves room for the decoders", ExportProfilePlan.encoderPerf(3840L * 2160).equals("x,1"));
        check("so does 1440p", ExportProfilePlan.encoderPerf(2560L * 1440).equals("x,1"));
        check("so does a film that cannot be measured", ExportProfilePlan.encoderPerf(0).equals("x,1"));
        System.out.println(passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
