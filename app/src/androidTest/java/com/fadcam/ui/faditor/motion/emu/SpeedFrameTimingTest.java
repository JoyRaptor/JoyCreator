package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;

/**
 * STU-8af: a one-frame export of a sped-up clip is the film frame the preview shows. On 12-16 a 2x loop paused on
 * film frame 60 exported frame 58 (emulator run 49823052294): two film frames, one output frame at 2x.
 *
 * <p>The film's block moves 8 px a frame, so its left edge tells the film frame. Each case renders the export's
 * frame where the film is at 1340 ms (frame 40.2: nearest frame 40; 1350 ms is a tie the frame grabber gives to 41): at 1x, at 2x, and at 2x in
 * the sixth pass of a loop (behind a long lead, as in the field report).</p>
 */
@RunWith(AndroidJUnit4.class)
public final class SpeedFrameTimingTest {

    @Test public void aSpedUpClipExportsTheFilmFrameThePreviewShows() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-speed-frame.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 60);
        File dir = MotionEmu.dir("speed-frame");
        StringBuilder line = new StringBuilder("speed-frame:");
        boolean ok = true;
        // name, speed, loop passes after, editor ms of film 1340 ms
        // name, speed, loop passes after, editor ms, film frame wanted. The last three are EXACT frame starts (film
        // 1200 ms = frame 36): the preview shows that frame there; the field case (STU-8af, 12-16) paused on one.
        Object[][] cases = {
                {"1x", 1.0f, 0, 1340L, 40},
                {"2x", 2.0f, 0, 670L, 40},
                {"2x-loop-pass6", 2.0f, 6, 5L * 900L + 670L, 40},
                {"1x-frame-start", 1.0f, 0, 1200L, 36},
                {"2x-frame-start", 2.0f, 0, 600L, 36},
                {"2x-loop-pass6-frame-start", 2.0f, 6, 5L * 900L + 600L, 36},
        };
        for (Object[] k : cases) {
            String name = (String) k[0];
            float speed = (Float) k[1];
            int passes = (Integer) k[2];
            long at = (Long) k[3];
            int want = (Integer) k[4];
            FaditorProject p = new FaditorProject("motion-emu-speed-frame-" + name);
            Clip c = new Clip(Uri.fromFile(film), 2000);
            c.setOutPointMs(1800);
            c.setAudioMuted(true);
            c.setSpeedMultiplier(speed);
            if (passes > 0) {
                c.setLoopMode(Clip.LOOP_MODE_NORMAL);
                c.setLoopAfterMs(passes * 900L);
            }
            p.getTimeline().addClip(c);
            Bitmap b = MotionFootageTransitionTest.render(app, p, at);
            MotionEmu.save(b, new File(dir, name + ".png"));
            int got = frameOf(b);
            line.append(' ').append(name).append(" at ").append(at).append(" ms: frame ").append(got)
                    .append(got == want ? "" : " (wanted " + want + ")").append(';');
            ok &= got == want;
        }
        MotionEmu.log(line.toString());
        assertTrue("each case exports the film frame the preview shows: " + line, ok);
    }

    /** The film frame from the block's left edge (x = 20 + 8 frame at 640 wide), -1 if not found. */
    static int frameOf(Bitmap b) {
        int y = Math.round(180f * b.getHeight() / 360f);
        for (int x = 0; x < b.getWidth(); x++) {
            int px = b.getPixel(x, y);
            int m = Math.max((px >> 16) & 255, Math.max((px >> 8) & 255, px & 255));
            if (m < 30 || m > 200) {
                float filmX = x * 640f / b.getWidth();
                return Math.round((filmX - 20f) / 8f);
            }
        }
        return -1;
    }
}
