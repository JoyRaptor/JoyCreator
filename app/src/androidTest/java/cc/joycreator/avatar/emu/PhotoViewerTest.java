package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.view.View;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.ImageViewerActivity;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import cc.joycreator.photo.PhotoPlane;

/**
 * The photo viewer under real touches: a tap takes the buttons away and brings them back, a double-tap goes in on that
 * spot and finds the photo's own detail there, dragging looks around, pulling down closes, a short pull does not; what
 * Detect saw is said; a file that is no picture says so.
 */
@RunWith(AndroidJUnit4.class)
public class PhotoViewerTest extends EdgeChecks {

    /** Bands of colour, 3000 x 4000: far larger than the screen. */
    private File photo() throws Exception {
        Bitmap b = Bitmap.createBitmap(3000, 4000, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        for (int i = 0; i < 20; i++) {
            p.setColor(Color.HSVToColor(new float[]{i * 18f, 0.7f, 0.9f}));
            c.drawRect(0, i * 200, 3000, i * 200 + 200, p);
        }
        File f = new File(out, "TEST-photo.png");
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        b.recycle();
        return f;
    }

    private static PhotoPlane plane(ImageViewerActivity a) { return a.findViewById(R.id.imageViewerImage); }

    private static boolean controls(ImageViewerActivity a) throws Exception {
        View v = a.findViewById(R.id.photo_controls);
        return ui(() -> v.getVisibility() == View.VISIBLE && v.getAlpha() > 0.9f);
    }

    private static void tapAt(float x, float y, int times) {
        for (int i = 0; i < times; i++) {
            long t = android.os.SystemClock.uptimeMillis();
            Emu.touch(t, t, android.view.MotionEvent.ACTION_DOWN, x, y);
            Emu.touch(t, t + 30, android.view.MotionEvent.ACTION_UP, x, y);
            Emu.sleep(70);
        }
        Emu.sleep(1200);
    }

    private ImageViewerActivity show(Intent i) throws Exception {
        ImageViewerActivity a = open(ImageViewerActivity.class, i);
        until(30_000, () -> { try { return ui(() -> plane(a).getDrawable() != null); } catch (Exception e) { return false; } });
        Emu.sleep(800);
        return a;
    }

    @Test
    public void thePhotoUnderTheFingers() throws Exception {
        out = Emu.dir("photo-viewer");
        half();
        File f = photo();
        Intent plain = new Intent().setData(Uri.fromFile(f)).putExtra("item_display_name", "TEST-photo.png");
        ImageViewerActivity a = show(plain);
        shot("1-plain");
        int w = plane(a).getWidth(), h = plane(a).getHeight();
        step("an ordinary photo", () -> {
            check("TEST-photo.png".contentEquals(((TextView) a.findViewById(R.id.imageViewerTitle)).getText()), "its name is on top");
            check(ui(() -> plane(a).getDrawable().getIntrinsicHeight()) >= 4000, "it is read whole, not at the screen's size ("
                    + ui(() -> plane(a).getDrawable().getIntrinsicHeight()) + " high)");
            check(a.findViewById(R.id.imageViewerFilm).getVisibility() != View.VISIBLE, "no video to open from it");
            check(a.findViewById(R.id.photo_trouble).getVisibility() != View.VISIBLE, "nothing is wrong with it");
        });
        step("taps", () -> {
            tapAt(w / 2f, h / 2f, 1);
            check(!controls(a), "a tap takes the buttons away");
            tapAt(w / 2f, h / 2f, 1);
            check(controls(a), "another brings them back");
            tapAt(w / 4f, h * 0.4f, 2);
            float in = ui(() -> plane(a).zoom());
            check(in > 2f, "a double-tap goes in (" + in + ")");
            check(controls(a), "and leaves the buttons alone");
            shot("2-in");
        });
        step("looking around", () -> {
            float[] was = new float[9], now = new float[9];
            ui(() -> { plane(a).getImageMatrix().getValues(was); return null; });
            Emu.drag(w * 0.6f, h * 0.4f, w * 0.3f, h * 0.55f, 500, 100);
            Emu.sleep(500);
            ui(() -> { plane(a).getImageMatrix().getValues(now); return null; });
            check(now[2] < was[2] - 20, "a drag moves the photo along (" + was[2] + " to " + now[2] + ")");
            check(!a.isFinishing(), "and does not close it while it is zoomed");
            tapAt(w / 2f, h / 2f, 2);
            check(ui(() -> plane(a).zoom()) < 1.01f, "a double-tap comes back out");
        });
        step("details", () -> {
            Emu.tap(a.findViewById(R.id.imageViewerMore));
            Emu.sleep(3000);
            shot("3-details");
            check(!a.hasWindowFocus(), "Info opens the Details sheet");
            back();
            check(until(10_000, a::hasWindowFocus), "Back closes the sheet and not the photo");
        });
        step("pulling down", () -> {
            Emu.drag(w / 2f, h * 0.4f, w / 2f, h * 0.48f, 300, 300);
            Emu.sleep(800);
            check(!a.isFinishing() && ui(() -> plane(a).getTranslationY()) == 0f, "a short pull springs back");
            Emu.drag(w / 2f, h * 0.35f, w / 2f, h * 0.75f, 300, 50);
            check(until(10_000, a::isFinishing), "a long one closes the photo");
        });
        step("a picture Detect took", () -> {
            ImageViewerActivity d = show(new Intent(plain).putExtra(ImageViewerActivity.EXTRA_CLASS_NAME, "dog")
                    .putExtra(ImageViewerActivity.EXTRA_CONFIDENCE, 0.91f).putExtra(ImageViewerActivity.EXTRA_CAPTURED_AT, 1_766_600_000_000L)
                    .putExtra(ImageViewerActivity.EXTRA_MOMENT, "no-such-moment")
                    .putExtra(ImageViewerActivity.EXTRA_SOURCE_VIDEO_URI, "file:///sdcard/TEST-none.mp4"));
            String said = ((TextView) d.findViewById(R.id.imageViewerMeta)).getText().toString();
            check(said.startsWith("DOG") && said.contains("91%") && said.contains("2025"), "says what, how sure and when (" + said + ")");
            check(d.findViewById(R.id.imageViewerFilm).getVisibility() == View.VISIBLE, "and offers its video");
            shot("4-detect");
            ui(() -> { d.setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE); return null; });
            Emu.sleep(5000);
            shot("5-sideways");
            check(!d.isDestroyed(), "turning the phone keeps the photo");
        });
        step("not a picture", () -> {
            File bad = new File(out, "TEST-bad.jpg");
            try (FileOutputStream o = new FileOutputStream(bad)) { o.write("no picture".getBytes(StandardCharsets.UTF_8)); }
            ImageViewerActivity b = open(ImageViewerActivity.class, new Intent().setData(Uri.fromFile(bad)));
            check(until(20_000, () -> b.findViewById(R.id.photo_trouble).getVisibility() == View.VISIBLE), "says it cannot be shown");
            shot("6-no-picture");
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }
}
