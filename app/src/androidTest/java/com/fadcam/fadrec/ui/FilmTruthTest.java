package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shown;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.MediaMetadataRetriever;
import android.util.Log;
import android.view.TextureView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.CameraType;
import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.media.CameraSizes;
import com.fadcam.media.FilmShape;
import com.fadcam.opengl.PhoneHold;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * What is shown is what is saved: a short take for every shape and size these cameras offer, upright, sideways, and
 * sideways with the phone turned. Each film has the promised shape, the framing of the live picture, and is not squashed.
 */
@RunWith(AndroidJUnit4.class)
public class FilmTruthTest extends CameraRoomCase {
    private static final String TAG = "FilmTruth";
    /** Mean difference of two small grey pictures, 0..255: the emulator's room sways a little between two looks. */
    static final float LIKE = 26f;

    private final List<String> wrong = new ArrayList<>();
    private int n;

    @After public void handBack() {
        PhoneHold.holdForTest(-1);
    }

    @Test public void theBackCamera() throws Exception {
        every(CameraType.BACK);
    }

    @Test public void theFrontCamera() throws Exception {
        every(CameraType.FRONT);
    }

    /** A size this camera lacks is filmed at the nearest it has, not stretched. */
    @Test public void aSizeTheCameraLacks() throws Exception {
        List<int[]> has = CameraSizes.offered(rig.app, CameraSizes.id(rig.app, prefs, CameraType.BACK));
        int[] got = FilmShape.fit(has, 1920, 1080);
        Bitmap film = take(CameraType.BACK, new int[]{1920, 1080}, true, 0, got);
        assertTrue(wrong.toString(), film != null && wrong.isEmpty());
    }

    private void every(CameraType camera) throws Exception {
        int sw = rig.app.getResources().getDisplayMetrics().widthPixels, sh = rig.app.getResources().getDisplayMetrics().heightPixels;
        List<int[]> has = CameraSizes.offered(rig.app, CameraSizes.id(rig.app, prefs, camera));
        int films = 0;
        for (FilmShape.Shape shape : FilmShape.Shape.values()) {
            for (int[] s : FilmShape.sizes(has, shape, sw, sh)) {
                Log.i(TAG, camera + " offers " + shape + " " + s[0] + "x" + s[1]);
                Bitmap up = take(camera, s, true, 0, s);
                films++;
                if (Math.min(s[0], s[1]) > 1080 || up == null || s[0] == s[1]) continue;
                // Held upright, a sideways film is the middle of the upright one.
                Bitmap middle = take(camera, s, false, 0, s);
                int strip = Math.round(up.getWidth() * (float) s[1] / s[0]);
                compare("middle of upright", middle, Bitmap.createBitmap(up, 0, (up.getHeight() - strip) / 2, up.getWidth(), strip));
                // With the phone turned it is the whole picture, turned back level. The emulator's room does not turn.
                Bitmap turned = take(camera, s, false, 90, s);
                Matrix m = new Matrix();
                m.postRotate(-90);
                compare("whole, turned", turned, Bitmap.createBitmap(up, 0, 0, up.getWidth(), up.getHeight(), m, true));
                films += 2;
            }
        }
        Log.i(TAG, camera + ": " + films + " films, wrong: " + wrong);
        assertTrue("no film was made", films > 0);
        assertTrue(wrong.toString(), wrong.isEmpty());
    }

