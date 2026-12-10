import com.fadcam.ui.faditor.ai.BRollPlaces;
import java.io.File;

/** SH1-d: the B-roll bucket's places with and without all-files access (the REAL BRollPlaces). */
public class BRollPlacesTest {
    static int pass, fail;
    static void check(String what, boolean ok) { if (ok) { pass++; System.out.println("PASS  " + what); } else { fail++; System.out.println("FAIL  " + what); } }
    public static void main(String[] a) {
        File assets = new File("/storage/emulated/0/Pictures/Joy Creator/assets"), app = new File("/data/user/0/x/files");
        // the old all-files path is kept exactly
        check("with all-files access the tags stay beside the assets", BRollPlaces.tagFile(true, assets, app).equals(new File(assets, ".broll_tags.json")));
        check("with all-files access the bucket is the Pictures folder only", !BRollPlaces.addJoyFolder(true, false));
        // the Play build
        check("without it the tags go to the app's own storage (Android refuses a .json in Pictures)",
                BRollPlaces.tagFile(false, assets, app).getParentFile().equals(app));
        check("without it the Joy Creator folder's pictures and videos join the bucket", BRollPlaces.addJoyFolder(false, false));
        check("never a folder walk on the main thread", !BRollPlaces.addJoyFolder(false, true));
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
