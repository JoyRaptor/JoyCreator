import android.content.Context;
import android.net.Uri;
import android.os.CancellationSignal;
import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.arthenica.ffmpegkit.FFprobeKit;
import com.fadcam.ui.faditor.audio.StudioVoiceRender;
import java.io.File;
import java.lang.reflect.Method;
import java.nio.file.Files;

/** Drives the production file-URI render method, with desktop FFmpeg behind the Android bridge. */
public class VoiceRenderCacheTest {
    static final Context app = new Context();
    static final File project = new File("project");
    static final StudioVoiceRender.Listener listener = new StudioVoiceRender.Listener() {
        public void progress(int percent) {}
        public void finished(File file, Exception error) {}
    };

    static File render(File src, long start, long end) throws Exception {
        Method m = StudioVoiceRender.class.getDeclaredMethod("render", Context.class, File.class,
                Uri.class, long.class, long.class, CancellationSignal.class, StudioVoiceRender.Listener.class);
        m.setAccessible(true);
        return (File)m.invoke(null, app, project, new Uri(src), start, end, new CancellationSignal(), listener);
    }

    static void check(boolean value, String why) { if (!value) throw new AssertionError(why); }
    public static void main(String[] args) throws Exception {
        File quiet = new File("quiet.wav"), noisy = new File("noisy.wav");
        if (args.length > 0 && args[0].equals("reopen")) {
            check(render(quiet, 0, 16000) == null, "reopened quiet selection");
            check(FFmpegKitConfig.decodes == 0 && FFprobeKit.calls == 0, "receipt across process restart");
            return;
        }
        check(render(quiet, 0, 16000) == null, "quiet input should keep its source");
        int cold = FFmpegKitConfig.decodes, probes = FFprobeKit.calls;
        check(cold == 4, "three samples and whole-selection confirmation, got " + cold);
        check(render(quiet, 0, 16000) == null, "repeat should keep source");
        int warm = FFmpegKitConfig.decodes - cold;
        System.out.println("quiet selection: " + cold + " cold decodes, " + warm + " repeat decodes");
        check(warm == 0 && FFprobeKit.calls == probes, "repeat launched a media job");
        File[] receipts = app.getCacheDir().listFiles((dir,name) -> name.endsWith(".quiet"));
        check(receipts != null && receipts.length == 1, "one receipt, no audio copy");
        Files.write(receipts[0].toPath(), new byte[] {'X'});
        check(render(quiet, 0, 16000) == null && FFmpegKitConfig.decodes == cold * 2, "damaged receipt reanalyzed");
        cold = FFmpegKitConfig.decodes;
        check(render(quiet, 1000, 15000) == null && FFmpegKitConfig.decodes > cold, "trim invalidation");
        int last = FFmpegKitConfig.decodes;
        check(quiet.setLastModified(quiet.lastModified()+60000), "change source revision");
        check(render(quiet, 0, 16000) == null && FFmpegKitConfig.decodes > last, "revision invalidation");
        File unknown = new File("undated.wav");
        Files.copy(quiet.toPath(), unknown.toPath());
        check(unknown.setLastModified(0), "clear revision");
        render(unknown,0,16000);
        last = FFmpegKitConfig.decodes;
        render(unknown,0,16000);
        check(FFmpegKitConfig.decodes > last, "unknown revision must be analyzed again");
        boolean right = inTime(new File("whole.mp4"), 0, 20000) & inTime(new File("whole.mp4"), 10300, 39700)
                & inTime(new File("holed.mp4"), 0, 20000) & inTime(new File("holed.mp4"), 10300, 39700);
        check(right, "the cleaned voice runs away from its film");
        if (noisy.isFile()) {
            File clean = render(noisy,0,8000);
            check(clean != null && clean.isFile(), "rain should produce processed audio");
            last = FFmpegKitConfig.decodes;
            check(clean.equals(render(noisy,0,8000)) && FFmpegKitConfig.decodes == last, "reuse encoded rain");
            System.out.println("rain: processed eight seconds and reused the audio cache on repeat");
            // A trim that starts mid-recording: silent prefix up to the in-point, then cleaned audio on the
            // source clock. Cross-correlate the cleaned span against the source span.
            File trimmed = render(noisy, 2000, 7000);
            check(trimmed != null, "trimmed rain should produce processed audio");
            float[] out = decode(trimmed), src = decode(noisy);
            check(Math.abs(out.length - 7000 * 48) <= 48 * 50, "trimmed length " + out.length);
            int lag = bestLag(out, src, 2000 * 48, 5000 * 48, 480);
            System.out.println("trim 2.0-7.0 s: " + out.length + " samples, lag " + lag + " samples");
            check(Math.abs(lag) <= 1, "cleaned audio must stay on the source clock, lag " + lag);
            // Low storage: a phone with less room than the cleaner's work file refuses before any work,
            // leaves no work file or half-written result behind, and reports an error (the editor then
            // keeps the clip on its original sound).
            File baked = new File(project, "audio_baked");
            int bakedBefore = baked.list().length;
            Context.usable = 8L << 20;
            Exception refused = null;
            try { render(noisy, 500, 7500); } catch (java.lang.reflect.InvocationTargetException e) {
                refused = (Exception) e.getCause(); }
            Context.usable = -1;
            check(refused != null && refused.getMessage().contains("free space"), "low storage must refuse, got " + refused);
            String[] work = app.getCacheDir().list((dir, name) -> name.startsWith("voice-clean-"));
            check(work.length == 0 && baked.list().length == bakedBefore, "low storage left files behind");
            System.out.println("low storage (8 MB free): refused before work, nothing left behind");
        }
    }

