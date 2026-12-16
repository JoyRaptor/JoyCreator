package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;

/**
 * STU-8ab: a picture clip (a photo) exports in its own shade, the shade the preview draws. The preview uploads the
 * picture's pixels as they are; media3's export read them as sRGB and wrote them on video's curve
 * ({@code smpte170mOetf(srgbEotf(x))}), so every photo came out darker in its mid-greys than on the editor screen.
 *
 * <p>A picture of three flat grey bands (56, 107, 165) and a colour patch, exported at 0.5 s, read back at each.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class PictureShadeTest {

    @Test public void aPictureExportsInItsOwnShade() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        int[] greys = {56, 107, 165};
        int patch = Color.rgb(200, 120, 60);
        Bitmap pic = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(pic);
        for (int i = 0; i < 3; i++) {
            cv.save();
            cv.clipRect(0, i * 120, 480, (i + 1) * 120);
            cv.drawColor(Color.rgb(greys[i], greys[i], greys[i]));
            cv.restore();
        }
        cv.save();
        cv.clipRect(480, 0, 640, 360);
        cv.drawColor(patch);
        cv.restore();
        File png = new File(app.getCacheDir(), "motion-emu-picture-shade.png");
        try (FileOutputStream o = new FileOutputStream(png)) {
            pic.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
        FaditorProject p = new FaditorProject("motion-emu-picture-shade");
        Clip c = new Clip(Uri.fromFile(png), 2000);
        c.setOutPointMs(2000);
        c.setImageClip(true);
        c.setAudioMuted(true);
        p.getTimeline().addClip(c);

        Bitmap out = MotionFootageTransitionTest.render(app, p, 500);
        MotionEmu.save(out, new File(MotionEmu.dir("picture-shade"), "export.png"));
        StringBuilder line = new StringBuilder("picture-shade:");
        int worst = 0;
        int[][] at = {{240, 60}, {240, 180}, {240, 300}, {560, 180}};
        int[][] want = {{56, 56, 56}, {107, 107, 107}, {165, 165, 165},
                {Color.red(patch), Color.green(patch), Color.blue(patch)}};
        String[] names = {"dark", "mid", "light", "colour"};
        for (int i = 0; i < at.length; i++) {
            int[] g = mean(out, at[i][0], at[i][1]);
            line.append(' ').append(names[i]).append(' ').append(want[i][0]).append('/').append(want[i][1]).append('/')
                    .append(want[i][2]).append(" -> ").append(g[0]).append('/').append(g[1]).append('/').append(g[2]).append(';');
            for (int k = 0; k < 3; k++) worst = Math.max(worst, Math.abs(g[k] - want[i][k]));
        }
        line.append(" worst ").append(worst).append(" levels");
        MotionEmu.log(line.toString());
        assertTrue("the exported picture keeps its own shade, to 4 levels: " + line, worst <= 4);
    }

    /** Mean red, green, blue of a 9 x 9 patch at picture pixel (x, y), scaled to the frame. */
    private static int[] mean(Bitmap b, int x, int y) {
        int cx = Math.round(x * b.getWidth() / 640f), cy = Math.round(y * b.getHeight() / 360f);
        long r = 0, g = 0, bl = 0;
        int n = 0;
        for (int dy = -4; dy <= 4; dy++) {
            for (int dx = -4; dx <= 4; dx++) {
                int px = b.getPixel(Math.max(0, Math.min(b.getWidth() - 1, cx + dx)),
                        Math.max(0, Math.min(b.getHeight() - 1, cy + dy)));
                r += (px >> 16) & 255; g += (px >> 8) & 255; bl += px & 255; n++;
            }
        }
        return new int[] {(int) (r / n), (int) (g / n), (int) (bl / n)};
    }
}
