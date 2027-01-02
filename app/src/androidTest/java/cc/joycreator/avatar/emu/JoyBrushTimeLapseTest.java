package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * JB-TIMELAPSE: a person paints, looks back through the time-lapse, returns to the drawing as it was, undoes, paints on, saves the
 * video, and finds it all again after closing JoyBrush. One hand, upright and sideways.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushTimeLapseTest extends JoyBrushHands {

    /** Colour, then points in shares of the screen: a small picture, one stroke each. */
    private static final double[][] PICTURE = {
        {0x2F6FB0, .15, .62, .35, .58, .55, .62, .85, .58},
        {0x2F6FB0, .15, .66, .4, .63, .6, .66, .85, .63},
        {0xE0A030, .62, .33, .68, .30, .74, .33, .68, .36, .62, .33},
        {0x3B7A3B, .30, .60, .31, .50, .30, .42},
        {0x3B7A3B, .31, .52, .24, .47, .20, .45},
        {0x3B7A3B, .31, .49, .38, .45, .41, .41},
        {0xC03A50, .30, .42, .25, .38, .28, .33, .33, .35, .34, .40, .30, .42},
        {0xC03A50, .20, .45, .17, .42, .20, .39, .23, .42, .20, .45},
        {0x8A5A2B, .50, .60, .56, .55, .68, .55, .74, .60},
    };

    @Test
    public void lookBackAndSaveIt() throws Exception {
        out = Emu.dir("jb-timelapse");
        StringBuilder said = new StringBuilder();
        Emu.shell("mkdir -p /sdcard/JoyTest");
        AvatarSendToStudioTest.chooseFolder(app, out, said);
        EdgeChecks.folderDone();
        newDrawing("jb-timelapse");

        step("a drawing without one says so", () -> {
            openLapse("Nothing to look back on yet");
            shot("0-nothing");
            check(seen("Time-lapse: slide") == null, "there is no empty bar");
            press("Back to the drawing");
            check(seen("Nothing to look back") == null, "and its button leads back");
        });

        step("painting", () -> {
            for (int i = 0; i < PICTURE.length; i++) { stroke(PICTURE[i]); check(kept(i + 1), "a picture after stroke " + (i + 1)); }
        });
        Bitmap drawn = look("1-drawn");
        Object undo = undoDepth();

        step("looking back, upright", () -> {
            openLapse("Time-lapse: slide");
            shot("2-upright-now");
            slide(.45);
            shot("3-upright-middle");
            slide(0);
            Bitmap first = look("4-upright-first");
            check(seen("Time-lapse: slide to look back. First mark") != null, "the left end is the first mark");
            press("Save as video");
            shot("5-upright-how-long");
            back();
            Emu.sleep(1500);
            check(seen("15 seconds") == null && seen("Time-lapse: slide") != null, "Back closes the small panel first");
            press("Play the time-lapse");
            check(until(30_000, () -> seen("Time-lapse: slide to look back. Now") != null), "it plays to now");
            check(until(5_000, () -> seen("Play the time-lapse") != null), "and stops there");
        });

        step("sideways", () -> {
            Emu.ins().getUiAutomation().setRotation(Surface.ROTATION_90);
            Emu.sleep(6000);
            if (seen("Time-lapse: slide") == null) openLapse("Time-lapse: slide");
            slide(.6);
            shot("6-sideways-middle");
            press("Save as video");
            shot("7-sideways-how-long");
            back();
            Emu.sleep(1500);
            Emu.ins().getUiAutomation().setRotation(Surface.ROTATION_0);
            Emu.sleep(6000);
        });

        step("Back to the drawing as it was", () -> {
            if (seen("Time-lapse: slide") == null) openLapse("Time-lapse: slide");
            slide(.2);
            back();
            Emu.sleep(2000);
            check(seen("Time-lapse: slide") == null, "Back leaves the time-lapse, not JoyBrush");
            jb = (cc.joycreator.joybrush.android.JoyBrushActivity) Emu.resumed();
            Bitmap now = look("8-back");
            check(unlike(drawn, now) < .002, "the page is as it was: " + unlike(drawn, now));
            check(undo.equals(undoDepth()), "and so is Undo: " + undo + ", " + undoDepth());
            openLapse("Time-lapse: slide");
            slide(.3);
            Rect s = screenBox();
            press(s.width() * .5f, s.height() * .4f);
            check(seen("Time-lapse: slide") == null, "a press on the picture leads back too");
            check(unlike(drawn, look("9-pressed")) < .002 && undo.equals(undoDepth()), "and draws nothing");
        });

        step("Undo and painting on", () -> {
            press("Undo"); press("Undo");
            check(kept(PICTURE.length - 2), "two undone strokes leave the time-lapse");
            press("Redo");
            check(kept(PICTURE.length - 1), "redo brings one back");
            stroke(new double[]{0x6A4FA0, .5, .45, .6, .42, .7, .45});
            check(kept(PICTURE.length), "and painting goes on from there");
            shot("10-painted-on");
        });

        step("closed and opened again", () -> {
            leaveAndReopen();
            openLapse("Time-lapse: slide");
            slide(.5);
            shot("11-after-reopening");
        });

        step("the video", () -> {
            press("Save as video");
            press("15 seconds");
            shot("12-saving");
            String[] film = {null};
            check(until(400_000, () -> (film[0] = film()) != null), "a film is in the Joy Creator folder: " + film[0]);
            Emu.sleep(2000);
            shot("13-saved");
            if (film[0] != null) watch(film[0]);
        });
        end();
    }

    // ── hands ──

    private void openLapse(String until) {
        joybot("Files");
        press("Time-lapse");
        check(until(20_000, () -> seen(until) != null), "the time-lapse opens: " + until);
        Emu.sleep(1000);
    }

    private void slide(double to) {
        View v = seen("Time-lapse: slide");
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        press((float) (at[0] + v.getWidth() * (.04 + .92 * to)), at[1] + v.getHeight() * .35f);
    }

    private void press(float x, float y) {
        long t = SystemClock.uptimeMillis();
        touch(t, MotionEvent.ACTION_DOWN, x, y);
        Emu.sleep(80);
        touch(t, MotionEvent.ACTION_UP, x, y);
        Emu.sleep(1500);
    }

    private void stroke(double[] s) throws Exception {
        Object canvas = get(jb, "canvas");
        Emu.ins().runOnMainSync(() -> {
            try { call(canvas, "setColorArgb", Color.BLACK | (int) s[0]); } catch (Exception e) { throw new RuntimeException(e); }
        });
        Rect b = screenBox();
        long t = SystemClock.uptimeMillis();
        int legs = (s.length - 3) / 2, n = 12;   // round through its points, as a hand draws
        touch(t, MotionEvent.ACTION_DOWN, (float) s[1] * b.width(), (float) s[2] * b.height());
        for (int l = 0; l < legs; l++) for (int i = 1; i <= n; i++) {
            double x = round(s, 1, l, legs, i / (double) n), y = round(s, 2, l, legs, i / (double) n);
            touch(t, MotionEvent.ACTION_MOVE, (float) x * b.width(), (float) y * b.height());
            Emu.sleep(15);
        }
        touch(t, MotionEvent.ACTION_UP, (float) s[s.length - 2] * b.width(), (float) s[s.length - 1] * b.height());
        Emu.sleep(1500);
    }

    private static double round(double[] s, int from, int leg, int legs, double t) {
        double a = s[from + 2 * Math.max(0, leg - 1)], b = s[from + 2 * leg], c = s[from + 2 * (leg + 1)], d = s[from + 2 * Math.min(legs, leg + 2)];
        return .5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
    }

    private static void touch(long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        Emu.ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    // ── what there is ──

    private Object undoDepth() throws Exception { return get(get(get(jb, "canvas"), "engine"), "undo").getClass().getMethod("getUndoDepth").invoke(get(get(get(jb, "canvas"), "engine"), "undo")); }

    /** Waits until this drawing has so many pictures on the disk. */
    private boolean kept(int n) throws Exception {
        File home = new File(app.getNoBackupFilesDir(), "joybrush-timelapse");
        boolean ok = until(30_000, () -> pictures(home) == n);
        if (!ok) check(false, "pictures on the disk: " + pictures(home) + ", not " + n);
        return ok;
    }

    private static int pictures(File f) {
        File[] in = f.listFiles();
        if (in == null) return f.getName().endsWith(".jpg") ? 1 : 0;
        int n = 0;
        for (File k : in) n += pictures(k);
        return n;
    }

    /** What share of the page looks another way. */
    private static double unlike(Bitmap a, Bitmap b) {
        int n = 0, other = 0;
        for (int y = a.getHeight() / 5; y < a.getHeight() * 4 / 5; y += 4) for (int x = a.getWidth() / 5; x < a.getWidth() * 4 / 5; x += 4, n++) {
            int p = a.getPixel(x, y), q = b.getPixel(x, y);
            if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 30) other++;
        }
        return other / (double) n;
    }

    private String film() {
        JoyFolder f = folder();
        for (FolderIndex.Item i : f.index.items()) if (i.path.contains("time-lapse") && i.path.endsWith(".mp4")) return i.path;
        return null;
    }

    private void watch(String rel) throws Exception {
        File copy = new File(out, "timelapse.mp4");
        try (InputStream in = folder().fs.open(rel); FileOutputStream o = new FileOutputStream(copy)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(copy.getPath());
            long ms = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            check(Math.abs(ms - 15_000) < 300, "it lasts about 15 s: " + ms);
            List<Integer> dark = new ArrayList<>();
            for (long at : new long[]{0, 7_000, 14_800}) {
                Bitmap p = r.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                check(p != null, "a picture at " + at + " ms");
                if (p == null) continue;
                Emu.save(p, new File(out, "film-" + at + ".png"));
                int n = 0;
                for (int y = 0; y < p.getHeight(); y += 3) for (int x = 0; x < p.getWidth(); x += 3) if (Color.luminance(p.getPixel(x, y)) < .6) n++;
                dark.add(n);
            }
            check(dark.size() == 3 && dark.get(0) > 0 && dark.get(0) < dark.get(1) && dark.get(1) < dark.get(2), "more and more is painted in it: " + dark);
        } finally {
            r.release();
        }
    }
}
