package com.fadcam.ui.faditor.audio;

import android.content.Context;
import android.net.Uri;

import java.io.File;
import java.util.Locale;

/**
 * A clean-up of a very long voice recording (MINUTES, 120 by default) in the memory a phone gives an app (JC_XMX=256m), as
 * the recorder writes it: one WAV, 44.1 kHz, one side. run-voicepreview.py VoiceLongTest; CHAIN picks the clean-up.
 */
public final class VoiceLongTest {
    static void check(boolean ok, String what) { VoicePreviewTest.check(ok, what); }

    public static void main(String[] args) throws Exception {
        File dir = new File(args[0]), project = new File(dir, "project");
        project.mkdirs();
        int minutes = Integer.parseInt(System.getenv().getOrDefault("MINUTES", "120"));
        String chain = System.getenv().getOrDefault("CHAIN", VoiceCleanChains.ALL);
        File part = new File(dir, "part.wav"), all = new File(dir, "long.wav");
        VoicePreviewTest.writeVoiceInNoise(part, 40);
        VoiceEdgesTest.ffmpeg("-stream_loop", "-1", "-i", part.getPath(), "-t", String.valueOf(minutes * 60), "-ac", "1", "-ar", "44100", all.getPath());
        part.delete();
        long[] most = {0};
        Thread watch = new Thread(() -> {
            Runtime r = Runtime.getRuntime();
            while (!Thread.interrupted()) {
                most[0] = Math.max(most[0], r.totalMemory() - r.freeMemory());
                try { Thread.sleep(200); } catch (InterruptedException e) { return; }
            }
        });
        watch.setDaemon(true);
        watch.start();
        long began = System.nanoTime(), ms = minutes * 60_000L;
        long told = BakedAudioCache.takesMs(new Context(), chain, ms);
        java.util.List<Float> bar = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        String[] err = new String[1];
        BakedAudioCache.Result r = new BakedAudioCache(new Context()).bakeSync(project, new BakedAudioCache.Request(Uri.fromFile(all), 0, ms, chain), bar::add, err);
        long took = (System.nanoTime() - began) / 1_000_000;
        check(r != null, minutes + " minutes, " + chain + ": cleaned (" + err[0] + ")");
        System.out.printf(Locale.US, "  told %d s, took %d s, most memory %d MB of %d%n", told / 1000, took / 1000, most[0] >> 20, Runtime.getRuntime().maxMemory() >> 20);
        if (r != null) {
            android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever();
            m.setDataSource(r.bakedFile.getPath());
            long long1 = Long.parseLong(m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));
            check(Math.abs(long1 - ms) < 100, "it is as long as it was (" + long1 + " of " + ms + " ms)");
        }
        boolean up = true;
        for (int i = 1; i < bar.size(); i++) up &= bar.get(i) >= bar.get(i - 1);
        check(up && bar.size() > 10, "its bar only goes up (" + bar.size() + " steps)");
        File[] left = new Context().getCacheDir().listFiles((d, n) -> n.startsWith("vox-"));
        check(left == null || left.length == 0, "none of its raw sound is left behind");
        VoicePreviewTest.finish();
    }
}
