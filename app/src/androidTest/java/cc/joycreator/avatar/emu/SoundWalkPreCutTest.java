package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.export.PreTrimCache;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * STATE, STU-precut: clips from a film of over 100 MB, exported by the button. Before such an export the app cuts each clip's stretch out
 * of the film and reads that small file. Until 2027-01-01 it ended too early for a clip that starts after 10 s and was taken all the same.
 *
 * <p>Our FFmpeg is an ARM library and does not run on the emulator: the small files lie ready, made on a PC (FFmpeg 4.4.1) with the app's
 * own command (tools/precut-films.py), as files of an older version lie on a phone. Every picture shows its own number, every second
 * begins with a pitch of its own.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class SoundWalkPreCutTest {
    private static final int SECONDS = 60;

    private static File asset(SoundWalkRig w, String name, File to) throws Exception {
        try (InputStream in = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().getContext().getAssets().open("precut/" + name);
             FileOutputStream out = new FileOutputStream(to)) {
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        return to;
    }

    /** One of the films; {@code large}: with 101 MB of an MP4's own "free" space behind it. */
    private static File film(SoundWalkRig w, String name, boolean large) throws Exception {
        File f = asset(w, name + ".mp4", new File(w.app.getFilesDir(), "TEST_precut_" + name + (large ? "_large" : "") + ".mp4"));
        if (large) try (RandomAccessFile r = new RandomAccessFile(f, "rw")) {
            int more = 101 << 20;
            long end = r.length();
            r.seek(end);
            r.writeInt(more);
            r.write("free".getBytes(StandardCharsets.US_ASCII));
            r.setLength(end + more);
        }
        if (!f.setLastModified(System.currentTimeMillis() - 3_600_000)) throw new AssertionError("the film's date could not be set");
        return f;
    }

    /** The small file of an older version, where the app looks for it. */
    private static boolean lies(SoundWalkRig w, File film, String name, int in, int out) throws Exception {
        PreTrimCache c = new PreTrimCache(w.app);
        File f = asset(w, name + "-" + in + "-" + out + ".mp4", c.getPreTrimFile(film, in * 1000L, out * 1000L));
        boolean taken = c.hasPreTrim(film, in * 1000L, out * 1000L);
        w.say("INFO  " + name + " " + in + " to " + out + " s: " + f.length() + " bytes lie ready; the app takes it: " + taken);
        return taken;
    }

    private static Clip clip(File film, int in, int out) {
        Clip c = new Clip(Uri.fromFile(film), SECONDS * 1000);
        c.setOutPointMs(out * 1000L);
        c.setInPointMs(in * 1000L);
        return c;
    }

    /** The number a picture shows, or -1. */
    private static int number(Bitmap b) {
        if (b == null) return -1;
        int n = 0;
        for (int top : new int[]{16, 76, 136}) {
            int best = -1, most = 120;
            for (int p = 0; p < 10; p++) {
                int light = Color.green(b.getPixel((20 + 28 * p + 14) * b.getWidth() / 320, (top + 14) * b.getHeight() / 180));
                if (light > most) { most = light; best = p; }
            }
            if (best < 0) return -1;
            n = n * 10 + best;
        }
        return n;
    }

    private static void exported(SoundWalkRig w, String name, Clip... clips) throws Exception {
        FaditorProject p = new FaditorProject("TEST sound walk " + w.walk);
        for (Clip c : clips) p.getTimeline().addClip(c);
        w.open(p);
        File f = w.export(name, null);
        SoundWalkRig.Film heard = new SoundWalkRig.Film(f, false);
        w.say("INFO  " + name + ": " + heard);
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        m.setDataSource(f.getPath());
        try {
            int at = 0;
            for (Clip c : clips) {
                int from = (int) (c.getInPointMs() / 100), n = (int) (c.getOutPointMs() - c.getInPointMs()) / 100, right = 0, dropped = 0, last = -1;
                // The emulator's encoder leaves single pictures out, also of a clip no small file was ever wrong for: then the next one
                // stands there, up to 0.3 s on, and at a clip's very end the first of the clip after it. Its own last ones must be there.
                int after = c == clips[clips.length - 1] ? -1 : (int) (clips[java.util.Arrays.asList(clips).indexOf(c) + 1].getInPointMs() / 100);
                StringBuilder wrong = new StringBuilder(), gone = new StringBuilder();
                for (int i = 0; i < n; i++) {
                    int seen = number(m.getFrameAtTime((at + i) * 100_000L + 50_000, MediaMetadataRetriever.OPTION_CLOSEST));
                    if (Math.abs(seen - (from + i)) <= 1) { right++; last = Math.max(last, seen); }
                    else if (Math.abs(seen - (from + i)) <= 3 && seen < from + n || i == n - 1 && after >= 0 && Math.abs(seen - after) <= 1) { dropped++; gone.append(' ').append(from + i); }
                    else wrong.append(' ').append(from + i).append(':').append(seen);
                }
                String who = String.format(Locale.US, "%s, clip %d to %d s", name, from / 10, from / 10 + n / 10);
                w.check(right + dropped == n && last >= from + n - 2, who + ": " + right + " of " + n + " pictures are its own, the last at " + last / 10.0 + " s"
                        + (dropped > 0 ? "; left out by the encoder:" + gone : "") + (wrong.length() > 0 ? "; wanted:seen" + wrong : ""));
                int clicks = 0, want = 0;
                StringBuilder s = new StringBuilder();
                for (int k = 0; k < n / 10; k++) {
                    if (at + k * 10 == 0) continue;     // the film's first moment has no sound before it to measure against
                    want++;
                    double level = heard.at(at / 10.0 + k + 0.015, 800 + 100 * (from / 10 + k));
                    if (level > 0.05) clicks++;
                    s.append(String.format(Locale.US, " %d s %.2f", from / 10 + k, level));
                }
                w.check(clicks == want, who + ": " + clicks + " of " + want + " seconds are heard at their place:" + s);
                at += n;
            }
            w.check(Math.abs(heard.lengthMs - at * 100) < 250, name + ": " + heard.lengthMs + " ms long, wanted " + at * 100);
        } finally {
            m.release();
        }
        SoundWalkRig.ui(() -> { w.a.finish(); return null; });
        Emu.sleep(1500);
    }

    /** What an older version left behind. */
    @Test public void leftBehind() throws Exception {
        SoundWalkRig w = new SoundWalkRig("precut");
        w.step("a clip that starts at 5 s, and one at 11 s", () -> {
            File f = film(w, "often", true);
            lies(w, f, "often", 5, 8);
            w.check(!lies(w, f, "often", 11, 14), "the one for the clip at 11 s, which ends too early, is refused");
            exported(w, "often", clip(f, 5, 8), clip(f, 11, 14));
        });
        w.step("few key frames: a clip at 19 s", () -> {
            File f = film(w, "rare", true);
            w.check(!lies(w, f, "rare", 19, 24), "the one for the clip at 19 s, which has nothing of it, is refused");
            exported(w, "rare", clip(film(w, "often", false), 2, 5), clip(f, 19, 24));
        });
        w.end();
    }

    /** Nothing lies ready. Without the mend the app would call FFmpeg here, which the emulator cannot run. */
    @Test public void fresh() throws Exception {
        SoundWalkRig w = new SoundWalkRig("precut-fresh");
        org.junit.Assume.assumeFalse("SKIPPED: this build takes such files and would call FFmpeg", lies(w, film(w, "often", true), "often", 11, 14));
        w.step("clips that start at 20 and 50 s", () -> {
            File f = film(w, "often", true);
            w.check(new PreTrimCache(w.app).bakeSync(f, 20_000, 23_000) == null, "no small file is made for a clip at 20 s");
            exported(w, "fresh", clip(f, 20, 23), clip(f, 50, 53));
        });
        w.end();
    }
}