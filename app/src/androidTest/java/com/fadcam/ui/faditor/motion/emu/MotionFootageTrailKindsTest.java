package com.fadcam.ui.faditor.motion.emu;

import static com.fadcam.ui.faditor.motion.emu.MotionFootageTrailTest.CAPTURE_US;
import static com.fadcam.ui.faditor.motion.emu.MotionFootageTrailTest.TRAIL;
import static com.fadcam.ui.faditor.motion.emu.MotionFootageTrailTest.exportHasTrail;
import static com.fadcam.ui.faditor.motion.emu.MotionFootageTrailTest.pct;
import static com.fadcam.ui.faditor.motion.emu.MotionFootageTrailTest.previewParity;
import static com.fadcam.ui.faditor.motion.emu.MotionFootageTrailTest.project;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;

import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TestName;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * The long trail of {@link MotionFootageTrailTest} on a cropped clip and in a clip's loops, measured and judged by its rules.
 * A class of its own for the time a class may take on the cloud's emulator.
 */
@RunWith(AndroidJUnit4.class)
public final class MotionFootageTrailKindsTest {

    @BeforeClass public static void warmUp() { MotionFootageTrailTest.warmUp(); }

    @Rule public final TestName name = new TestName();

    @Before public void begins() { MotionFootageTrailTest.begins(name.getMethodName()); }

    @AfterClass public static void notAllBySecondTries() { MotionFootageTrailTest.secondTries(); }

    @Test public void theWarmUpGetsThrough() { MotionFootageTrailTest.warmedUp(); }

    /**
     * A cropped clip (4:3 out of the 16:9 film): the trail is gathered on the whole frame and
     * cropped after, in both routes, so the preview still matches the export.
     */
    @Test public void aCroppedFootageTrailMatchesItsExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("footage-trail-crop");
        java.util.function.Consumer<Clip> crop = c -> c.setCropPreset("4:3");
        exportHasTrail(app, dir, film, crop, CAPTURE_US / 1000 + 1);
        previewParity(app, dir, "crop ", film, crop, 300, CAPTURE_US);
    }

    /**
     * A NORMAL loop after the clip: its second pass replays the film with its own clock and
     * fences, so the trail restarts at the loop seam and, 1.2 s into the pass, reaches its
     * eight frames again, in the preview as in the export.
     */
    @Test public void aLoopedFootageTrailMatchesItsExport() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("footage-trail-loop");
        java.util.function.Consumer<Clip> loop = c -> {
            c.setLoopMode(Clip.LOOP_MODE_NORMAL);
            c.setLoopAfterMs(1900);
        };
        long passUs = 1_900_000 + CAPTURE_US;   // 1.2 s into the loop's second pass
        exportHasTrail(app, dir, film, loop, passUs / 1000 + 1);
        previewParity(app, dir, "loop ", film, loop, 1_900 + 300, passUs);
    }

    /**
     * STU-7o: a PING-PONG loop after the clip. Its leg after the clip plays the clip's reversed
     * copy (the block slides back), and 1.2 s into that leg the trail reaches its eight frames
     * on that copy, in the preview as in the export. Before 12-16 every leg of a ping-pong loop
     * stayed sharp, so the export check fails on that code (trail and one frame both sharp).
     */
    @Test public void aPingPongBackwardLegTrailMatchesItsExport() throws Exception {
        org.junit.Assume.assumeFalse("SKIPPED: reverse bakes need an arm64 device",
                android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-trail-slide.mp4");
        MotionFootageTransitionTest.film(film);
        File dir = MotionEmu.dir("footage-trail-pingpong");
        java.util.function.Consumer<Clip> pingPong = c -> {
            c.setLoopMode(Clip.LOOP_MODE_PING_PONG);
            c.setLoopAfterMs(1900);
        };
        Clip c = project(film, TRAIL, true, pingPong).getTimeline().getClips().get(0);
        assertNotNull("the reversed copy bakes", new com.fadcam.ui.faditor.export.ReversedSegmentCache(app)
                .bakeSync(c.getSourceUri(), film, c.getInPointMs(), c.getOutPointMs()));
        long legUs = 1_900_000 + CAPTURE_US;   // 1.2 s into the backward leg
        Bitmap sharp = MotionFootageTrailTest.render(app, project(film, 360, false, pingPong), legUs / 1000 + 1);
        Bitmap one = MotionFootageTrailTest.render(app, project(film, 360, true, pingPong), legUs / 1000 + 1);
        double oneVsSharp = MotionFootageTransitionTest.differs(one, sharp);
        MotionEmu.log("footage-trail-pingpong export at " + (legUs / 1000 + 1) + " ms: one frame vs sharp " + pct(oneVsSharp) + "%");
        assertTrue("the backward leg's export blurs at all: one frame vs sharp " + pct(oneVsSharp) + "%",
                oneVsSharp > 0.005);
        exportHasTrail(app, dir, film, pingPong, legUs / 1000 + 1);
        previewParity(app, dir, "ping-pong ", film, pingPong, 1_900 + 300, legUs);
    }
}
