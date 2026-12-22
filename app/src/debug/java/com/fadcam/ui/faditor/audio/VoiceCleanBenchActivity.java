package com.fadcam.ui.faditor.audio;

import android.app.Activity;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Locale;
import java.util.Random;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

/**
 * DEBUG ONLY. VOX-1 phone bench (tools/phone-queue entry vox1-bench):
 * <ol>
 *   <li>DeepFilterNet3 alone on 60 s of made-up noisy speech: seconds taken, at 4 and 1 threads.</li>
 *   <li>VOX-2: the room echo step (LocalVQE mask) alone on the same 60 s, at 4 and 1 threads, native heap growth.</li>
 *   <li>Each of the four new bakes end to end through {@link BakedAudioCache} (FFmpeg, the model, the hum
 *       finder, the mic polish, loudness): OK or the error, the time, and the file's length.</li>
 *   <li>UVR DeNoise-Lite (if its ONNX file and shape were pushed to files/vox/): network time for 60 s.</li>
 * </ol>
 * Lines go to logcat (tag VOXBENCH) and files/vox/bench.txt; "VOXBENCH DONE" ends the run.
 * {@code adb shell am start -n com.fadcam.beta/com.fadcam.ui.faditor.audio.VoiceCleanBenchActivity}
 */
public final class VoiceCleanBenchActivity extends Activity {
    private static final String TAG = "VOXBENCH";
    private TextView text;
    private File outFile;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        text = new TextView(this);
        text.setTextSize(12);
        text.setPadding(24, 48, 24, 24);
        ScrollView s = new ScrollView(this);
        s.addView(text);
        setContentView(s);
        File dir = new File(getExternalFilesDir(null), "vox");
        dir.mkdirs();
        outFile = new File(dir, "bench.txt");
        outFile.delete();
        new Thread(this::runAll, "vox-bench").start();
    }

    private void line(String s) {
        Log.i(TAG, s);
        try (FileWriter w = new FileWriter(outFile, true)) { w.write(s + "\n"); } catch (IOException ignored) { }
        runOnUiThread(() -> text.append(s + "\n"));
    }

    private void runAll() {
        try {
            line("cores " + Runtime.getRuntime().availableProcessors() + ", model " + android.os.Build.MODEL);
            File work = new File(getCacheDir(), "voxbench");
            deleteTree(work);
            work.mkdirs();
            // 1. DeepFilterNet3 alone, 60 s.
            File raw = new File(work, "in60.f32");
            writeRaw(raw, speechLike(60));
            for (int threads : new int[]{4, 1}) {
                File out = new File(work, "out60.f32");
                long t0 = System.nanoTime();
                try (DfnModel m = new OrtDfnModel(asset("deepfilternet3/enc.onnx"), asset("deepfilternet3/erb_dec.onnx"),
                        asset("deepfilternet3/df_dec.onnx"), threads)) {
                    long t1 = System.nanoTime();
                    DeepFilterNet.processFile(raw, out, m, true, null, null);
                    long t2 = System.nanoTime();
                    line(String.format(Locale.US, "dfn3 threads=%d: 60.0 s of audio in %.1f s (model load %.1f s), out %d of %d samples",
                            threads, (t2 - t1) / 1e9, (t1 - t0) / 1e9, out.length() / 4, raw.length() / 4));
                }
            }
            // 1b. VOX-2: the room echo step alone on the same 60 s (16 kHz copy by decimation here; the bake uses FFmpeg).
            {
                float[] x48 = speechLike(60), x16 = new float[x48.length / 3];
                for (int i = 0; i < x16.length; i++) x16[i] = (x48[3 * i] + x48[3 * i + 1] + x48[3 * i + 2]) / 3f;
                File r16 = new File(work, "in60_16.f32"), out = new File(work, "echo60.f32");
                writeRaw(r16, x16);
                for (int threads : new int[]{4, 1}) {
                    long native0 = android.os.Debug.getNativeHeapAllocatedSize();
                    long t0 = System.nanoTime();
                    try (EchoModel m = new OrtEchoModel(asset("localvqe/localvqe-v1.2.onnx"), threads)) {
                        long t1 = System.nanoTime();
                        RoomEcho.processFile(r16, raw, out, m, null, null);
                        long t2 = System.nanoTime();
                        line(String.format(Locale.US, "echo threads=%d: 60.0 s of audio in %.1f s (model load %.1f s), out %d of %d samples, native heap +%d MB",
                                threads, (t2 - t1) / 1e9, (t1 - t0) / 1e9, out.length() / 4, raw.length() / 4,
                                (android.os.Debug.getNativeHeapAllocatedSize() - native0) >> 20));
                    }
                }
            }
            // 2. The bakes end to end, on a 30 s WAV with hum.
            File wav = new File(work, "voice30.wav");
            writeWav(wav, speechLike(30));
            File project = new File(work, "project");
            project.mkdirs();
            BakedAudioCache cache = new BakedAudioCache(this);
            for (String chain : new String[]{VoiceCleanChains.NOISE, VoiceCleanChains.WIND, VoiceCleanChains.ECHO, VoiceCleanChains.ROOM, VoiceCleanChains.MIC, VoiceCleanChains.ALL}) {
                long t0 = System.nanoTime();
                String[] err = new String[1];
                BakedAudioCache.Result r = cache.bakeSync(project,
                        new BakedAudioCache.Request(Uri.fromFile(wav), 2000, 28000, chain), null, err);
                double secs = (System.nanoTime() - t0) / 1e9;
                if (r == null) line(String.format(Locale.US, "bake %s: FAIL after %.1f s: %s", chain, secs, err[0]));
                else line(String.format(Locale.US, "bake %s: OK in %.1f s, file %d ms (source clock, ends at 28000), %d KB",
                        chain, secs, durationMs(r.bakedFile), r.bakedFile.length() / 1024));
            }
            // 3. UVR DeNoise-Lite network, if pushed.
            denoiseLite();
            deleteTree(work);
        } catch (Throwable t) {
            line("ERROR " + t);
            Log.e(TAG, "bench failed", t);
        }
        line("VOXBENCH DONE");
    }

    /**
     * files/vox/denoise_lite.onnx plus files/vox/denoise_lite_shape.txt: one line per input,
     * "name dim dim dim ...", and a last line "windows N" = how many runs make 60 s of audio.
     */
    private void denoiseLite() throws Exception {
        File dir = new File(getExternalFilesDir(null), "vox");
        File model = new File(dir, "denoise_lite.onnx"), shape = new File(dir, "denoise_lite_shape.txt");
        if (!model.isFile() || !shape.isFile()) { line("denoise-lite: not pushed, skipped"); return; }
        java.util.List<String> lines = java.nio.file.Files.readAllLines(shape.toPath());
        int windows = 1;
        java.util.Map<String, long[]> inputs = new java.util.LinkedHashMap<>();
        for (String l : lines) {
            String[] p = l.trim().split("\\s+");
            if (p.length < 2) continue;
            if (p[0].equals("windows")) { windows = Integer.parseInt(p[1]); continue; }
            long[] dims = new long[p.length - 1];
            for (int i = 1; i < p.length; i++) dims[i - 1] = Long.parseLong(p[i]);
            inputs.put(p[0], dims);
        }
        OrtEnvironment env = OrtEnvironment.getEnvironment();
        for (int threads : new int[]{4, 1}) {
            OrtSession.SessionOptions o = new OrtSession.SessionOptions();
            o.setIntraOpNumThreads(threads);
            o.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
            try (OrtSession s = env.createSession(model.getPath(), o)) {
                java.util.Map<String, OnnxTensor> feed = new java.util.HashMap<>();
                Random r = new Random(1);
                for (java.util.Map.Entry<String, long[]> e : inputs.entrySet()) {
                    long n = 1;
                    for (long d : e.getValue()) n *= d;
                    float[] v = new float[(int) n];
                    for (int i = 0; i < v.length; i++) v[i] = r.nextFloat();
                    feed.put(e.getKey(), OnnxTensor.createTensor(env, FloatBuffer.wrap(v), e.getValue()));
                }
                try (OrtSession.Result warm = s.run(feed)) { /* first run pays the set-up */ }
                long t0 = System.nanoTime();
                for (int i = 0; i < windows; i++) try (OrtSession.Result res = s.run(feed)) { /* timing only */ }
                double secs = (System.nanoTime() - t0) / 1e9;
                line(String.format(Locale.US, "denoise-lite threads=%d: %d windows (60 s of audio) in %.1f s", threads, windows, secs));
                for (OnnxTensor t : feed.values()) t.close();
            }
        }
    }

    /** Made-up speech: gliding voiced syllables with formant-ish colour, pauses, hiss, room tone and 60 Hz hum. */
    private static float[] speechLike(int seconds) {
        int n = 48000 * seconds;
        float[] x = new float[n];
        Random r = new Random(7);
        double ph = 0, brown = 0;
        for (int i = 0; i < n; i++) {
            double t = i / 48000.0;
            double syl = Math.max(0, Math.sin(2 * Math.PI * 2.3 * t)) * (((int) (t / 1.7)) % 3 == 2 ? 0 : 1);
            double f0 = 120 + 25 * Math.sin(2 * Math.PI * 0.4 * t) + 10 * Math.sin(2 * Math.PI * 3.1 * t);
            ph += 2 * Math.PI * f0 / 48000;
            double v = 0;
            for (int h = 1; h <= 30; h++) {
                double f = h * f0, g = 1.0 / h;
                g *= 1 + 2.5 * Math.exp(-Math.pow((f - 700) / 250, 2)) + 1.5 * Math.exp(-Math.pow((f - 1200) / 300, 2));
                v += g * Math.sin(h * ph);
            }
            brown = 0.995 * brown + 0.02 * r.nextGaussian();
            x[i] = (float) (0.12 * syl * v + 0.006 * r.nextGaussian() + 0.02 * brown
                    + 0.004 * Math.sin(2 * Math.PI * 60 * t) + 0.002 * Math.sin(2 * Math.PI * 120 * t));
        }
        return x;
    }

    private static void writeRaw(File f, float[] x) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(x.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (float v : x) b.putFloat(v);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
    }

    private static void writeWav(File f, float[] x) throws IOException {
        ByteBuffer b = ByteBuffer.allocate(44 + x.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + x.length * 2).put("WAVE".getBytes()).put("fmt ".getBytes())
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(48000).putInt(96000)
                .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(x.length * 2);
        for (float v : x) b.putShort((short) Math.max(-32767, Math.min(32767, Math.round(v * 32767))));
        try (DataOutputStream o = new DataOutputStream(new FileOutputStream(f))) { o.write(b.array()); }
    }

    private byte[] asset(String name) throws IOException {
        try (java.io.InputStream in = getAssets().open(name)) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[1 << 16];
            for (int k; (k = in.read(buf)) > 0; ) out.write(buf, 0, k);
            return out.toByteArray();
        }
    }

    private static long durationMs(File f) {
        MediaMetadataRetriever m = new MediaMetadataRetriever();
        try {
            m.setDataSource(f.getPath());
            String d = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? -1 : Long.parseLong(d);
        } catch (RuntimeException e) {
            return -1;
        } finally {
            try { m.release(); } catch (Exception ignored) { }
        }
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }
}
