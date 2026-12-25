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

    private static boolean near(int c, int r, int g, int b) {
        return Math.abs(android.graphics.Color.red(c) - r) < 25 && Math.abs(android.graphics.Color.green(c) - g) < 25
                && Math.abs(android.graphics.Color.blue(c) - b) < 25;
    }

    @Test
    public void takeOffTheWalksPicture() {
        look.step("remove-the-test-picture", () -> {
            ProjectStorage storage = new ProjectStorage(Look.app());
            File json = new File(storage.projectDir(PROJECT), ProjectStorage.PROJECT_FILE);
            if (!json.isFile()) throw new AssertionError("no project file");
            // the walk's last save was 00:55:05 on the phone; anything later is someone's edit: hands off
            java.util.Calendar walk = java.util.Calendar.getInstance();
            walk.set(2026, java.util.Calendar.DECEMBER, 25, 0, 55, 10);
            look.info("project file written " + new java.util.Date(json.lastModified()));
            if (json.lastModified() > walk.getTimeInMillis()) {
                throw new AssertionError("the project was edited after the walk; nothing changed");
            }
            byte[] was = java.nio.file.Files.readAllBytes(json.toPath());
            File keep = new File(Look.app().getFilesDir(), "TEST-restore-before-" + PROJECT + ".json");
            java.nio.file.Files.write(keep.toPath(), was);
            java.nio.file.Files.write(new File(look.dir, "before.json").toPath(), was);
            if (!java.util.Arrays.equals(was, java.nio.file.Files.readAllBytes(keep.toPath()))) {
                throw new AssertionError("the copy does not match; nothing changed");
            }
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
            File copy = new File(android.net.Uri.parse(String.valueOf(ours.getImageUri())).getPath());
            android.graphics.Bitmap b = android.graphics.BitmapFactory.decodeFile(copy.getPath());
            // the walk's picture: a yellow disc in the middle of a blue field
            if (b == null || !near(b.getPixel(b.getWidth() / 2, b.getHeight() / 2), 250, 200, 40)
                    || !near(b.getPixel(4, 4), 20, 110, 190)) {
                throw new AssertionError("that picture is not the walk's test image; nothing changed");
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
            if (copy.getName().equals(COPY) && copy.exists()) look.info("copied picture deleted: " + copy.delete());
            try {
                java.nio.file.Files.write(new File(look.dir, "after.json").toPath(),
                        java.nio.file.Files.readAllBytes(json.toPath()));
            } catch (java.io.IOException e) {
                throw new AssertionError(e);
            }
            FaditorProject again = storage.load(PROJECT);
            look.info("after: overlays " + again.getTimeline().getTextOverlays().size()
                    + ", lanes " + again.getTimeline().getExtraLayerTracks().size()
                    + ", clips " + again.getTimeline().getClipCount());
        });
    }
}
