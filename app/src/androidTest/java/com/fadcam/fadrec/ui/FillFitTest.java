package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.fadrec.ui.HoverRig.C;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Fill and Fit in the film itself: over a made-up screen whose every place has its own colour (redder to the right, greener
 * downwards, black nowhere), so that each spot of the film tells where on the screen it comes from.
 */
@RunWith(AndroidJUnit4.class)
public class FillFitTest extends HoverCase {
    private static final String TAG = "FillFit";
    private static final int FROM = 60, SPAN = 180;

    private final Set<File> before = new HashSet<>();
    private final List<File> copies = new ArrayList<>();
    private SharedPreferencesManager prefs;
    private Sheet sheet;
    /** The screen while the film was made, if it has been turned since. */
    private int[] shape;

    @Override boolean fan() { return true; }

    @Override void before() {
        prefs = SharedPreferencesManager.getInstance(rig.app);
        prefs.setScreenRecordingBitrate(8_000_000);
        prefs.setScreenRecordingFrameRate(30);
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_NONE);
        prefs.sharedPreferences.edit().putString(Constants.PREF_WATERMARK_OPTION, "no_watermark")
                .remove("screen_film_fill").remove(Constants.PREF_SCREEN_RECORDING_RESOLUTION).commit();
    }

    @After public void tidy() {
        if (rig == null || prefs == null) return;
        lift();
        CameraRoomCase.turn("lock 0");
        prefs.sharedPreferences.edit().remove("screen_film_fill").remove(Constants.PREF_SCREEN_RECORDING_RESOLUTION)
                .putBoolean(SharedPreferencesManager.PREF_VIDEO_SPLITTING_ENABLED, false).commit();
        prefs.setScreenRecordingBitrate(0);
        for (File f : mine()) f.delete();
        for (File f : copies) f.delete();
    }

    /** A size of another shape, picked now: nothing black at the border, the middle of the screen, not stretched. */
    @Test public void a_fillCutsTheEdgesOff() throws Exception {
        prefs.setScreenRecordingResolution(1280, 720);
        assertTrue("a size picked now fills", prefs.isScreenFilmFill());
        lay(false);
        start();
        sleep(5000);
        List<File> films = stop();
        middleOfTheScreen("fill", at(films.get(0), 3_000_000L), false);
    }

    /** Fit: all of the screen, black around it. */
    @Test public void b_fitShowsItAll() throws Exception {
        prefs.setScreenRecordingResolution(1280, 720);
        prefs.setScreenFilmFill(false);
        lay(false);
        start();
        sleep(5000);
        Bitmap b = at(stop().get(0), 3_000_000L);
        int[] s = screen();
        boolean sides = b.getWidth() / (float) b.getHeight() > s[0] / (float) s[1];
        for (int i = 1; i < 10; i++) {
            for (int end = 0; end < 2; end++) {
                int x = sides ? end * (b.getWidth() - 1) : b.getWidth() * i / 10, y = sides ? b.getHeight() * i / 10 : end * (b.getHeight() - 1);
                assertTrue("black around it at " + x + "," + y, black(b.getPixel(x, y)));
            }
        }
        assertTrue("the screen's middle in the film's middle", near(b.getPixel(b.getWidth() / 2, b.getHeight() / 2), 0.5f, 0.5f));
    }

    /** Someone who picked such a size before there was a choice keeps what they have, until they pick again. */
    @Test public void c_anOldChoiceStays() {
        prefs.sharedPreferences.edit().putString(Constants.PREF_SCREEN_RECORDING_RESOLUTION, "1280x720").commit();
        assertTrue("as it was", !prefs.isScreenFilmFill());
        prefs.setScreenRecordingResolution(1280, 720);
        assertTrue("the same size is no new choice", !prefs.isScreenFilmFill());
        prefs.setScreenRecordingResolution(1920, 1080);
        assertTrue("another size fills", prefs.isScreenFilmFill());
    }

    /** Paused and gone on, and turned halfway: every picture is filled, and the turned part is laid down whole and even. */
    @Test public void d_pausedAndTurned() throws Exception {
        prefs.setScreenRecordingResolution(1280, 720);
        lay(false);
        start();
        sleep(4000);
        rig.press(C.PAUSE);
        until("paused", 8000, () -> "PAUSED".equals(prefs.getScreenRecordingState()));
        sleep(1500);
        rig.press(C.PAUSE);
        until("going on", 8000, () -> !"PAUSED".equals(prefs.getScreenRecordingState()));
        sleep(6000);
        sideways();
        sleep(7000);
        List<File> films = stop();
        File f = films.get(0);
        shape = new int[]{Math.min(screen()[0], screen()[1]), Math.max(screen()[0], screen()[1])};      // as it was then
        middleOfTheScreen("before the pause", at(f, 2_000_000L), false);
        middleOfTheScreen("after the pause", at(f, 7_000_000L), false);
        shape = screen();
        long end = lasts(f);
        middleOfTheScreen("turned", at(f, end - 1_500_000L), true);
    }

    /** The film goes on in a new file: that one is filled too. */
    @Test public void e_aNewFile() throws Exception {
        prefs.setScreenRecordingResolution(1280, 720);
        prefs.sharedPreferences.edit().putBoolean(SharedPreferencesManager.PREF_VIDEO_SPLITTING_ENABLED, true)
                .putInt(SharedPreferencesManager.PREF_VIDEO_SPLIT_SIZE_MB, 4).commit();
        lay(true);
        start();
        long giveUp = System.currentTimeMillis() + 90_000;
        while (mine().size() < 2 && System.currentTimeMillis() < giveUp) sleep(500);
        sleep(4000);
        List<File> films = stop();
        assertTrue("it went on in a new file: " + films.size(), films.size() > 1);
        for (int i = 0; i < films.size(); i++) {
            Bitmap b = at(films.get(i), 1_000_000L);
            PageTouch.save(rig.app.getFilesDir(), "fill_file_" + (i + 1), b);
            assertTrue("nothing black at the border of file " + (i + 1), !blackBorder(b));
        }
    }

    // ── what is in the film ─────────────────────────────────────────────────

    private void middleOfTheScreen(String what, Bitmap b, boolean turned) throws Exception {
        PageTouch.save(rig.app.getFilesDir(), "fill_" + what.replace(' ', '_'), b);
        assertTrue(what + ": black at the border", !blackBorder(b));
        int[] s = shape == null ? screen() : shape;
        // A film turned halfway lies on its side while the player shows it upright: the screen's top is its left edge.
        float film = turned ? b.getHeight() / (float) b.getWidth() : b.getWidth() / (float) b.getHeight();
        float across = Math.min(1f, film * s[1] / s[0]), down = Math.min(1f, s[0] / (film * s[1]));
        StringBuilder wrong = new StringBuilder();
        int icons = 0;
        for (float u : new float[]{0.04f, 0.3f, 0.5f, 0.7f, 0.96f}) {
            for (float v : new float[]{0.04f, 0.3f, 0.5f, 0.7f, 0.96f}) {
                float x = 0.5f + (u - 0.5f) * across, y = 0.5f + (v - 0.5f) * down;
                float fx = turned ? v : u, fy = turned ? 1f - u : v;
                int c = b.getPixel(Math.round(fx * (b.getWidth() - 1)), Math.round(fy * (b.getHeight() - 1)));
                // The status bar's little icons are pure white, which the laid-out colours never are: two may be met.
                if (Color.red(c) > 250 && Color.green(c) > 250 && Color.blue(c) > 250 && ++icons <= 2) continue;
                if (!near(c, x, y)) {
                    wrong.append(String.format(java.util.Locale.US, " %.2f,%.2f shows %.2f,%.2f, not %.2f,%.2f;", u, v, from(Color.red(c)), from(Color.green(c)), x, y));
                }
            }
        }
        Log.i(TAG, what + ": film " + b.getWidth() + "x" + b.getHeight() + " of " + s[0] + "x" + s[1] + ", " + across + " x " + down + wrong);
        assertTrue(what + ":" + wrong, wrong.length() == 0);
    }

    private static float from(int c) { return (c - FROM) / (float) SPAN; }

    private static boolean near(int c, float x, float y) {
        return Math.abs(from(Color.red(c)) - x) < 0.05f && Math.abs(from(Color.green(c)) - y) < 0.05f;
    }

    private static boolean black(int c) {
        return Color.red(c) + Color.green(c) + Color.blue(c) < 60;
    }

    private static boolean blackBorder(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        for (int i = 0; i < 100; i++) {
            int x = i * (w - 1) / 99, y = i * (h - 1) / 99;
            if (black(b.getPixel(x, 0)) || black(b.getPixel(x, h - 1)) || black(b.getPixel(0, y)) || black(b.getPixel(w - 1, y))) return true;
        }
        return false;
    }

    private Bitmap at(File f, long us) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(f.getAbsolutePath());
        Bitmap b = r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST);
        r.release();
        assertTrue("a picture at " + us + " of " + f.getName(), b != null);
        return b;
    }

    private long lasts(File f) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        r.setDataSource(f.getAbsolutePath());
        String ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
        r.release();
        return Long.parseLong(ms) * 1000L;
    }

    // ── filming ─────────────────────────────────────────────────────────────

    private int[] screen() {
        DisplayMetrics m = new DisplayMetrics();
        ((WindowManager) rig.app.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
        return new int[]{m.widthPixels, m.heightPixels};
    }

    private void start() {
        walk(before);
        rig.press(C.RECORD);
        until("recording", 20_000, () -> prefs.isScreenRecordingInProgress());
    }

    /** The films made, oldest first, as copies that know how long they are. */
    private List<File> stop() throws Exception {
        rig.press(C.STOP);
        until("the take is saved", 25_000, () -> !prefs.isScreenRecordingInProgress() && !mine().isEmpty());
        sleep(5000);
        List<File> films = new ArrayList<>(mine());
        films.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        List<File> out = new ArrayList<>();
        for (File f : films) out.add(PageTouch.aside(f));
        copies.addAll(out);
        return out;
    }

    private Set<File> mine() {
        Set<File> now = new HashSet<>();
        walk(now);
        now.removeAll(before);
        return now;
    }

    private void walk(Set<File> out) {
        CameraRoomCase.walk(rig.app.getExternalFilesDir(null), out);
        CameraRoomCase.walk(rig.app.getFilesDir(), out);
    }

    /** Over everything, touched by nobody. */
    private void lay(boolean busy) {
        main(() -> {
            sheet = new Sheet(rig.app, busy);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                            | WindowManager.LayoutParams.FLAG_FULLSCREEN, PixelFormat.OPAQUE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) p.setFitInsetsTypes(0);
            ((WindowManager) rig.app.getSystemService(Context.WINDOW_SERVICE)).addView(sheet, p);
            return null;
        });
        sleep(1000);
    }

    /** The home screen underneath refuses to turn; a window over it that asks to lie on its side is obeyed. */
    private void sideways() {
        main(() -> {
            WindowManager.LayoutParams p = (WindowManager.LayoutParams) sheet.getLayoutParams();
            p.screenOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
            ((WindowManager) rig.app.getSystemService(Context.WINDOW_SERVICE)).updateViewLayout(sheet, p);
            return null;
        });
        until("the screen lies on its side", 10_000, () -> screen()[0] > screen()[1]);
    }

    private void lift() {
        main(() -> {
            if (sheet != null) ((WindowManager) rig.app.getSystemService(Context.WINDOW_SERVICE)).removeView(sheet);
            sheet = null;
            return null;
        });
    }

    private static final class Sheet extends View {
        private final Paint p = new Paint();
        private final Random r = new Random(7);
        private final boolean busy;

        Sheet(Context c, boolean busy) {
            super(c);
            this.busy = busy;
        }

        @Override protected void onDraw(Canvas c) {
            int[] at = new int[2];
            getLocationOnScreen(at);
            DisplayMetrics m = new DisplayMetrics();
            ((WindowManager) getContext().getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay().getRealMetrics(m);
            int n = 48;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    float x = (i + 0.5f) / n, y = (j + 0.5f) / n;
                    p.setColor(busy ? Color.rgb(90 + r.nextInt(160), 90 + r.nextInt(160), 90 + r.nextInt(160))
                            : Color.rgb(FROM + Math.round(SPAN * x), FROM + Math.round(SPAN * y), 200));
                    c.drawRect(i * m.widthPixels / (float) n - at[0], j * m.heightPixels / (float) n - at[1],
                            (i + 1) * m.widthPixels / (float) n - at[0], (j + 1) * m.heightPixels / (float) n - at[1], p);
                }
            }
            if (busy) postInvalidateOnAnimation(); else postInvalidateDelayed(200);
        }
    }
}
