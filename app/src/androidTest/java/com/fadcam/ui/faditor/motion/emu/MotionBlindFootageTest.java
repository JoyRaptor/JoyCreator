package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.motion.MotionShutter;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;

/**
 * STU-7c: the footage half of the blind A/B corpus. Each shot is a 30 fps clip made from a
 * high-speed recording whose converged reference frames already exist off the device (180
 * degree, centred shutter, averaged from the 240/480 fps frames). This renders Studio's export
 * frame of the same clip with footage motion blur on (Natural: 180 degrees, centred) at the
 * frame with the most motion, plus the sharp frame for a sanity read.
 *
 * <p>The clips are private and never in the repo: the runner pushes them to the app's external
 * files folder ({@code stu7c-footage/<shot>.mp4}) and deletes them after. A missing clip skips.
 * Pictures: files/motion-emu/blind-footage/{@code <shot>-studio.png}.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionBlindFootageTest {

    /** Shot, and the 1-based reference frame with the most motion (picked off the device). */
    private static final Object[][] SHOTS = {
            {"close-running-480", 2},
            {"foreground-crossing-240", 10},
            {"indoor-arm-240", 3},
            {"raised-arm-480", 4},
            {"street-run-240", 13},
            {"wide-crossing-240", 9},
    };

    @Test public void footageShots() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File in = new File(app.getExternalFilesDir(null), "stu7c-footage");
        Assume.assumeTrue("SKIPPED: needs the private clips, pushed by hand", new File(in, "street-run-240.mp4").isFile());
        File dir = MotionEmu.dir("blind-footage");
        int made = 0;
        for (Object[] s : SHOTS) {
            String shot = (String) s[0];
            int ref = (Integer) s[1];
            File clip = new File(in, shot + ".mp4");
            if (!clip.isFile()) { MotionEmu.log("blind-footage " + shot + ": clip missing"); continue; }
            long dur = durationMs(clip);
            long at = Math.round((ref - 1) * 1000.0 / 30.0);
            Bitmap studio = MotionFootageTransitionTest.render(app, project(clip, dur, shot, true), at);
            Bitmap sharp = MotionFootageTransitionTest.render(app, project(clip, dur, shot, false), at);
            MotionEmu.save(studio, new File(dir, shot + "-studio.png"));
            MotionEmu.save(sharp, new File(dir, shot + "-sharp.png"));
            double moved = MotionFootageTransitionTest.differs(studio, sharp);
            MotionEmu.log(String.format(Locale.US, "blind-footage %s frame %d at %d ms (clip %d ms, %dx%d): studio vs sharp %.2f%%",
                    shot, ref, at, dur, studio.getWidth(), studio.getHeight(), moved * 100));
            made++;
        }
        assertTrue("every shot rendered (" + made + " of " + SHOTS.length + ")", made == SHOTS.length);
    }

    private static long durationMs(File f) throws Exception {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(f.getPath());
            return Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        } finally {
            m.release();
        }
    }

    private static FaditorProject project(File clip, long dur, String shot, boolean blur) {
        FaditorProject p = new FaditorProject("motion-emu-blind-" + shot + (blur ? "" : "-sharp"));
        Clip c = new Clip(Uri.fromFile(clip), dur);
        c.setAudioMuted(true);
        c.setRigidMotionBlurEnabled(true);
        c.setRigidMotionShutter(MotionShutter.Controls.NATURAL);
        p.getTimeline().addClip(c);
        p.setMotionBlurEnabled(blur);
        return p;
    }
}