    /** One short take as a person makes it, held to the live picture just before it. */
    private Bitmap take(CameraType camera, int[] asked, boolean upright, int hold, int[] expect) throws Exception {
        PhoneHold.holdForTest(hold);
        prefs.sharedPreferences.edit().putInt(Constants.PREF_VIDEO_RESOLUTION_WIDTH, asked[0])
                .putInt(Constants.PREF_VIDEO_RESOLUTION_HEIGHT, asked[1])
                .putString(Constants.PREF_CAMERA_SELECTION, camera.toString()).commit();
        prefs.setVideoOrientation(upright ? SharedPreferencesManager.ORIENTATION_PORTRAIT : SharedPreferencesManager.ORIENTATION_LANDSCAPE);
        before = takes();
        room();
        until("live", 20_000, CameraRoomCase::live);
        sleep(1500);
        String name = "truth_" + ++n + "_" + camera + "_" + asked[0] + "x" + asked[1] + (upright ? "_up" : "_side") + "_held" + hold;
        int[] film = FilmShape.watched(expect[0], expect[1], upright);
        Bitmap shown = main(() -> ((TextureView) byId(R.id.capture_texture)).getBitmap());
        if (hold != 0 && !upright) shown = CameraPageTest.turned(shown, -hold);      // level, as the person holding the phone sees it
        // The film stands whole in the middle of the room's picture.
        float k = Math.min(shown.getWidth() / (float) film[0], shown.getHeight() / (float) film[1]);
        int w = Math.min(shown.getWidth(), Math.round(film[0] * k)), h = Math.min(shown.getHeight(), Math.round(film[1] * k));
        shown = Bitmap.createBitmap(shown, (shown.getWidth() - w) / 2, (shown.getHeight() - h) / 2, w, h);
        save(name + "_shown", shown);
        tap(byId(R.id.capture_record));
        until("filming", 25_000, () -> prefs.isRecordingInProgress() && shown(byId(R.id.capture_time_pill)));
        sleep(12_000);
        tap(byId(R.id.capture_record));
        until("stopped", 25_000, () -> !prefs.isRecordingInProgress());
        sleep(3500);
        Bitmap saved = null;
        for (File f : fresh()) {
            MediaMetadataRetriever r = new MediaMetadataRetriever();
            r.setDataSource(f.getAbsolutePath());
            String size = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) + "x"
                    + r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
            assertEquals("no turn is left to the player", "0", r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
            // A stalled emulator writes the film's end seconds after the take has stopped.
            for (long late = System.currentTimeMillis() + 30_000; (saved = r.getFrameAtTime()) == null && System.currentTimeMillis() < late; ) {
                sleep(1000);
                r.setDataSource(f.getAbsolutePath());
            }
            r.release();
            f.delete();
            Log.i(TAG, name + " film " + size);
            if (!size.equals(film[0] + "x" + film[1])) wrong.add(name + ": " + size + " instead of " + film[0] + "x" + film[1]);
        }
        if (saved == null) {
            wrong.add(name + ": no film");
            return null;
        }
        save(name + "_saved", saved);
        compare(name, saved, shown);
        sleep(1500);
        return saved;
    }

    private void compare(String what, Bitmap a, Bitmap b) {
        if (a == null || b == null) return;
        float d = apart(a, b);
        Log.i(TAG, what + " differs by " + d);
        if (d > LIKE) wrong.add(what + " (" + n + ") differs by " + d);
    }

    /** How unlike two pictures are, letting one slide a little over the other. */
    static float apart(Bitmap a, Bitmap b) {
        final int s = 48, slide = 5;
        int[] p = grey(a, s), q = grey(b, s);
        float best = 255f;
        for (int dy = -slide; dy <= slide; dy++) {
            for (int dx = -slide; dx <= slide; dx++) {
                long sum = 0;
                int count = 0;
                for (int y = slide; y < s - slide; y++) {
                    for (int x = slide; x < s - slide; x++, count++) sum += Math.abs(p[y * s + x] - q[(y + dy) * s + x + dx]);
                }
                best = Math.min(best, sum / (float) count);
            }
        }
        return best;
    }

    private static int[] grey(Bitmap b, int s) {
        int[] p = new int[s * s];
        Bitmap.createScaledBitmap(b, s, s, true).copy(Bitmap.Config.ARGB_8888, false).getPixels(p, 0, s, 0, 0, s, s);
        for (int i = 0; i < p.length; i++) p[i] = ((p[i] >> 16 & 255) + (p[i] >> 8 & 255) + (p[i] & 255)) / 3;
        return p;
    }

    private void save(String name, Bitmap b) throws Exception {
        File dir = new File(rig.app.getFilesDir(), "avatar-emu/hover");
        dir.mkdirs();
        try (FileOutputStream o = new FileOutputStream(new File(dir, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        }
    }
}
