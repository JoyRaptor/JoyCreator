package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;

/**
 * One-off repair, 12-25: run 2003 opened a project that was not the walk's and put a test picture on it as a new
 * layer. This takes off exactly that picture (named by the copy the app logged), its new lane if nothing else is on
 * it, and the copied file; anything else in the project is left as it is.
 */
@RunWith(AndroidJUnit4.class)
public final class ReturningRestoreTest {
    private static final String PROJECT = "aea2cb31-ff07-44b0-b2a9-c8cded295707";
    private static final String COPY = "1860b2e2-5cca-403a-8a9b-ddb5d3272a67.jpg";

    private final Look look = new Look("returning-restore");

    @Test
    public void takeOffTheWalksPicture() {
        look.step("remove-the-test-picture", () -> {
            ProjectStorage storage = new ProjectStorage(Look.app());
            FaditorProject p = storage.load(PROJECT);
            if (p == null) throw new AssertionError("the project did not load");
            Timeline t = p.getTimeline();
            look.info("project '" + p.getName() + "', overlays before " + t.getTextOverlays().size()
                    + ", lanes " + t.getExtraLayerTracks().size() + ", clips " + t.getClipCount());
            TextOverlayItem ours = null;
            for (TextOverlayItem i : new ArrayList<>(t.getTextOverlays())) {
                if (String.valueOf(i.getImageUri()).endsWith(COPY)) ours = i;
            }
            if (ours == null) {
                look.info("the test picture is not in the project; nothing changed");
                return;
            }
            String lane = ours.getLayerId();
            t.removeTextOverlay(ours);
            boolean shared = false;
            for (TextOverlayItem i : t.getTextOverlays()) shared |= lane != null && lane.equals(i.getLayerId());
            if (lane != null && !shared && t.getLayerTrackDef(lane) != null
                    && t.getLayerTrackDef(lane).getName().startsWith("Image ")) {
                t.removeLayerTrackDef(lane);
                t.setTrackFlags(lane, null);
            }
            if (!storage.save(p)) throw new AssertionError("the project did not save");
            File copy = new File(android.net.Uri.parse(String.valueOf(ours.getImageUri())).getPath());
            if (copy.getName().equals(COPY) && copy.exists()) look.info("copied picture deleted: " + copy.delete());
            FaditorProject again = storage.load(PROJECT);
            look.info("after: overlays " + again.getTimeline().getTextOverlays().size()
                    + ", lanes " + again.getTimeline().getExtraLayerTracks().size()
                    + ", clips " + again.getTimeline().getClipCount());
        });
    }
}
