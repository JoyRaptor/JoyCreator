import com.fadcam.ui.faditor.model.FaditorProject;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;

/** STU-maskwhere: compiled by run-vizmask.sh against the app as it was before a visualizer could carry a mask: it opens such a project read-only. */
public class VisualizerMaskOlderAppTest extends WorkLossStorageTest {

    public static void main(String[] args) throws Exception {
        root = new File(args[0]);
        File file = new File(projectDir(args[1]), "project.json");
        byte[] before = Files.readAllBytes(file.toPath());
        FaditorProject p = storage().load(args[1]);
        check(p != null && p.getTimeline().getWaveformOverlays().size() == 1, "older app: the project opens, with its visualizer");
        check(p != null && p.isLoadedFromNewerVersion(), "older app: read-only");
        if (p != null) {
            p.setName("Changed by the older app");
            check(!storage().save(p), "older app: it does not save over it");
        }
        check(Arrays.equals(before, Files.readAllBytes(file.toPath())), "older app: the file is byte for byte as it was");
        System.out.println("VisualizerMaskOlderAppTest: " + passes + " passed, " + fails + " failed");
        if (fails > 0) System.exit(1);
    }
}
