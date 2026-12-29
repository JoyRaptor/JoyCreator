import com.fadcam.ui.faditor.model.FaditorProject;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

/**
 * P122: run-wikicard.sh compiles this against the model and storage as they were BEFORE the card existed, and gives it the
 * folder in which WikiCardTest saved a project with a card. That app must open it read-only and leave the file alone.
 */
public class WikiOlderAppTest extends WorkLossStorageTest {

    public static void main(String[] args) throws Exception {
        root = new File(args[0]);
        String id = args[1];
        File file = new File(projectDir(id), "project.json");
        byte[] before = Files.readAllBytes(file.toPath());
        FaditorProject p = storage().load(id);
        check(p != null && p.getTimeline().getTextOverlays().size() == 5, "older app: the project opens, with every part of the card");
        check(p != null && p.isLoadedFromNewerVersion(), "older app: read-only");
        if (p != null) {
            p.setName("Changed by the older app");
            check(!storage().save(p), "older app: it does not save over it");
        }
        check(Arrays.equals(before, Files.readAllBytes(file.toPath())), "older app: the file is byte for byte as it was");
        System.out.println("WikiOlderAppTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
