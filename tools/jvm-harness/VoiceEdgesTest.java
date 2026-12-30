package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Clean-ups the way a tired person meets them: two at once and one stopped, the app killed half-way, a file that has
 * gone, a clip with no sound, clips of a fifth of a second, stereo and 5.1.
 * run-voicepreview.py VoiceEdgesTest: the app's own bake, desktop FFmpeg, the real networks.
 */
public final class VoiceEdgesTest {
    static void check(boolean ok, String what) { VoicePreviewTest.check(ok, what); }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]), project = new File(dir, "project");
        project.mkdirs();
        BakedAudioCache cache = new BakedAudioCache(new Context());
        File cacheDir = new Context().getCacheDir();
        String[] err = new String[1];
        File talk = sound(dir, "talk.wav", 20, "1c");

        // killed half-way last time: hours of raw sound in the cache, a half-written copy in the project
        File bakes = new File(project, BakedAudioCache.BAKE_DIR);
        bakes.mkdirs();
        File raw = old(new File(cacheDir, "vox-in-123.f32")), clean = old(new File(cacheDir, "vox-clean-123.f32"));
        File dry = old(new File(cacheDir, "vox-clean-123.f32.dry")), other = old(new File(cacheDir, "someone-elses.f32"));
        File half = old(new File(bakes, "voice-0-9.m4a.0b9b0f1e-1111-2222-3333-444455556666.tmp"));
        File halfBefore = old(new File(bakes, "p5-voice.m4a.0b9b0f1e-1111-2222-3333-444455556666.tmp.before"));
        File keep = old(new File(bakes, "voice-0-9.m4a"));
        BakedAudioCache.sweepLeftovers(new Context(), project);
        check(!raw.exists() && !clean.exists() && !dry.exists(), "the raw sound a killed clean-up left in the cache is cleared");
        check(!half.exists() && !halfBefore.exists(), "so is its half-written copy in the project");
        check(keep.exists() && other.exists(), "a finished copy and other people's files are left alone");

        // two at once: stop the first, the second goes on
        File a = sound(dir, "a.wav", 20, "1c"), b = sound(dir, "b.wav", 6, "1c");
        CompletableFuture<String> endA = new CompletableFuture<>(), endB = new CompletableFuture<>();
        CompletableFuture<Void> aRuns = new CompletableFuture<>();
        BakedAudioCache.Ticket ta = cache.bakeAsync(project, VoiceLoudnessTest.req(a, 20, VoiceCleanChains.WIND),
                f -> { if (f > 0.1f) aRuns.complete(null); }, (r, e) -> endA.complete(e == null ? "done" : e));
        cache.bakeAsync(project, VoiceLoudnessTest.req(b, 6, VoiceCleanChains.WIND), null, (r, e) -> endB.complete(e == null ? "done" : e));
        aRuns.get(120, TimeUnit.SECONDS);
        ta.cancel();
        check(endA.get(60, TimeUnit.SECONDS).contains("cancelled"), "stopping one clip's clean-up stops it (" + endA.get() + ")");
        check("done".equals(endB.get(120, TimeUnit.SECONDS)), "and the other clip's goes on to the end (" + endB.get() + ")");
        String again = finish(cache, project, a, 20);
        check("done".equals(again), "the stopped one can be asked for again (" + again + ")");

        // two pieces of one recording share one clean-up: stopping one leaves it running for the other
        File s = sound(dir, "shared.wav", 12, "1c");
        CompletableFuture<String> one = new CompletableFuture<>(), two = new CompletableFuture<>();
        BakedAudioCache.Ticket t1 = cache.bakeAsync(project, VoiceLoudnessTest.req(s, 12, VoiceCleanChains.WIND), null, (r, e) -> one.complete(e == null ? "done" : e));
        cache.bakeAsync(project, VoiceLoudnessTest.req(s, 12, VoiceCleanChains.WIND), null, (r, e) -> two.complete(e == null ? "done" : e));
        t1.cancel();
        check(one.get(5, TimeUnit.SECONDS).contains("cancelled"), "the piece that was stopped hears so at once");
        check("done".equals(two.get(120, TimeUnit.SECONDS)), "the other piece still gets the clean-up they shared (" + two.get() + ")");

        // killed during the second of two: the note that it was running must still be there after the first ends
        File c = sound(dir, "c.wav", 3, "1c"), d = sound(dir, "d.wav", 14, "1c");
        CompletableFuture<Boolean> noteAfterFirst = new CompletableFuture<>();
        CompletableFuture<String> endD = new CompletableFuture<>();
        cache.bakeAsync(project, VoiceLoudnessTest.req(c, 3, VoiceCleanChains.WIND), null, (r, e) -> noteAfterFirst.complete(BakedAudioCache.runningMarker(project).isFile()));
        cache.bakeAsync(project, VoiceLoudnessTest.req(d, 14, VoiceCleanChains.WIND), null, (r, e) -> endD.complete(e));
        check(noteAfterFirst.get(120, TimeUnit.SECONDS), "with a second one still to do, the note that a clean-up is running stays");
        endD.get(120, TimeUnit.SECONDS);
        check(!BakedAudioCache.runningMarker(project).isFile(), "and it goes when the last one ends");

        // words a person can read
        File gone = new File(dir, "gone.wav");
        for (String chain : new String[]{VoiceCleanChains.WIND, BakedAudioCache.CHAIN_LOUDNORM, BakedAudioCache.CHAIN_DENOISE}) {
            cache.bakeSync(project, VoiceLoudnessTest.req(gone, 5, chain), null, err);
            check(plain(err[0]), "a file that is gone, " + chain + ": " + err[0]);
        }
        File picture = new File(dir, "silentfilm.mp4");
        ffmpeg("-f", "lavfi", "-i", "color=c=red:s=64x64:d=3", "-pix_fmt", "yuv420p", picture.getPath());
        for (String chain : new String[]{VoiceCleanChains.WIND, BakedAudioCache.CHAIN_LOUDNORM, BakedAudioCache.CHAIN_DENOISE}) {
            cache.bakeSync(project, VoiceLoudnessTest.req(picture, 3, chain), null, err);
            check(plain(err[0]) && err[0].contains("no sound"), "a video with no sound, " + chain + ": " + err[0]);
        }
        check(BakedAudioCache.plainVoiceError("write failed: ENOSPC (No space left on device)").contains("free space")
                && BakedAudioCache.plainVoiceError("FFmpeg step failed (1): No space left on device").contains("free space"),
                "a phone that fills up half-way says it is out of space");

        if ("hangs".equals(System.getProperty("silent.start"))) System.out.println("NOT RUN: pieces cut from the middle of a clip: this ffmpeg never finishes a sound that begins silent");
        else pieces(cache, project, talk);

        // stereo, 5.1
        for (String layout : new String[]{"stereo", "5.1"}) {
            File many = sound(dir, "l" + layout + ".wav", 6, layout);
            BakedAudioCache.Result r = cache.bakeSync(project, VoiceLoudnessTest.req(many, 6, VoiceCleanChains.WIND), null, err);
            float[] got = r == null ? new float[0] : VoicePreviewTest.decode(r.bakedFile);
            check(Math.abs(got.length / 48000.0 - 6) < 0.1, String.format(Locale.US, "%s sound is cleaned whole (%.2f s) %s", layout, got.length / 48000.0, err[0]));
        }
        String[] left = cacheDir.list((x, n) -> n.startsWith("vox-"));
        check(left == null || left.length == 0, "nothing is left in the cache afterwards");
        VoicePreviewTest.finish();
    }

    /** What is cut from the middle of a clip; its copy begins with silence, so that it stays in its place. */
    static void pieces(BakedAudioCache cache, File project, File talk) throws Exception {
        String[] err = new String[1];
        // a trimmed piece: every packet of the saved copy follows the last one, at 48 kHz
        for (String chain : new String[]{VoiceCleanChains.ALL, BakedAudioCache.CHAIN_LOUDNORM, BakedAudioCache.CHAIN_FIX, BakedAudioCache.CHAIN_DENOISE}) {
            BakedAudioCache.Result r = cache.bakeSync(project, new BakedAudioCache.Request(Uri.fromFile(talk), 7000, 11000, chain), null, err);
            String clock = r == null ? err[0] : clock(r.bakedFile);
            check("48000 Hz, 0 jumps".equals(clock), "a piece cut from the middle, " + chain + ", has an even clock (" + clock + ")");
        }

        // a cleaned piece dragged wider: its copy's own name says how far the clean sound goes
        BakedAudioCache.Result piece = cache.bakeSync(project, new BakedAudioCache.Request(Uri.fromFile(talk), CleanSpan.from(8000), CleanSpan.to(10000, 20000), VoiceCleanChains.WIND), null, err);
        CleanSpan span = CleanSpan.of(piece.bakedFile.getPath());
        check(span != null && span.startMs == 3000 && span.endMs == 15000 && span.chain.equals(VoiceCleanChains.WIND), "a piece of 8 to 10 s is cleaned from 3 to 15 s");
        float[] wide = VoicePreviewTest.decode(piece.bakedFile);
        check(loud(wide, 13.2, 14.8) > 0.0005 && loud(wide, 0.2, 2.8) == 0, "there is sound in the spare part, none before it");
        check(!span.misses(8000, 10000) && !span.misses(3000, 15000) && span.misses(2000, 10000) && span.misses(8000, 16000), "dragged a little it still covers the clip; past that it says so");
        check(CleanSpan.from(1000) == 0 && CleanSpan.to(19000, 20000) == 20000 && CleanSpan.to(19000, 0) == 19000, "never past the recording's own ends");
        check(CleanSpan.of("/x/voice-v3-0123.m4a") == null && CleanSpan.of(null) == null, "a copy whose name does not say is left alone");

        // very short
        for (int ms : new int[]{200, 1000}) {
            BakedAudioCache.Result r = cache.bakeSync(project, new BakedAudioCache.Request(Uri.fromFile(talk), 5000, 5000 + ms, VoiceCleanChains.ALL), null, err);
            float[] got = r == null ? new float[0] : VoicePreviewTest.decode(r.bakedFile);
            check(Math.abs(got.length / 48.0 - (5000 + ms)) < 60, String.format(Locale.US, "a %d ms piece is cleaned, in its own place (%.0f ms) %s", ms, got.length / 48.0, err[0]));
        }
    }

    static double loud(float[] x, double from, double to) {
        double e = 0;
        int a = (int) (from * 48000), b = Math.min(x.length, (int) (to * 48000));
        for (int i = a; i < b; i++) e += x[i] * x[i];
        return b <= a ? 0 : Math.sqrt(e / (b - a));
    }

    static boolean plain(String s) {
        return s != null && !s.contains("://") && !s.contains("rc=") && !s.contains("tail") && !s.contains("[") && !s.contains("Error");
    }

    static String finish(BakedAudioCache cache, File project, File f, int seconds) {
        String[] err = new String[1];
        return cache.bakeSync(project, VoiceLoudnessTest.req(f, seconds, VoiceCleanChains.WIND), null, err) != null ? "done" : err[0];
    }

    static File old(File f) throws Exception {
        java.nio.file.Files.write(f.toPath(), new byte[2048]);
        f.setLastModified(System.currentTimeMillis() - 3_600_000);
        return f;
    }

    /** A voice-like buzz in noise; {@code layout}: 1c, stereo or 5.1. */
    static File sound(File dir, String name, int seconds, String layout) throws Exception {
        File f = new File(dir, name), mono = layout.equals("1c") ? f : new File(dir, "m-" + name);
        float[] x = new float[48000 * seconds];
        java.util.Random r = new java.util.Random(name.hashCode());
        double ph = 0;
        for (int i = 0; i < x.length; i++) {
            ph += 2 * Math.PI * (170 + 40 * Math.sin(i / 9000.0)) / 48000;
            x[i] = (float) (0.05 * ((i / 9000) % 2) * (Math.sin(ph) + 0.5 * Math.sin(2 * ph)) + 0.002 * r.nextGaussian());
        }
        VoiceWindTest.writeWav(mono, x);
        if (mono != f) ffmpeg("-i", mono.getPath(), "-af", layout.equals("stereo") ? "pan=stereo|c0=c0|c1=0.5*c0" : "pan=5.1|c0=0.3*c0|c1=0.3*c0|c2=c0|c3=0*c0|c4=0*c0|c5=0*c0", f.getPath());
        return f;
    }

    /** The sample rate, and how many packets do not start where the one before ended. */
    static String clock(File f) throws Exception {
        Process p = new ProcessBuilder("ffprobe", "-v", "error", "-select_streams", "a", "-show_entries", "stream=sample_rate:packet=pts", "-of", "csv=p=0", f.getPath()).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        java.util.List<Long> n = new java.util.ArrayList<>();
        for (String s : new String(p.getInputStream().readAllBytes()).split("\\s+")) if (!s.isEmpty()) n.add(Long.parseLong(s.replace(",", "")));
        long rate = n.remove(n.size() - 1);
        int jumps = 0;
        for (int i = 1; i < n.size(); i++) if (n.get(i) - n.get(i - 1) != 1024) jumps++;
        return rate + " Hz, " + jumps + " jumps";
    }

    static void ffmpeg(String... a) throws Exception {
        java.util.List<String> cmd = new java.util.ArrayList<>(java.util.Arrays.asList("ffmpeg", "-nostdin", "-v", "error", "-y"));
        cmd.addAll(java.util.Arrays.asList(a));
        Process p = new ProcessBuilder(cmd).inheritIO().start();
        if (p.waitFor() != 0) throw new IllegalStateException("ffmpeg " + String.join(" ", a));
    }
}
