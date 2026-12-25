package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * One-off, 12-25: the repair of "Agent transitions test" left the app a second version, kept as its own project, still
 * carrying the walk's test picture. That one (by its exact name AND that picture) goes to the app's Trash; anything
 * that does not match both is left alone. The original must still open.
 */
@RunWith(AndroidJUnit4.class)
public final class ReturningCopyTest {
    private static final String NAME = "Agent transitions test (other device 2026-12-25 02.01)";
    private static final String ORIGINAL = "aea2cb31-ff07-44b0-b2a9-c8cded295707";

    private final Look look = new Look("returning-copy");

    @Test
    public void binTheExtraCopy() {
        look.step("the-extra-copy-to-trash", () -> {
            ProjectStorage storage = new ProjectStorage(Look.app());
            List<String> hits = new ArrayList<>();
            for (ProjectStorage.ProjectSummary s : storage.listProjects()) {
                if (NAME.equals(s.name) && !ORIGINAL.equals(s.id)) hits.add(s.id);
            }
            if (hits.size() != 1) throw new AssertionError(hits.size() + " projects have that name; nothing changed");
            FaditorProject p = storage.load(hits.get(0));
            boolean ours = false;
            for (TextOverlayItem i : p.getTimeline().getTextOverlays()) ours |= walksPicture(i);
            look.info("copy " + hits.get(0) + ", overlays " + p.getTimeline().getTextOverlays().size()
                    + ", holds the walk's picture: " + ours);
            if (!ours) throw new AssertionError("it does not hold the walk's picture; nothing changed");
            look.info("moved to the app's Trash: " + storage.delete(hits.get(0)));
        });
        look.step("the-original-still-opens", () -> {
            FaditorProject p = new ProjectStorage(Look.app()).load(ORIGINAL);
            if (p == null) throw new AssertionError("the original did not load");
            look.info("original '" + p.getName() + "', clips " + p.getTimeline().getClipCount()
                    + ", overlays " + p.getTimeline().getTextOverlays().size());
        });
    }

    /** A yellow disc in the middle of a blue field. */
    private static boolean walksPicture(TextOverlayItem i) {
        String uri = i.getImageUri();
        if (uri == null) return false;
        // the copy's file name is the one the app logged when the walk put the picture in
        if (uri.endsWith("1860b2e2-5cca-403a-8a9b-ddb5d3272a67.jpg")) return true;
        String path = android.net.Uri.parse(uri).getPath();
        android.graphics.Bitmap b = path == null ? null : android.graphics.BitmapFactory.decodeFile(path);
        return b != null && near(b.getPixel(b.getWidth() / 2, b.getHeight() / 2), 250, 200, 40)
                && near(b.getPixel(4, 4), 20, 110, 190);
    }

    private static boolean near(int c, int r, int g, int b) {
        return Math.abs(android.graphics.Color.red(c) - r) < 25 && Math.abs(android.graphics.Color.green(c) - g) < 25
                && Math.abs(android.graphics.Color.blue(c) - b) < 25;
    }
}
