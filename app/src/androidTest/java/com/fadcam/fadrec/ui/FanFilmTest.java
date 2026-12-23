package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.firstOf;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.until;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.fadrec.ui.HoverRig.C;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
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
        File d = new File(rig.app.getFilesDir(), "avatar-emu/hover");
        d.mkdirs();
        // to look at; not called .mp4, so tidy() leaves it
        java.nio.file.Files.copy(film.toPath(), new File(d, "fan_20_film.take").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        long ms = length(film);
        assertTrue("it has film: " + ms, ms > 8000);
        assertTrue("LOST: the drawing is in the film", reddest(film) > 40);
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

    /** Decodes the whole film: the most red dots, one in 16 looked at, any picture has where the line was drawn. */
    private static int reddest(File f) throws Exception {
        MediaExtractor x = new MediaExtractor();
        x.setDataSource(f.getAbsolutePath());
        MediaFormat kind = null;
        for (int i = 0; i < x.getTrackCount() && kind == null; i++) {
            if (!String.valueOf(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME)).startsWith("video/")) continue;
            kind = x.getTrackFormat(i);
            x.selectTrack(i);
        }
        MediaCodec c = MediaCodec.createDecoderByType(kind.getString(MediaFormat.KEY_MIME));
        kind.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
        int most = 0;
        try {
            c.configure(kind, null, null, 0);
            c.start();
            MediaCodec.BufferInfo is = new MediaCodec.BufferInfo();
            boolean fed = false;
            long end = System.currentTimeMillis() + 120_000;
            while (System.currentTimeMillis() < end) {
                int in = fed ? -1 : c.dequeueInputBuffer(5000);
                if (in >= 0) {
                    int n = x.readSampleData(c.getInputBuffer(in), 0);
                    fed = n < 0;
                    c.queueInputBuffer(in, 0, Math.max(0, n), Math.max(0, x.getSampleTime()), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    x.advance();
                }
                int out = c.dequeueOutputBuffer(is, 5000);
                if (out < 0) continue;
                if (is.size > 0) most = Math.max(most, red(c.getOutputImage(out)));
                c.releaseOutputBuffer(out, false);
                if ((is.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
            }
        } finally {
            c.release();
            x.release();
        }
        return most;
    }

    /** Red has much Cr and little Cb. */
    private static int red(Image p) {
        if (p == null) return 0;
        Image.Plane u = p.getPlanes()[1], v = p.getPlanes()[2];
        int w = p.getWidth() / 2, h = p.getHeight() / 2, n = 0;
        for (int y = h / 5; y < h * 2 / 5; y++) {
            for (int x = 0; x < w * 4 / 5; x += 4) {
                int cr = v.getBuffer().get(y * v.getRowStride() + x * v.getPixelStride()) & 255;
                int cb = u.getBuffer().get(y * u.getRowStride() + x * u.getPixelStride()) & 255;
                if (cr > 185 && cb < 125) n++;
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
