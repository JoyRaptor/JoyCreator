package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.fragment.app.Fragment;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 12-11 (Fold, queue 355): a project whose clips are missing opens the Media Catalog by itself, and the "N files are
 * missing" report then opened ON TOP of it, covering the catalog's Relink row. In the real editor, a TEST project with
 * three clips whose files are gone: the catalog must be open and the report must be held back, never shown over it.
 *
 * <p>Fail-first (12-11): with the hold-back in FaditorEditorActivity.showIntegrityWarning taken out, the report is shown
 * over the catalog ("shown expected 0 but was 1"; fault branch claude/happy-pike-relink-cover-fault).</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StudioMissingReportTest {

    @Test public void theMissingFilesReportDoesNotCoverTheMediaCatalog() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        ProjectStorage storage = new ProjectStorage(app);
        FaditorProject p = new FaditorProject("TEST missing report");
        for (String n : new String[]{"a", "b", "c"}) {
            File gone = new File(app.getCacheDir(), "TEST_gone_" + n + ".mp4");
            //noinspection ResultOfMethodCallIgnored
            gone.delete();
            Clip c = new Clip(Uri.fromFile(gone), 2000);
            c.setOutPointMs(1900);
            p.getTimeline().addClip(c);
        }
        assertTrue("the project saves", storage.save(p));

        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId());
        File dir = MotionEmu.dir("missing-report");
        try (ActivityScenario<FaditorEditorActivity> sc = ActivityScenario.launch(it)) {
            AtomicReference<FaditorEditorActivity> ed = new AtomicReference<>();
            sc.onActivity(ed::set);
            FaditorEditorActivity a = ed.get();
            // the report is posted 1.5 s after the integrity scan; give both ample time
            Thread.sleep(9000);
            MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(dir, "1-opened.png"));
            boolean[] catalogUp = new boolean[1];
            int[] shown = new int[1], held = new int[1];
            MotionEmu.ins().runOnMainSync(() -> {
                Fragment f = a.getSupportFragmentManager().findFragmentByTag("relink_catalog");
                catalogUp[0] = f != null && f.isAdded();
                shown[0] = (Integer) field(a, "integrityWarningsShown");
                held[0] = (Integer) field(a, "integrityWarningsHeld");
            });
            assertTrue("the Media Catalog opened by itself for the missing clips", catalogUp[0]);
            assertEquals("the missing-files report was shown over the catalog: shown", 0, shown[0]);
            assertEquals("the report was held back once", 1, held[0]);
        }
    }

    private static Object field(FaditorEditorActivity a, String name) {
        try {
            Field f = FaditorEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(a);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("could not read " + name, e);
        }
    }
}
