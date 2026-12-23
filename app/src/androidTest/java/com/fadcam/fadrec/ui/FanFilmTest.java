package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.firstOf;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.ui.HoverRig.C;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Set;

/** A real take made with the fan: what the film itself catches of it. */
@RunWith(AndroidJUnit4.class)
public class FanFilmTest extends HoverCase {

    private final Set<File> before = new HashSet<>();

    @Override boolean fan() { return true; }

    @Override void before() {
        walk(rig.app.getExternalFilesDir(null), before);
        walk(rig.app.getFilesDir(), before);
    }

    @After public void tidy() {
        if (rig != null) for (File f : films()) f.delete();      // only what this test filmed
    }

    @Test @Covers("F9") public void theFilm() throws Exception {
        rig.press(C.RECORD);
        sleep(7000);
        rig.drawingOn();                // opens the fan on the way, which holds the take
        rig.stroke(0.2f, 0.3f, 0.7f, 0.3f);
        sleep(2500);
        rig.press(C.ANNOTATE);
        until("drawing is off", 4000, () -> !firstOf(AnnotationView.class).isEnabled());
        sleep(2500);
        rig.press(C.STOP);
        until("the take is saved", 20_000, () -> !films().isEmpty());
        sleep(6000);
        assertEquals("one take", 1, films().size());
        File film = films().iterator().next();
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            File d = new File(rig.app.getFilesDir(), "avatar-emu/hover");
            d.mkdirs();
            java.nio.file.Files.copy(film.toPath(), new File(d, "fan_20_film.mp4").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            m.setDataSource(film.getAbsolutePath());
            long ms = length(film);
            assertTrue("it has film: " + ms, ms > 8000);
            Bitmap last = null;
            for (int i = 0; i < 10; i++) {
                Bitmap b = m.getFrameAtTime((ms - 300) * i / 9 * 1000, MediaMetadataRetriever.OPTION_CLOSEST);
                if (b == null) continue;
                try (FileOutputStream o = new FileOutputStream(new File(d, "fan_20_film_" + i + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
                last = b;
            }
            assertTrue("the drawing is in the film", last != null && red(last) > last.getWidth() / 4);
        } finally {
            m.release();
        }
    }

    /** By its last picture: the recorder writes in pieces, and the file's own header does not know the length. */
    private static long length(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getAbsolutePath());
            for (int i = 0; i < x.getTrackCount(); i++) {
                if (String.valueOf(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME)).startsWith("video/")) x.selectTrack(i);
            }
            long last = 0;
            while (x.getSampleTime() >= 0) {
                last = Math.max(last, x.getSampleTime());
                if (!x.advance()) break;
            }
            return last / 1000;
        } finally {
            x.release();
        }
    }

    private static int red(Bitmap b) {
        int n = 0;
        for (int y = b.getHeight() / 5; y < b.getHeight() * 2 / 5; y++) {
            for (int x = 0; x < b.getWidth() * 4 / 5; x++) {
                int p = b.getPixel(x, y);
                if (Color.red(p) > 180 && Color.green(p) < 110 && Color.blue(p) < 110) n++;
            }
        }
        return n;
    }

    private Set<File> films() {
        Set<File> now = new HashSet<>();
        walk(rig.app.getExternalFilesDir(null), now);
        walk(rig.app.getFilesDir(), now);
        now.removeAll(before);
        return now;
    }

    private static void walk(File dir, Set<File> out) {
        File[] all = dir == null ? null : dir.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) walk(f, out);
            else if (f.getName().endsWith(".mp4")) out.add(f);
        }
    }
}
