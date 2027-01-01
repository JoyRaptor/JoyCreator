package cc.joycreator.avatar.emu;

import android.content.Context;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.Locale;

/**
 * For a real phone (tools/phone-queue/entries/stu-precut-note9.ps1): what the app's own FFmpeg makes of the command PreTrimCache cut a
 * clip's stretch out of a large film with until 2027-01-01, for clips at 5, 11, 20 and 50 s. On a PC (FFmpeg 2016, 4.4.1, 9.1) the files
 * of clips after 10 s end too early. It only measures, and it calls nothing of the app: the command is written out here, word for word
 * as PreTrimCache.bakeSync had it, and the FFmpeg is the one inside the app it runs in.
 *
 * <p>It writes ten films of its own into the app's cache, folder TEST_precut, and nowhere else. It removes those ten by their names, when
 * it ends and before it begins (a run that broke off), and the folder only when nothing else is in it. No screen, no sound.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class PreCutPhoneTest {
    private static final String[] FILMS = {"often", "rare"};
    private static final int[] STARTS = {5, 11, 20, 50};

    /** Its own files, by their names; the folder goes only when it is empty then. */
    private static boolean clean(File dir) {
        for (String film : FILMS) {
            new File(dir, film + ".mp4").delete();
            for (int start : STARTS) new File(dir, film + "-" + start + ".mp4").delete();
        }
        dir.delete();
        return !dir.exists();
    }

    private static void say(String s) { Log.i("precut-phone", s); }

    /** Pieces in the file, and when the first plays and the last ends, s. */
    private static String track(File f, String kind, double[] end) throws Exception {
        MediaExtractor x = new MediaExtractor();
        try {
            x.setDataSource(f.getPath());
            for (int i = 0; i < x.getTrackCount(); i++) if (x.getTrackFormat(i).getString(MediaFormat.KEY_MIME).startsWith(kind)) x.selectTrack(i);
            int n = 0;
            long first = Long.MAX_VALUE, last = Long.MIN_VALUE;
            for (long t; (t = x.getSampleTime()) >= 0; x.advance()) {
                n++;
                first = Math.min(first, t);
                last = Math.max(last, t);
            }
            if (n == 0) { end[0] = 0; return "none"; }
            end[0] = last / 1e6 + (kind.startsWith("video") ? 0.1 : 1024 / 48000.0);
            return String.format(Locale.US, "%d, %.3f to %.3f s", n, first / 1e6, end[0]);
        } finally {
            x.release();
        }
    }

    @Test public void oldCommand() throws Exception {
        Assume.assumeTrue("SKIPPED: our FFmpeg is an ARM library", "arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0]));
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext(), own = InstrumentationRegistry.getInstrumentation().getContext();
        File dir = new File(app.getCacheDir(), "TEST_precut");
        Assert.assertTrue("SOMETHING ELSE lies in " + dir + ": nothing done", clean(dir));
        Assert.assertTrue("a folder of its own", dir.mkdirs());
        try {
            say("FFmpeg " + FFmpegKitConfig.getFFmpegVersion() + ", Android " + android.os.Build.VERSION.RELEASE);
            for (String film : FILMS) {
                File in = new File(dir, film + ".mp4");
                try (InputStream from = own.getAssets().open("precut/" + film + ".mp4"); FileOutputStream to = new FileOutputStream(in)) {
                    byte[] b = new byte[65536];
                    for (int n; (n = from.read(b)) > 0; ) to.write(b, 0, n);
                }
                for (int start : STARTS) {
                    int stop = start + 3, pad = Math.max(0, start - 10);
                    File out = new File(dir, film + "-" + start + ".mp4");
                    FFmpegSession s = FFmpegKit.execute(String.format(Locale.US, "-copyts -ss %.3f -i \"%s\" -t %.3f -c copy -movflags +faststart -y \"%s\"",
                            (double) pad, in.getAbsolutePath(), (double) (stop - pad), out.getAbsolutePath()));
                    String who = film + " key frames, clip " + start + " to " + stop + " s: ";
                    if (!ReturnCode.isSuccess(s.getReturnCode())) { say(who + "FFmpeg made no file, it said " + s.getReturnCode()); continue; }
                    double[] picture = new double[1], sound = new double[1];
                    String p = track(out, "video/", picture), a = track(out, "audio/", sound);
                    say(who + out.length() + " bytes; pictures " + p + "; sound " + a + String.format(Locale.US, "; missing at the clip's end: %.2f s of picture, %.2f s of sound",
                            Math.max(0, stop - picture[0]), Math.max(0, stop - sound[0])));
                }
            }
            say("DONE");
        } finally {
            say("its files are gone: " + clean(dir));
        }
    }
}