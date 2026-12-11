package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import androidx.fragment.app.Fragment;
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

        // Started directly and found through the lifecycle monitor, never through ActivityScenario: the report's Joybot
        // always animates, so with the report up the main thread never goes idle and anything that waits for idle
        // (ActivityScenario.onActivity / close) hangs instead of failing (fail-first run 12-11).
        Intent it = new Intent(app, FaditorEditorActivity.class)
                .putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, p.getId())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        app.startActivity(it);
        File dir = MotionEmu.dir("missing-report");
        FaditorEditorActivity a = null;
        for (int i = 0; i < 40 && a == null; i++) {
            Thread.sleep(250);
            AtomicReference<FaditorEditorActivity> found = new AtomicReference<>();
            MotionEmu.ins().runOnMainSync(() -> {
                for (android.app.Activity x : androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)) {
                    if (x instanceof FaditorEditorActivity) found.set((FaditorEditorActivity) x);
                }
            });
            a = found.get();
        }
        assertTrue("the editor opened", a != null);
        final FaditorEditorActivity ed = a;
        try {
            // the report is posted 1.5 s after the integrity scan; wait until it was shown or held, at most 15 s
            int[] shown = new int[1], held = new int[1];
            boolean[] catalogUp = new boolean[1];
            for (int i = 0; i < 60; i++) {
                Thread.sleep(250);
                MotionEmu.ins().runOnMainSync(() -> {
                    Fragment f = ed.getSupportFragmentManager().findFragmentByTag("relink_catalog");
                    catalogUp[0] = f instanceof androidx.fragment.app.DialogFragment && f.isAdded()
                            && ((androidx.fragment.app.DialogFragment) f).getDialog() != null
                            && ((androidx.fragment.app.DialogFragment) f).getDialog().isShowing();
                    shown[0] = (Integer) field(ed, "integrityWarningsShown");
                    held[0] = (Integer) field(ed, "integrityWarningsHeld");
                });
                if (shown[0] + held[0] > 0) break;
            }
            Thread.sleep(800);
            MotionEmu.save(MotionEmu.ins().getUiAutomation().takeScreenshot(), new File(dir, "1-opened.png"));
            assertTrue("the Media Catalog is open AND on screen (its window showing) for the missing clips", catalogUp[0]);
            assertEquals("the missing-files report was shown over the catalog: shown", 0, shown[0]);
            assertEquals("the report was held back once", 1, held[0]);
        } finally {
            MotionEmu.ins().runOnMainSync(ed::finish);
            Thread.sleep(1500);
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
