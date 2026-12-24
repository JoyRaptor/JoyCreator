package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.activity;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.field;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.invoke;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.onMain;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.open;
import static com.fadcam.ui.faditor.motion.emu.StudioSoundOnlyTest.shot;

import static org.junit.Assert.assertEquals;

import android.net.Uri;
import android.view.View;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.markers.MarkerWorkspace;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/** The "3 marks" stepper over the preview steps aside while a drawer lies where it is, and comes back with the drawer closed. */
@RunWith(AndroidJUnit4.class)
public final class StudioMarksChipTest {
    private FaditorEditorActivity a;

    @Test public void theMarksChipStepsAsideForADrawer() throws Exception {
        File film = new File(MotionEmu.ins().getTargetContext().getCacheDir(), "TEST_marks_film.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 180);
        FaditorProject p = new FaditorProject("TEST-marks-chip");
        p.getTimeline().addClip(new Clip(Uri.fromFile(film), 6000));
        try (ActivityScenario<FaditorEditorActivity> sc = open(p)) {
            a = activity(sc);
            Thread.sleep(5000);
            onMain(() -> {
                MarkerWorkspace.State s = ((MarkerWorkspace.State) field(a, "markerState")).copy();
                for (int i = 1; i <= 3; i++) s.points.add(new MarkerWorkspace.Point("TEST " + i, i * 1500L, i - 1));
                invoke(a, "changeMarkerState", new Class<?>[]{MarkerWorkspace.State.class, String.class}, s, "TEST");
                invoke(a, "refreshRegionChip", new Class<?>[0]);
            });
            Thread.sleep(1500);
            shot(p, "1-closed");
            assertEquals("shown with nothing open", View.VISIBLE, chip());
            onMain(() -> invoke(a, "showCaptionDrawer", new Class<?>[]{boolean.class}, true));
            Thread.sleep(2000);
            shot(p, "2-short-drawer");
            assertEquals("a short drawer does not reach it", View.VISIBLE, chip());
            onMain(() -> invoke(a, "showCaptionDrawer", new Class<?>[]{boolean.class}, false));
            Thread.sleep(1000);
            onMain(() -> invoke(a, "addAdjustmentLayer", new Class<?>[0]));
            Thread.sleep(2000);
            onMain(() -> {   // as tall as a long drawer on a small phone: down over the stepper's place
                View d = (View) field(a, "objectDrawer"), c = (View) field(a, "regionChip");
                int[] top = new int[2], at = new int[2];
                d.getLocationOnScreen(top);
                c.getLocationOnScreen(at);
                d.setMinimumHeight(at[1] + c.getHeight() - top[1]);
            });
            Thread.sleep(1000);
            shot(p, "3-long-drawer");
            assertEquals("not on top of the drawer", View.INVISIBLE, chip());
            onMain(() -> invoke(a, "refreshRegionChip", new Class<?>[0]));   // a mark added meanwhile
            Thread.sleep(500);
            assertEquals("still not", View.INVISIBLE, chip());
            onMain(() -> ((com.fadcam.ui.faditor.tools.ObjectDrawer) field(a, "objectDrawer")).hide());
            Thread.sleep(2000);
            shot(p, "4-closed-again");
            assertEquals("back when the drawer is closed", View.VISIBLE, chip());
        }
    }

    private int chip() {
        int[] v = new int[1];
        onMain(() -> v[0] = ((View) field(a, "regionChip")).getVisibility());
        return v[0];
    }
}
