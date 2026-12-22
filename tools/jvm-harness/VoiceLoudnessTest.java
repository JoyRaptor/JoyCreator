package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.util.Locale;

/**
 * "Could not measure the loudness" (seen in Studio and the player, 12-22): FFmpeg's measurement reaches us from another
 * thread and could still be on its way when it was read, and a finished clean-up was thrown away for it. Here the text is
 * made to come 400 ms late, not at all, or as silence's "-inf"; the cleaned sound must survive every time.
 * run-voicepreview.py VoiceLoudnessTest: the app's own bake, desktop FFmpeg, the real networks.
 */
public final class VoiceLoudnessTest {
    static void check(boolean ok, String what) { VoicePreviewTest.check(ok, what); }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]), project = new File(dir, "project");
        project.mkdirs();
        File src = new File(dir, "quiet.wav"), silent = new File(dir, "silent.wav");
        float[] x = new float[48000 * 12];
        java.util.Random r = new java.util.Random(4);
        double ph = 0;
        for (int i = 0; i < x.length; i++) {
            ph += 2 * Math.PI * (170 + 40 * Math.sin(i / 9000.0)) / 48000;
            x[i] = (float) (0.03 * ((i / 9000) % 2) * (Math.sin(ph) + 0.5 * Math.sin(2 * ph)) + 0.002 * r.nextGaussian());
        }
        VoiceWindTest.writeWav(src, x);
        VoiceWindTest.writeWav(silent, new float[48000 * 6]);
        BakedAudioCache cache = new BakedAudioCache(new Context());
        String[] err = new String[1];

        System.setProperty("ffmpeg.late", "400");
        BakedAudioCache.Result late = cache.bakeSync(project, req(src, 12, VoiceCleanChains.WIND), null, err);
        check(late != null, "the measurement comes 400 ms late: the clean-up waits for it (" + err[0] + ")");
        if (late != null) {
            double lufs = VoiceWindTest.lufs(late.bakedFile);
            check(Math.abs(lufs + 16) < 1.5 && late.levelled, String.format(Locale.US, "and uses it (%.1f LUFS)", lufs));
        }
        BakedAudioCache.Result even = cache.bakeSync(project, req(src, 12, BakedAudioCache.CHAIN_LOUDNORM), null, err);
        check(even != null && Math.abs(VoiceWindTest.lufs(even.bakedFile) + 16) < 1.5, "Even out loudness waits for it too (" + err[0] + ")");

        for (String how : new String[]{"says nothing", "fails"}) {
            System.setProperty("ffmpeg.measure", how);
            BakedAudioCache.Result kept = cache.bakeSync(project, req(src, how.equals("fails") ? 10 : 11, VoiceCleanChains.WIND), null, err);
            check(kept != null, "the measurement " + how + ": the finished clean-up is kept (" + err[0] + ")");
            if (kept == null) continue;
            float[] got = VoicePreviewTest.decode(kept.bakedFile);
            check(!kept.levelled && got.length > 48000 * 9, String.format(Locale.US, "whole (%.1f s), and it says its loudness was left alone", got.length / 48000.0));
            System.setProperty("ffmpeg.measure", "");
            BakedAudioCache.Result again = cache.bakeSync(project, req(src, how.equals("fails") ? 10 : 11, VoiceCleanChains.WIND), null, err);
            check(again != null && again.levelled && !again.bakedFile.equals(kept.bakedFile) && kept.bakedFile.isFile(),
                    "asked for again it is measured again, not handed the unlevelled one, which stays for the clip that uses it");
        }
        System.setProperty("ffmpeg.late", "0");
        BakedAudioCache.Result quiet = cache.bakeSync(project, req(silent, 6, VoiceCleanChains.WIND), null, err);
        check(quiet != null && !quiet.levelled, "a silent clip, which has no loudness, is kept as it is (" + err[0] + ")");
        VoicePreviewTest.finish();
    }

    static BakedAudioCache.Request req(File f, int seconds, String chain) { return new BakedAudioCache.Request(Uri.fromFile(f), 0, seconds * 1000L, chain); }
}