    /** STU-holesread: each click of the film in the cleaned copy, where the film has it. */
    static boolean inTime(File film, long start, long end) throws Exception {
        File made = render(film, start, end);
        check(made != null && made.equals(render(film, start, end)), film + " should be cleaned, once");
        float[] x = decode(made);
        int last = -48000, n = 0;
        double first = Double.NaN, off = 0, worst = 0;
        for (int i = 0; i < x.length; i++) {
            if (Math.abs(x[i]) < 0.08) continue;
            if (i - last > 4800) {
                double ms = i / 48.0;
                long want = (start + 999) / 1000 + n + (start == 0 ? 1 : 0);
                off = ms - 1000 * want;
                if (n++ == 0) first = off;
                if (Math.abs(off) > Math.abs(worst)) worst = off;
            }
            last = i;
        }
        boolean ok = Math.abs(worst) <= 30;
        System.out.printf(java.util.Locale.US, "%s %s, %d-%d ms cleaned: %d clicks, off by %.1f ms at its start, %.1f at its end%n", ok ? "PASS" : "FAIL", film, start, end, n, first, off);
        return ok;
    }

    static float[] decode(File f) throws Exception {
        File pcm = new File(f.getName() + ".f32");
        Process p = new ProcessBuilder("ffmpeg","-v","error","-y","-i",f.getPath(),"-ac","1","-ar","48000",
                "-f","f32le",pcm.getPath()).inheritIO().start();
        check(p.waitFor() == 0, "decode " + f);
        java.nio.FloatBuffer b = java.nio.ByteBuffer.wrap(Files.readAllBytes(pcm.toPath()))
                .order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        float[] v = new float[b.remaining()];
        b.get(v);
        return v;
    }

    static int bestLag(float[] out, float[] src, int from, int length, int range) {
        int best = 0;
        double bestScore = -1;
        for (int lag = -range; lag <= range; lag++) {
            double dot = 0, a = 0, b = 0;
            for (int i = from; i < from + length && i < out.length && i + lag < src.length; i++) {
                if (i + lag < 0) continue;
                dot += out[i] * src[i + lag]; a += out[i] * out[i]; b += src[i + lag] * src[i + lag];
            }
            double score = dot / Math.sqrt(a * b + 1e-20);
            if (score > bestScore) { bestScore = score; best = lag; }
        }
        return best;
    }
}
