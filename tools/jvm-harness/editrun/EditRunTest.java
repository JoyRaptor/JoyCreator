package com.fadcam.ui.player.edit;

import android.content.Context;
import android.net.Uri;

import com.arthenica.ffmpegkit.FFmpegKitConfig;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.util.SilenceDetector;
import com.fadcam.ui.library.LibraryEditCopies;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.library.LibraryKind;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The player's real edit runner on this computer, with the PC's ffmpeg (W1-P014 hunt, 12-25): a very long talk, a video
 * without sound, the file renamed or gone, a phone that fills up, leaving halfway. One case to a process.
 */
public final class EditRunTest {
    private static final Context C = new Context();
    private static File dir;
    private static int failed;

    public static void main(String[] a) throws Exception {
        dir = Files.createTempDirectory("editrun").toFile();
        File work = new File(C.getCacheDir(), "player-edit");
        try {
            switch (a[0]) {
                case "leftovers": {        // the app was killed halfway: the next start clears what it left
                    File v = clip("short", 3, true);
                    new File(work, "captions-1").mkdirs();
                    Files.write(new File(work, "edit-1.mp4").toPath(), new byte[1000]);
                    Files.write(new File(work, "captions-1/line-0.png").toPath(), new byte[10]);
                    show(item(v));
                    check("half-made files of an app that was killed are cleared", files(work).isEmpty(), "" + files(work));
                    break;
                }
                case "open-while-busy": {  // leaving a long edit, opening another edited video
                    LibraryItem one = item(clip("long", 60, true)), two = item(clip("other", 3, true));
                    EditStackStore.change(C, s -> s.add(LibraryEditCopies.keyOf(two), new EditStack.Step("turn_right", null, 0), 1));
                    CountDownLatch end = new CountDownLatch(1);
                    AtomicReference<QuickEditRunner.Outcome> first = new AtomicReference<>();
                    QuickEditRunner.run(C, one, Uri.parse(one.uri), QuickEdits.byId(QuickEdits.SPEED), value("times", 1.5), 0, listen(first, end));
                    QuickEditRunner.Outcome o = show(two);
                    check("a video opened while an edit is being made still shows its own edits", o != null && o.edited(), o == null ? "no answer" : o.said);
                    end.await(60, TimeUnit.SECONDS);
                    check("and the edit is finished", first.get() != null && first.get().changed, "" + (first.get() == null ? null : first.get().said));
                    break;
                }
                case "phone-fills-up": {
                    LibraryItem it = item(clip("long", 120, true));
                    EditStackStore.freeOverride = 5L << 30;
                    FFmpegKitConfig.whileRunning = () -> EditStackStore.freeOverride = 30L << 20;
                    QuickEditRunner.Outcome o = run(it, QuickEdits.SPEED, value("times", 1.5));
                    FFmpegKitConfig.whileRunning = null;
                    check("an edit stops before the phone is full", !o.changed, o.said);
                    check("and says so in plain words", o.said.contains("full") && !o.said.contains("FFmpeg") && !o.said.contains("Stopped"), o.said);
                    int tries = FFmpegKitConfig.RAN.size();
                    FFmpegKitConfig.RAN.clear();
                    check("nothing half-made is left", files(work).isEmpty(), "" + files(work));
                    check("no edit is on", EditStackStore.read(C).steps(LibraryEditCopies.keyOf(it)).isEmpty(), "one is");
                    EditStackStore.freeOverride = 5L << 30;
                    o = run(it, QuickEdits.SPEED, value("times", 1.5));
                    check("with room again it works", o.changed, o.said);
                    check("full, it was not tried again another way", tries == FFmpegKitConfig.RAN.size(), tries + " tries, " + FFmpegKitConfig.RAN.size() + " with room");
                    break;
                }
                case "already-full": {     // nothing is begun that cannot end
                    LibraryItem it = item(clip("short", 3, true));
                    EditStackStore.freeOverride = 30L << 20;
                    QuickEditRunner.Outcome o = run(it, QuickEdits.SPEED, value("times", 1.5));
                    check("a full phone is said at once", !o.changed && o.said.contains("full") && FFmpegKitConfig.RAN.isEmpty(), o.said + " " + FFmpegKitConfig.RAN.size());
                    break;
                }
                case "auto-fix-looks-at-all": {
                    File v = new File(dir, "half.mp4");
                    sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=white:s=96x54:r=5:d=600", "-f", "lavfi", "-i", "color=black:s=96x54:r=5:d=600",
                            "-filter_complex", "[0][1]concat=n=2:v=1:a=0", "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", v.getPath());
                    work.mkdirs();
                    byte[] rgb = QuickEditRunner.sampleRgb(() -> v.getPath(), MediaProbe.read(v.getPath(), "half.mp4", 0), work, 1);
                    long sum = 0;
                    for (byte b : rgb) sum += b & 255;
                    double mean = sum / (double) rgb.length;
                    check("Auto fix looks at the whole of a 20 minute video (white, then black)", mean > 90 && mean < 165, "mean " + mean + " of " + rgb.length + " bytes");
                    check("eight frames of it", rgb.length == QuickEditRunner.SAMPLE_PIXELS * 3, "" + rgb.length);
                    check("and leaves nothing", files(work).isEmpty(), "" + files(work));
                    break;
                }
                case "two-hours": {        // a pause every four seconds for two hours
                    File v = new File(dir, "talk.mp4");
                    sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc=s=96x54:r=10:d=7200", "-f", "lavfi", "-i", "anullsrc=r=48000:cl=mono:d=7200",
                            "-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "32k", "-shortest", v.getPath());
                    SilenceDetector.keeps = len -> {
                        List<long[]> k = new ArrayList<>();
                        for (long t = 0; t < len; t += 4000) k.add(new long[]{t, Math.min(len, t + 3000)});
                        return k;
                    };
                    long t0 = System.currentTimeMillis();
                    QuickEditRunner.Outcome o = run(item(v), QuickEdits.SILENCES, value("strength", 50));
                    System.out.println("two hours, 1800 pauses: " + (System.currentTimeMillis() - t0) / 1000 + " s, " + o.said);
                    MediaFacts f = o.version == null ? null : MediaProbe.read(o.version.getPath(), "x.mp4", 0);
                    check("1800 pauses go from a two hour talk", f != null && Math.abs(f.durationMs - 5_400_000) < 2000, f == null ? o.said : f.durationMs + " ms");
                    break;
                }
                case "renamed-meanwhile": {
                    File home = Files.createTempDirectory("editrun-home").toFile();
                    JoyFolderHome.root = home;
                    LibraryItem it = item(clip("long", 90, true));
                    it.folderPath = "Old.mp4";
                    EditStackStore.read(C);
                    CountDownLatch end = new CountDownLatch(1);
                    AtomicReference<QuickEditRunner.Outcome> o = new AtomicReference<>();
                    QuickEditRunner.run(C, it, Uri.parse(it.uri), QuickEdits.byId(QuickEdits.SPEED), value("times", 1.5), 0, listen(o, end));
                    while (FFmpegKitConfig.RAN.isEmpty()) Thread.sleep(20);
                    JoyFolder jf = JoyFolderHome.open(C);
                    JoyFolderHome.io().submit(() -> EditStackStore.renamedOnFolder(C, jf, "Old.mp4", "Holiday.mp4")).get();
                    boolean midway = end.getCount() == 1;
                    end.await(90, TimeUnit.SECONDS);
                    check("the rename came while the edit was being made", midway, "too late");
                    check("an edit follows its video when that is renamed meanwhile", EditStackStore.read(C).edited("Holiday.mp4"), "" + EditStackStore.read(C).sources());
                    check("and leaves nothing under the old name", !EditStackStore.read(C).sources().contains("Old.mp4"), "" + EditStackStore.read(C).sources());
                    it.folderPath = "Holiday.mp4";
                    FFmpegKitConfig.RAN.clear();
                    check("its picture is there at once", show(it).edited() && FFmpegKitConfig.RAN.isEmpty(), "made again");
                    break;
                }
                case "stop-while-listening": {
                    File v = new File(dir, "talk.wav"), song = clip("song", 5, true);
                    sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=f=300:r=48000:d=7200", "-c:a", "flac", "-f", "matroska", v.getPath());
                    LibraryItem it = item(v);
                    CountDownLatch end = new CountDownLatch(1);
                    AtomicReference<QuickEditRunner.Outcome> o = new AtomicReference<>();
                    QuickEditRunner.run(C, it, Uri.parse(it.uri), QuickEdits.byId(QuickEdits.MUSIC), Collections.emptyMap(),
                            Collections.singletonMap("file", song.getPath()), 0, listen(o, end));
                    while (FFmpegKitConfig.RAN.isEmpty()) Thread.sleep(5);
                    Thread.sleep(100);
                    long t0 = System.currentTimeMillis();
                    QuickEditRunner.stop();
                    end.await(120, TimeUnit.SECONDS);
                    long ms = System.currentTimeMillis() - t0;
                    check("Stop lets go at once while it listens to a two hour voice", ms < 700 && QuickEditRunner.STOPPED.equals(o.get().said), ms + " ms, " + o.get().said);
                    check("and goes no further", FFmpegKitConfig.RAN.size() == 1, "" + FFmpegKitConfig.RAN.size());
                    break;
                }
                case "no-sound": {         // every edit offered on a video without sound works on it
                    File v = clip("silent", 6, false);
                    LibraryItem it = item(v);
                    for (QuickEdit e : QuickEdits.forFile(true, false)) {
                        if (java.util.Arrays.asList(QuickEdits.STEADY, QuickEdits.LOCK_EYES, QuickEdits.FOLLOW_TALL, QuickEdits.FOLLOW_SQUARE,
                                QuickEdits.BLUR_FACES, QuickEdits.SOUND_LOOK, QuickEdits.TITLE).contains(e.id)) continue;   // these draw
                        Map<String, Double> vals = new HashMap<>();
                        for (QuickEdit.Value x : e.values) vals.put(x.arg, e.start(x, 2, 6));
                        AtomicReference<QuickEditRunner.Outcome> o = new AtomicReference<>();
                        CountDownLatch end = new CountDownLatch(1);
                        Map<String, String> tx = e.id.equals(QuickEdits.MUSIC) ? Collections.singletonMap("file", clip("song", 2, true).getPath()) : Collections.emptyMap();
                        QuickEditRunner.run(C, it, Uri.parse(it.uri), e, vals, tx, 2, listen(o, end));
                        end.await(60, TimeUnit.SECONDS);
                        boolean ok = o.get().changed || o.get().copy != null || !o.get().said.startsWith("That didn't work");
                        check(e.id + " on a video without sound", ok, o.get().said);
                        if (o.get().changed) undo(it);
                    }
                    break;
                }
                case "gone": {             // the original was deleted in another app
                    File v = clip("short", 3, true);
                    LibraryItem it = item(v);
                    run(it, QuickEdits.TURN_RIGHT, Collections.emptyMap());
                    run(it, QuickEdits.SPEED, value("times", 1.5));
                    v.delete();
                    check("its edited version still plays", show(it).edited(), "no");
                    QuickEditRunner.Outcome o = run(it, QuickEdits.CUT_AFTER, value("at", 1));
                    check("and can be edited further", o.changed, o.said);
                    LibraryItem other = item(new File(dir, "never.mp4"));
                    o = run(other, QuickEdits.SPEED, value("times", 1.5));
                    check("a file that is gone is said plainly", !o.changed && !o.said.startsWith("That didn't work"), o.said);
                    break;
                }
                default: throw new IllegalArgumentException(a[0]);
            }
        } finally {
            wipe(dir);
            wipe(C.getCacheDir());
        }
        Runtime.getRuntime().halt(failed == 0 ? 0 : 1);
    }

    private static LibraryItem item(File f) {
        LibraryItem i = new LibraryItem(f.getName(), LibraryKind.EXPORTS, f.getName(), 0, f.length(), false);
        i.uri = f.getPath();
        i.fileName = f.getName();
        return i;
    }

    private static File clip(String name, int s, boolean sound) throws Exception {
        File f = new File(dir, name + ".mp4");
        List<String> c = new ArrayList<>(java.util.Arrays.asList("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=" + s));
        if (sound) c.addAll(java.util.Arrays.asList("-f", "lavfi", "-i", "sine=f=300:r=48000:d=" + s, "-c:a", "aac"));
        c.addAll(java.util.Arrays.asList("-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", f.getPath()));
        sh(c.toArray(new String[0]));
        return f;
    }

    private static QuickEditRunner.Outcome run(LibraryItem it, String id, Map<String, Double> v) throws Exception {
        CountDownLatch end = new CountDownLatch(1);
        AtomicReference<QuickEditRunner.Outcome> o = new AtomicReference<>();
        QuickEditRunner.run(C, it, Uri.parse(it.uri), QuickEdits.byId(id), v, 0, listen(o, end));
        if (!end.await(30, TimeUnit.MINUTES)) throw new IllegalStateException("no answer");
        return o.get();
    }

    private static QuickEditRunner.Outcome show(LibraryItem it) throws Exception {
        CountDownLatch end = new CountDownLatch(1);
        AtomicReference<QuickEditRunner.Outcome> o = new AtomicReference<>();
        QuickEditRunner.show(C, it, Uri.parse(it.uri), listen(o, end));
        end.await(90, TimeUnit.SECONDS);
        return o.get();
    }

    private static void undo(LibraryItem it) throws Exception {
        CountDownLatch end = new CountDownLatch(1);
        QuickEditRunner.undo(C, it, Uri.parse(it.uri), listen(new AtomicReference<>(), end));
        end.await(60, TimeUnit.SECONDS);
    }

    private static QuickEditRunner.Listener listen(AtomicReference<QuickEditRunner.Outcome> into, CountDownLatch end) {
        return new QuickEditRunner.Listener() {
            @Override public void progress(int percent) { }
            @Override public void done(QuickEditRunner.Outcome o) { into.set(o); end.countDown(); }
        };
    }

    private static Map<String, Double> value(String k, double v) { return Collections.singletonMap(k, v); }

    private static List<String> files(File d) {
        List<String> out = new ArrayList<>();
        File[] all = d.listFiles();
        if (all != null) for (File f : all) out.add(f.getName());
        return out;
    }

    private static void sh(String... c) throws Exception {
        Process p = new ProcessBuilder(c).inheritIO().start();
        if (p.waitFor() != 0) throw new IllegalStateException("ffmpeg could not make the clip");
    }

    /** Only the test's own temporary folders. */
    private static void wipe(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) wipe(x);
        f.delete();
    }

    private static void check(String what, boolean ok, String why) {
        if (!ok) failed++;
        System.out.println((ok ? "PASS " : "FAIL ") + what + (ok ? "" : ": " + why));
    }
}
