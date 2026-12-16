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
 * STU-8ab: a clip that holds its last frame (still loop) holds it in the clip's own shade. The export draws the hold
 * from a still picture of that frame; the picture came out a different grey from the film it was taken from (149
 * against 165 in the 12-15 check), a visible step where the hold starts.
 *
 * <p>Renders the export's frame inside the clip (1.5 s) and inside the hold after it (3.0 s) of a film whose picture
 * never moves (grey stripes, a still checkered block), and compares the two at the background, a stripe and the
 * block's light cell.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StillHoldShadeTest {

    @Test public void aStillLoopHoldsTheLastFrameInItsOwnShade() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "motion-emu-still-shade.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 60, true);
        FaditorProject p = new FaditorProject("motion-emu-still-shade");
        Clip c = new Clip(Uri.fromFile(film), 2000);
        c.setOutPointMs(2000);
        c.setAudioMuted(true);
        c.setLoopMode(Clip.LOOP_MODE_STILL);
        c.setLoopAfterMs(2000);
        p.getTimeline().addClip(c);

        Bitmap body = MotionFootageTransitionTest.render(app, p, 1500);
        Bitmap hold = MotionFootageTransitionTest.render(app, p, 3000);
        File dir = MotionEmu.dir("still-hold-shade");
        MotionEmu.save(body, new File(dir, "clip.png"));
        MotionEmu.save(hold, new File(dir, "hold.png"));

        // Places in film pixels (640 x 360, y from the top): the background between stripes, a stripe, the block's
        // first light cell (the block starts at x 20, its bottom row 120 px from the film's bottom).
        int[][] at = {{25, 20}, {5, 20}, {30, 230}};
        String[] names = {"background", "stripe", "light cell"};
        StringBuilder line = new StringBuilder("still-hold-shade:");
        int worst = 0;
        for (int i = 0; i < at.length; i++) {
            int[] a = mean(body, at[i][0], at[i][1]), b = mean(hold, at[i][0], at[i][1]);
            line.append(' ').append(names[i]).append(" clip ").append(a[0]).append('/').append(a[1]).append('/').append(a[2])
                    .append(" hold ").append(b[0]).append('/').append(b[1]).append('/').append(b[2]).append(';');
            for (int k = 0; k < 3; k++) worst = Math.max(worst, Math.abs(a[k] - b[k]));
        }
        double off = MotionFootageTransitionTest.differs(body, hold);
        line.append(" worst ").append(worst).append(" levels; ").append(Math.round(off * 10000) / 100.0)
                .append("% of pixels off by more than 24 (fault ").append(MotionEmu.fault()).append(')');
        MotionEmu.log(line.toString());
        assertTrue("the held frame is the clip's own shade, to 4 levels: " + line, worst <= 4);
        assertTrue("the held frame is the clip's last frame: " + line, off < 0.01);
    }

    /** Mean red, green, blue of a 5 x 5 patch at film pixel (x, y), scaled to the frame. */
    private static int[] mean(Bitmap b, int x, int y) {
        int cx = Math.round(x * b.getWidth() / 640f), cy = Math.round(y * b.getHeight() / 360f);
        long r = 0, g = 0, bl = 0;
        int n = 0;
        for (int dy = -2; dy <= 2; dy++) {
            for (int dx = -2; dx <= 2; dx++) {
                int px = b.getPixel(Math.max(0, Math.min(b.getWidth() - 1, cx + dx)),
                        Math.max(0, Math.min(b.getHeight() - 1, cy + dy)));
                r += (px >> 16) & 255; g += (px >> 8) & 255; bl += px & 255; n++;
            }
        }
        return new int[] {(int) (r / n), (int) (g / n), (int) (bl / n)};
    }
}
