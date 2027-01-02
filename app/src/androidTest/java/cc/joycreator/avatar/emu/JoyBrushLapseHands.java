package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.media.MediaMetadataRetriever;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import com.fadcam.joyfolder.FolderIndex;
import com.fadcam.joyfolder.JoyFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/** What the time-lapse's walks share: a small picture stroke by stroke, and a hand on its bar. */
abstract class JoyBrushLapseHands extends JoyBrushHands {

    /** Colour, then points in shares of the screen: a small picture, one stroke each. */
    static final double[][] PICTURE = {
        {0x2F6FB0, .15, .62, .35, .58, .55, .62, .85, .58},
        {0x2F6FB0, .15, .66, .4, .63, .6, .66, .85, .63},
        {0xE0A030, .62, .33, .68, .30, .74, .33, .68, .36, .62, .33},
        {0x3B7A3B, .30, .60, .31, .50, .30, .42},
        {0x3B7A3B, .31, .52, .24, .47, .20, .45},
        {0x3B7A3B, .31, .49, .38, .45, .41, .41},
        {0xC03A50, .30, .42, .25, .38, .28, .33, .33, .35, .34, .40, .30, .42},
        {0xC03A50, .20, .45, .17, .42, .20, .39, .23, .42, .20, .45},
        {0xE08A30, .20, .395, .18, .36, .21, .34, .23, .37, .20, .395},
        {0xC03A50, .41, .41, .38, .375, .41, .345, .45, .37, .41, .41},
        {0x8A5A2B, .74, .60, .74, .50},
        {0x3B7A3B, .74, .50, .67, .48, .69, .43, .75, .41, .81, .44, .80, .48, .74, .50},
        {0x2F6FB0, .15, .70, .35, .67, .55, .70, .85, .67},
        {0x6A4FA0, .34, .26, .38, .245, .42, .26, .46, .245, .50, .26},
        {0x8A5A2B, .50, .60, .56, .55, .68, .55, .74, .60},
    };

    // ── hands ──

    void openLapse(String until) throws Exception {
        joybot("Files");
        if (!until(5_000, () -> seen("Time-lapse") != null)) {   // a finger that met a tile on the move: once more
            shot("files-did-not-open");
            View tile = seen("Files: ");
            Rect r = new Rect();
            int[] at = new int[2];
            if (tile != null) Emu.ins().runOnMainSync(() -> { tile.getGlobalVisibleRect(r); tile.getLocationOnScreen(at); });
            android.util.Log.i("AvatarEmu", "Files did not open at the first tap: the tile " + (tile == null ? "is gone" : "at " + at[0] + "," + at[1]
                + ", seen of it " + r + ", chosen " + tile.isSelected() + ", in " + Emu.resumed()));
            press("Files: ");
        }
        press("Time-lapse");
        check(until(20_000, () -> seen(until) != null), "the time-lapse opens: " + until);
        Emu.sleep(1000);
    }

    void slide(double to) {
        View v = seen("Time-lapse: slide");
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        press((float) (at[0] + v.getWidth() * (.04 + .92 * to)), at[1] + v.getHeight() * .35f);
    }

    void press(float x, float y) {
        long t = SystemClock.uptimeMillis();
        touch(t, MotionEvent.ACTION_DOWN, x, y);
        Emu.sleep(80);
        touch(t, MotionEvent.ACTION_UP, x, y);
        Emu.sleep(1500);
    }

    void stroke(double[] s) throws Exception {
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

    static double round(double[] s, int from, int leg, int legs, double t) {
        double a = s[from + 2 * Math.max(0, leg - 1)], b = s[from + 2 * leg], c = s[from + 2 * (leg + 1)], d = s[from + 2 * Math.min(legs, leg + 2)];
        return .5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t);
    }

    static void touch(long down, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        Emu.ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    // ── what there is ──

    Object undoDepth() throws Exception { return get(get(get(jb, "canvas"), "engine"), "undo").getClass().getMethod("getUndoDepth").invoke(get(get(get(jb, "canvas"), "engine"), "undo")); }

    /** Waits until this drawing has so many pictures on the disk. */
    boolean kept(int n) throws Exception {
        File home = home();
        boolean ok = until(30_000, () -> pictures(home) == n);
        if (!ok) check(false, "pictures on the disk: " + pictures(home) + ", not " + n);
        return ok;
    }

    File home() { return new File(app.getNoBackupFilesDir(), "joybrush-timelapse"); }

    /** When the drawing's file was written last; 0 while a save is owed. */
    long saved() {
        try {
            return ((Number) get(jb, "changes")).intValue() > 0 ? 0 : new File(DrawingLibrary.dir(app), drawing).lastModified();
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    void shut() {
        if (seen("Close the time-lapse") != null) press("Close the time-lapse");
        jb = (cc.joycreator.joybrush.android.JoyBrushActivity) Emu.resumed();
    }

    static int pictures(File f) { return jpgs(f).size(); }

    /** What share of the page looks another way. */
    static double unlike(Bitmap a, Bitmap b) {
        int n = 0, other = 0;
        for (int y = a.getHeight() / 5; y < a.getHeight() * 4 / 5; y += 4) for (int x = a.getWidth() / 5; x < a.getWidth() * 4 / 5; x += 4, n++) {
            int p = a.getPixel(x, y), q = b.getPixel(x, y);
            if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 30) other++;
        }
        return other / (double) n;
    }

    String film() {
        JoyFolder f = folder();
        for (FolderIndex.Item i : f.index.items()) if (i.path.contains("time-lapse") && i.path.endsWith(".mp4")) return i.path;
        return null;
    }

    /** The film at {@code rel} lasts {@code lasts} ms and shows more paint at each of these moments. */
    void filmGrows(String rel, long lasts, long... moments) throws Exception {
        File copy = new File(out, "timelapse.mp4");
        try (InputStream in = folder().fs.open(rel); FileOutputStream o = new FileOutputStream(copy)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
        }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(copy.getPath());
            long ms = Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            check(Math.abs(ms - lasts) < 300, "it lasts about " + lasts + " ms: " + ms);
            List<Integer> paint = new ArrayList<>();
            for (long at : moments) {
                Bitmap p = r.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                check(p != null, "a picture at " + at + " ms");
                if (p == null) continue;
                Emu.save(p, new File(out, "film-" + at + ".png"));
                paint.add(painted(p));
            }
            boolean more = paint.size() == moments.length && paint.get(0) > 0;
            for (int i = 1; i < paint.size(); i++) more &= paint.get(i) > paint.get(i - 1);
            check(more, "more and more is painted in it: " + paint);
        } finally {
            r.release();
        }
    }

    static int painted(Bitmap p) {
        int n = 0;
        for (int y = 0; y < p.getHeight(); y += 3) for (int x = 0; x < p.getWidth(); x += 3) if (Color.luminance(p.getPixel(x, y)) < .6) n++;
        return n;
    }

    static List<File> jpgs(File f) {
        List<File> l = new ArrayList<>();
        File[] in = f.listFiles();
        if (in == null) { if (f.getName().endsWith(".jpg")) l.add(f); }
        else for (File k : in) l.addAll(jpgs(k));
        return l;
    }
}
