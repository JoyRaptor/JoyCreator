package com.fadcam.ui.player.edit;

import android.app.Activity;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;

import com.arthenica.ffmpegkit.FFmpegKit;
import com.arthenica.ffmpegkit.FFmpegSession;
import com.arthenica.ffmpegkit.ReturnCode;
import com.fadcam.ui.library.LibraryEditCopies;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DEBUG ONLY. PTK-p phone bench: every player quick edit (PTK-1 batch 1) through the real {@link QuickEditRunner} on
 * this phone, the way the player runs it, each copy checked.
 * <ol>
 *   <li>Makes its own test video here with FFmpeg (1280x720, 30 fps, 20 s, a tone with silences at 6-9 s and
 *       14-16 s, encoded by the phone's own H.264 encoder at 12 Mbit/s) and a 12 s sound file, and files both in the
 *       Joy Creator folder like any export ("TESTPTK bench.mp4", "TESTPTK bench sound.m4a").</li>
 *   <li>Runs all 25 tools on the video (playhead at 10 s) and the sound tools on the sound file. Each copy must sit
 *       in the source's folder under its logical name and have the right length, size, picture and sound; the B&amp;W
 *       copy must have lost its colour, Shrink must fit under 5 MB, the encoder is named.</li>
 *   <li>A chain of three edits (turn, B&amp;W, shrink) must bring Joybot's offer to tidy; "keep the original and the
 *       final" then moves exactly the two in-between copies to Recently deleted.</li>
 *   <li>The source's bytes never change. Every bench file then goes to Recently deleted.</li>
 * </ol>
 * One PASS/FAIL line per check to logcat (tag PTKBENCH) and files/ptk/bench.txt; "PTKBENCH DONE" ends the run.
 * {@code adb shell am start -n com.fadcam.beta/com.fadcam.ui.player.edit.QuickEditBenchActivity}
 */
public final class QuickEditBenchActivity extends Activity {
    private static final String TAG = "PTKBENCH";
    private static final double PLAYHEAD = 10.0;
    private TextView text;
    private File outFile;
    private int pass, fail;
    private final List<LibraryItem> made = new ArrayList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        text = new TextView(this);
        text.setTextSize(11);
        text.setPadding(24, 48, 24, 24);
        ScrollView s = new ScrollView(this);
        s.addView(text);
        setContentView(s);
        File dir = new File(getExternalFilesDir(null), "ptk");
        dir.mkdirs();
        outFile = new File(dir, "bench.txt");
        outFile.delete();
        new Thread(this::runAll, "ptk-bench").start();
    }

    private void line(String s) {
        Log.i(TAG, s);
        try (FileWriter w = new FileWriter(outFile, true)) { w.write(s + "\n"); } catch (IOException ignored) { }
        runOnUiThread(() -> text.append(s + "\n"));
    }

    private void check(boolean ok, String what) {
        if (ok) pass++; else fail++;
        line((ok ? "PASS " : "FAIL ") + what);
    }

    private void runAll() {
        try {
            line("INFO model " + Build.MODEL + ", Android " + Build.VERSION.RELEASE);
            File work = new File(getCacheDir(), "ptkbench");
            if (work.isDirectory()) for (File f : work.listFiles()) f.delete();
            work.mkdirs();

            // 1. the test files, made here, filed in the folder like any export
            File clip = new File(work, "clip.mp4"), snd = new File(work, "sound.m4a");
            String tone = "sine=f=300:d=%d,volume='if(between(t,6,9)+between(t,14,16),0,1)':eval=frame";
            // which forms of the phone's own encoder this phone accepts (the recipes try them in this order)
            File probe = new File(work, "probe.mp4");
            for (String enc : EditRecipe.ENCODERS) {
                String[] vf = enc.contains("/") ? enc.split("/") : new String[]{enc, "yuv420p"};
                boolean ok = ff("-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=1", "-c:v", vf[0], "-b:v", "8M",
                        "-g", "30", "-pix_fmt", vf[1], probe.getPath());
                line("INFO encoder " + enc + ": " + (ok ? "works" : "refused"));
                if (enc.startsWith("h264_mediacodec/nv12")) check(ok, "the phone's own H.264 encoder works fed NV12 with a key frame a second");
            }
            boolean madeClip = false;
            for (String enc : EditRecipe.ENCODERS) {
                String[] vf = enc.contains("/") ? enc.split("/") : new String[]{enc, "yuv420p"};
                madeClip = ff("-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=20", "-f", "lavfi", "-i",
                        String.format(Locale.ROOT, tone, 20), "-c:v", vf[0], "-b:v", "12M", "-g", "30", "-pix_fmt", vf[1],
                        "-c:a", "aac", "-b:a", "128k", "-shortest", clip.getPath());
                if (madeClip) { line("INFO test video encoded by " + enc + ", " + clip.length() + " bytes"); break; }
            }
            if (!madeClip) { check(false, "the test video could be made on this phone"); return; }
            if (!ff("-y", "-f", "lavfi", "-i", String.format(Locale.ROOT, tone, 12), "-c:a", "aac", "-b:a", "128k",
                    snd.getPath())) { check(false, "the test sound could be made"); return; }
            LibraryItem stray = new LibraryItem("bench", LibraryKind.EXPORTS, "bench", 0, 0, false);
            stray.uri = Uri.fromFile(clip).toString();
            LibraryItem video = LibraryEditCopies.save(this, stray, clip, "TESTPTK bench.mp4");
            LibraryItem sound = LibraryEditCopies.save(this, stray, snd, "TESTPTK bench sound.m4a");
            if (video == null || sound == null) { check(false, "a Joy Creator folder to work in (pick one first)"); return; }
            made.add(video);
            made.add(sound);
            line("INFO source " + video.folderPath + " and " + sound.folderPath);
            String before = md5(video);
            MediaFacts src = facts(video);
            check(src != null && src.width == 1280 && src.height == 720 && near(src.seconds(), 20, 0.3),
                    "the test video reads as 1280x720, 20 s (" + src + ")");
            double srcSat = saturation(video);
            line(String.format(Locale.ROOT, "INFO source colour (saturation) %.1f", srcSat));

            // 2. every tool on the video
            for (QuickEdit e : QuickEdits.forFile(true)) {
                Map<String, Double> v = values(e);
                Result r = edit(video, e, v);
                if (QuickEdits.LOCK_EYES.equals(e.id) || QuickEdits.FOLLOW_TALL.equals(e.id) || QuickEdits.FOLLOW_SQUARE.equals(e.id)) {
                    // the test picture has no face: the face model must load, read every frame and say so plainly
                    check(r.copy == null && r.said.contains("couldn't find a face"), String.format(Locale.ROOT,
                            "%s on a picture with no face reads it all and says so in %.1f s: \"%s\"", e.id, r.ms / 1000.0, r.said));
                    continue;
                }
                if (QuickEdits.CROP_WIDE.equals(e.id)) {
                    // the test video is already 16:9: it says so instead of making a copy that changes nothing
                    check(r.copy == null && r.said.toLowerCase(Locale.ROOT).contains("already"),
                            "crop_wide on a 16:9 video says it is already that shape: \"" + r.said + "\"");
                    continue;
                }
                if (r.copy == null) { check(false, e.id + ": made a copy (" + r.said + ")"); continue; }
                MediaFacts f = facts(r.copy);
                String why = expect(e, f, src, r.copy);
                String name = CopyNames.of(video.fileName != null ? video.fileName : video.name, e.tag,
                        EditRecipe.extFor(e, src));
                boolean beside = r.copy.folderPath != null && parent(r.copy.folderPath).equals(parent(video.folderPath));
                // the logical name, or that name numbered when a copy of it is already there ("... - trimmed 2.mp4")
                String got = last(r.copy.folderPath), stem = name.substring(0, name.lastIndexOf('.')), ext = name.substring(name.lastIndexOf('.'));
                boolean named = got.equals(name) || (got.startsWith(stem + " ") && got.endsWith(ext)
                        && got.substring(stem.length() + 1, got.length() - ext.length()).matches("[0-9]+"));
                check(why == null && beside && named, String.format(Locale.ROOT, "%s: %s in %.1f s by %s (%s)%s",
                        e.id, last(r.copy.folderPath), r.ms / 1000.0, QuickEditRunner.lastEncoder.isEmpty() ? "-" : QuickEditRunner.lastEncoder,
                        f, why != null ? " WRONG: " + why : !beside ? " WRONG: not beside the source" : !named ? " WRONG: name, wanted " + name : ""));
                if (QuickEdits.LOOK_BW.equals(e.id)) {
                    double sat = saturation(r.copy);
                    check(sat < srcSat * 0.15, String.format(Locale.ROOT, "look_bw: colour gone (saturation %.1f, source %.1f)", sat, srcSat));
                }
            }

            // 3. the sound tools on the sound file
            MediaFacts sf = facts(sound);
            for (QuickEdit e : QuickEdits.forFile(false)) {
                Result r = edit(sound, e, values(e));
                if (QuickEdits.SHRINK.equals(e.id)) {
                    // a 0.1 MB sound is already under 5 MB: it says so instead of making a copy
                    check(r.copy == null && r.said.contains("already"), "sound shrink on a small file says it is small already: \"" + r.said + "\"");
                    continue;
                }
                if (r.copy == null) { check(false, "sound " + e.id + ": made a copy (" + r.said + ")"); continue; }
                MediaFacts f = facts(r.copy);
                String why = f == null ? "unreadable" : f.hasVideo ? "has a picture" : !f.hasAudio ? "no sound" : expectLength(e, f, sf);
                check(why == null, String.format(Locale.ROOT, "sound %s: %s in %.1f s (%s)%s", e.id, last(r.copy.folderPath),
                        r.ms / 1000.0, f, why != null ? " WRONG: " + why : ""));
            }

            // 4. a chain of three edits brings the offer; keep original + final removes the two in between
            Result c1 = edit(video, QuickEdits.byId(QuickEdits.TURN_RIGHT), new HashMap<>());
            Result c2 = c1.copy == null ? c1 : edit(c1.copy, QuickEdits.byId(QuickEdits.LOOK_BW), values(QuickEdits.byId(QuickEdits.LOOK_BW)));
            Result c3 = c2.copy == null ? c2 : edit(c2.copy, QuickEdits.byId(QuickEdits.SHRINK), values(QuickEdits.byId(QuickEdits.SHRINK)));
            if (c3.copy == null) check(false, "chain of three edits (" + c3.said + ")");
            else {
                String fin = c3.copy.folderPath;
                check(c3.offer != null && c3.offer.between.size() == 2 && video.folderPath.equals(c3.offer.original),
                        "after three edits in a row Joybot offers to tidy: \"" + (c3.offer != null ? EditTrail.offerWords(c3.offer) : "no offer") + "\"");
                if (c3.offer != null) {
                    List<String> gone = EditTrail.toRemove(c3.offer, EditTrail.Choice.KEEP_ORIGINAL_AND_FINAL, true);
                    List<LibraryItem> cards = LibraryEditCopies.cards(this, gone);
                    CountDownLatch l = new CountDownLatch(1);
                    AtomicReference<String> said = new AtomicReference<>("");
                    runOnUiThread(() -> LibraryEditCopies.remove(this, cards, (m, undo) -> { said.set(m); l.countDown(); }));
                    l.await(60, TimeUnit.SECONDS);
                    List<String> still = new ArrayList<>();
                    for (LibraryItem it : LibraryEditCopies.cards(this, gone)) still.add(it.folderPath);
                    List<LibraryItem> kept = LibraryEditCopies.cards(this, java.util.Arrays.asList(video.folderPath, fin));
                    check(gone.size() == 2 && still.isEmpty() && kept.size() == 2,
                            "keep original + final: the 2 in-between copies went to Recently deleted, original and final stayed (" + said.get() + ")");
                }
            }

            // 5. the source never changed
            check(before.equals(md5(video)), "the source's bytes never changed");
        } catch (Throwable t) {
            check(false, "the bench ran to the end (" + t + ")");
            Log.e(TAG, "bench", t);
        } finally {
            cleanUp();
            line(String.format(Locale.ROOT, "PTKBENCH %d passed, %d failed", pass, fail));
            line("PTKBENCH DONE");
        }
    }

    // ── the edits ──

    private static final class Result {
        LibraryItem copy;
        String said = "";
        EditTrail.Offer offer;
        long ms;
    }

    private Result edit(LibraryItem source, QuickEdit e, Map<String, Double> v) throws InterruptedException {
        Result r = new Result();
        CountDownLatch l = new CountDownLatch(1);
        long t0 = System.currentTimeMillis();
        QuickEditRunner.lastEncoder = "";
        runOnUiThread(() -> QuickEditRunner.run(this, source, Uri.parse(source.uri), e, v, PLAYHEAD, new QuickEditRunner.Listener() {
            @Override public void progress(int percent) { }
            @Override public void done(QuickEditRunner.Outcome o) {
                r.copy = o.copy;
                r.said = o.said;
                r.offer = o.offer;
                l.countDown();
            }
        }));
        if (!l.await(5, TimeUnit.MINUTES)) {
            r.said = "timed out after 5 min";
            // where everything is stuck, for the log
            for (Map.Entry<Thread, StackTraceElement[]> t : Thread.getAllStackTraces().entrySet()) {
                StringBuilder b = new StringBuilder("STUCK " + e.id + " thread " + t.getKey().getName() + " " + t.getKey().getState());
                StackTraceElement[] st = t.getValue();
                for (int i = 0; i < Math.min(12, st.length); i++) b.append("\n    at ").append(st[i]);
                if (st.length > 0) Log.w(TAG, b.toString());
            }
            // the runner stays busy until the stuck edit ends; wait for it so later tools are not refused
            long until = System.currentTimeMillis() + 20 * 60_000L;
            while (QuickEditRunner.busy() && System.currentTimeMillis() < until) Thread.sleep(2000);
            line("INFO the stuck edit " + (QuickEditRunner.busy() ? "is still running" : "let go") + " after "
                    + (System.currentTimeMillis() - t0) / 1000 + " s");
        }
        r.ms = System.currentTimeMillis() - t0;
        if (r.copy != null) made.add(r.copy);
        return r;
    }

    /** The values a person would pick: defaults, the bit from 6 to 9 s, a 3 s GIF and loop, 5 degrees, 5 MB. */
    private static Map<String, Double> values(QuickEdit e) {
        Map<String, Double> v = new HashMap<>();
        switch (e.id) {
            case QuickEdits.CUT_BIT: v.put("from", 6.0); v.put("to", 9.0); break;
            case QuickEdits.GIF: case QuickEdits.LOOP: v.put("from", 2.0); v.put("to", 5.0); break;
            case QuickEdits.STRAIGHTEN: v.put("angle", 5.0); break;
            case QuickEdits.SHRINK: v.put("mb", 5.0); break;
            case QuickEdits.SPEED: v.put("times", 1.5); break;
            case QuickEdits.TIMELAPSE: v.put("times", 8.0); break;
            default:
                for (QuickEdit.Value x : e.values) if (!x.time) v.put(x.arg, x.def);
        }
        return v;
    }

    /** What is wrong with a copy, or null. */
    private static String expect(QuickEdit e, MediaFacts f, MediaFacts src, LibraryItem copy) {
        if (f == null) return "unreadable";
        boolean gif = QuickEdits.GIF.equals(e.id);
        if (!f.hasVideo) return "no picture";
        String len = expectLength(e, f, src);
        if (len != null) return len;
        boolean silent = gif || QuickEdits.LOOP.equals(e.id) || QuickEdits.TIMELAPSE.equals(e.id);
        if (!silent && !f.hasAudio) return "lost its sound";
        int w = f.width, h = f.height;
        switch (e.id) {
            case QuickEdits.TURN_RIGHT: case QuickEdits.TURN_LEFT: return w == 720 && h == 1280 ? null : "size " + w + "x" + h + ", wanted 720x1280";
            case QuickEdits.CROP_TALL: return Math.abs(w / (double) h - 9 / 16.0) < 0.01 && h == 720 ? null : "size " + w + "x" + h + ", wanted 9:16 at 720 high";
            case QuickEdits.CROP_SQUARE: return w == 720 && h == 720 ? null : "size " + w + "x" + h + ", wanted 720x720";
            case QuickEdits.GIF: return w <= 480 && Math.abs(w / (double) h - 16 / 9.0) < 0.02 ? null : "size " + w + "x" + h;
            case QuickEdits.SHRINK: return f.sizeBytes > 0 && f.sizeBytes <= 5L * 1024 * 1024 ? null : "size " + f.sizeBytes + " bytes, wanted under 5 MB";
            case QuickEdits.LOOP: return Math.max(w, h) <= 1280 ? null : "size " + w + "x" + h;
            default: return w == 1280 && h == 720 ? null : "size " + w + "x" + h + ", wanted 1280x720";
        }
    }

    /** Length check for video and sound alike, against the source's length {@code src}. */
    private static String expectLength(QuickEdit e, MediaFacts f, MediaFacts src) {
        double s = f.seconds(), L = src.seconds(), want;
        double tol = 0.35;
        switch (e.id) {
            case QuickEdits.CUT_BEFORE: want = L - PLAYHEAD; break;
            case QuickEdits.CUT_AFTER: want = PLAYHEAD; break;
            case QuickEdits.CUT_BIT: want = L - 3; break;
            case QuickEdits.SILENCES:
                // the quiet stretches (3 s and 2 s on the video, 3 s and some of the 2 s on the sound) close up
                return s < L - 2.5 && s > L - 5.6 ? null : String.format(Locale.ROOT, "%.2f s, wanted between %.1f and %.1f", s, L - 5.6, L - 2.5);
            case QuickEdits.GIF: want = 3; break;
            case QuickEdits.LOOP: want = 6; break;
            case QuickEdits.FAST: want = L / 2; break;
            case QuickEdits.SLOW: want = L * 2; tol = 0.6; break;
            case QuickEdits.TIMELAPSE: want = L / 8; break;
            case QuickEdits.SPEED: want = L / 1.5; break;
            default: want = L;
        }
        return near(s, want, tol) ? null : String.format(Locale.ROOT, "%.2f s, wanted %.2f", s, want);
    }

    // ── helpers ──

    private MediaFacts facts(LibraryItem it) {
        String in = MediaProbe.input(this, Uri.parse(it.uri));
        return MediaProbe.read(in, it.fileName != null ? it.fileName : it.name, it.size);
    }

    private double saturation(LibraryItem it) {
        String in = MediaProbe.input(this, Uri.parse(it.uri));
        FFmpegSession s = FFmpegKit.executeWithArguments(new String[]{"-hide_banner", "-ss", "4", "-i", in, "-frames:v", "3",
                "-vf", "signalstats,metadata=print:key=lavfi.signalstats.SATAVG", "-f", "null", "-"});
        String log = s.getAllLogsAsString();
        Matcher m = Pattern.compile("SATAVG=([0-9.]+)").matcher(log == null ? "" : log);
        double v = -1;
        while (m.find()) v = Double.parseDouble(m.group(1));
        return v;
    }

    private static boolean ff(String... args) {
        FFmpegSession s = FFmpegKit.executeWithArguments(args);
        if (!ReturnCode.isSuccess(s.getReturnCode())) {
            String log = s.getAllLogsAsString();
            Log.w(TAG, "ffmpeg failed: " + String.join(" ", args) + "\n" + (log == null ? "" : log.substring(Math.max(0, log.length() - 400))));
            return false;
        }
        return true;
    }

    private String md5(LibraryItem it) throws Exception {
        MessageDigest d = MessageDigest.getInstance("MD5");
        try (InputStream in = getContentResolver().openInputStream(Uri.parse(it.uri))) {
            byte[] b = new byte[1 << 16];
            int n;
            while ((n = in.read(b)) > 0) d.update(b, 0, n);
        }
        StringBuilder sb = new StringBuilder();
        for (byte x : d.digest()) sb.append(String.format(Locale.ROOT, "%02x", x));
        return sb.toString();
    }

    private static boolean near(double a, double b, double tol) { return Math.abs(a - b) <= tol; }

    private static String parent(String rel) { int i = rel.lastIndexOf('/'); return i < 0 ? "" : rel.substring(0, i); }

    private static String last(String rel) { return rel == null ? "?" : rel.substring(rel.lastIndexOf('/') + 1); }

    /** Every bench file to Recently deleted (never a permanent delete). */
    private void cleanUp() {
        try {
            List<String> keys = new ArrayList<>();
            for (LibraryItem it : made) if (it.folderPath != null) keys.add(it.folderPath);
            List<LibraryItem> cards = LibraryEditCopies.cards(this, keys);
            CountDownLatch l = new CountDownLatch(1);
            runOnUiThread(() -> LibraryEditCopies.remove(this, cards, (m, undo) -> l.countDown()));
            l.await(60, TimeUnit.SECONDS);
            line("INFO " + cards.size() + " bench files moved to Recently deleted");
        } catch (Throwable t) {
            line("INFO clean-up: " + t);
        }
    }
}
