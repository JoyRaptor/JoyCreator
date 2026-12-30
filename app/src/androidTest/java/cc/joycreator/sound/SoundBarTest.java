package cc.joycreator.sound;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.player.PlayerActivity;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

/**
 * The player's bar has the shape of the whole film's sound. The film is 90 s: nearly silent, loud from 20 to 50, nearly
 * silent again; once as a plain file and once in pieces as the recorder writes it. The player is muted.
 */
@RunWith(AndroidJUnit4.class)
public final class SoundBarTest {
    private final Context app = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(app);
    private boolean mutedBefore, shapeBefore;
    private File film;
    private PlayerActivity player;

    @Before public void remember() {
        mutedBefore = prefs.isPlaybackMuted();
        shapeBefore = prefs.isAudioWaveformEnabled();
        prefs.setPlaybackMuted(true);
        prefs.setAudioWaveformEnabled(true);
    }

    @After public void putBack() {
        if (player != null) InstrumentationRegistry.getInstrumentation().runOnMainSync(player::finish);
        prefs.setPlaybackMuted(mutedBefore);
        prefs.setAudioWaveformEnabled(shapeBefore);
        if (film != null) film.delete();
    }

    @Test public void aPlainFilm() throws Exception { shape("loud_middle.mp4"); }

    @Test public void aFilmInPieces() throws Exception { shape("loud_middle_pieces.mp4"); }

    private void shape(String name) throws Exception {
        film(name);
        player = (PlayerActivity) InstrumentationRegistry.getInstrumentation().startActivitySync(new Intent(app, PlayerActivity.class)
                .setDataAndType(Uri.fromFile(film), "video/mp4").putExtra("item_display_name", film.getName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        String said = "";
        for (int i = 0; i < 40; i++) {
            SystemClock.sleep(500);
            float before = height(0.03, 0.19), loud = height(0.25, 0.53), after = height(0.6, 0.97);
            said = name + ": " + before + " of the bar high before, " + loud + " in the loud part, " + after + " after";
            if (loud > 0.7f && before < 0.35f && after < 0.35f) {
                Log.i("SoundBarTest", said);
                return;
            }
        }
        throw new AssertionError(said);
    }

    /** How much of the bar's upper half is filled between two places along it, 0..1. */
    private float height(double from, double to) {
        float[] full = new float[1];
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            View bar = player.findViewById(R.id.player_wave_view);
            if (bar.getWidth() == 0) return;
            Bitmap b = Bitmap.createBitmap(bar.getWidth(), bar.getHeight(), Bitmap.Config.ARGB_8888);
            bar.draw(new Canvas(b));
            int half = b.getHeight() / 2, columns = 0;
            long high = 0;
            for (int x = (int) (from * b.getWidth()); x < to * b.getWidth(); x++) {
                int h = 0;
                for (int y = 0; y < half - 2; y++) if (Color.alpha(b.getPixel(x, y)) > 40) h++;
                if (h == 0) continue;                        // between two bars
                high += h;
                columns++;
            }
            full[0] = columns == 0 ? 0 : high / (float) columns / half;
            b.recycle();
        });
        return full[0];
    }

    private void film(String name) throws Exception {
        film = new File(app.getCacheDir(), "TEST " + SystemClock.elapsedRealtime() + " " + name);
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("clip/" + name);
             FileOutputStream out = new FileOutputStream(film)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
    }

    // ---- what Studio and a take of several phones use

    @Test public void everyStepOfIt() throws Exception {
        for (String name : new String[]{"loud_middle.mp4", "loud_middle_pieces.mp4"}) {
            film(name);
            int[] steps = SoundShape.now(app, Uri.fromFile(film));
            // in the one in pieces all but the very first moment of sound comes 0.4 s later; so it is in the file (ffprobe)
            int late = name.contains("pieces") ? 400 / SoundShape.STEP_MS : 0;
            assertEquals(name + ", 90 s of steps", 90_000 / SoundShape.STEP_MS + late, steps.length, 5);
            int at = -1, end = -1;
            for (int i = 0; i < steps.length; i++) if (steps[i] > 128) { if (at < 0) at = i; end = i; }
            assertEquals(name + ", when it gets loud", 20_000 / SoundShape.STEP_MS + late, at, 3);
            assertEquals(name + ", when it is over", 50_000 / SoundShape.STEP_MS + late, end, 3);
            assertTrue("kept", java.util.Arrays.equals(steps, SoundShape.kept(app, Uri.fromFile(film))));
            assertTrue(film.delete());
        }
    }

    @Test public void theSoundAlone() throws Exception {
        film("loud_middle_pieces.mp4");
        File sound = SoundCopy.of(app, Uri.fromFile(film));
        try {
            int[] all = SoundShape.now(app, Uri.fromFile(film)), copy = SoundShape.now(app, Uri.fromFile(sound));
            assertTrue("smaller than the film", sound.length() < film.length());
            assertEquals("as long", all.length, copy.length, 2);
            int apart = 0;
            for (int i = 0; i < Math.min(all.length, copy.length); i++) if (Math.abs(all[i] - copy[i]) > 8) apart++;
            assertTrue("the same sound: " + apart + " steps differ", apart < 8);
        } finally {
            if (sound != null) sound.delete();
        }
    }
}
