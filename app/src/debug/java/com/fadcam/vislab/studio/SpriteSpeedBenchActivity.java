package com.fadcam.vislab.studio;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.vislab.audio.HitCounts;
import com.fadcam.vislab.gl.SpriteClock;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * DEBUG ONLY. VL-c / review V4 on a real phone: a Sprite layer shows the same frame when Studio's preview is sent to a
 * moment (seeks in random order, a reverse scrub, a forward run) as the export draws at that moment.
 *
 * <p>Both sides go through the app's real entry points, the ones the editor and the exporter call:
 * {@link StudioVis#previewFrame} with a preview key (what WaveformOverlayView asks, never waiting, called back when the
 * picture is in) and {@link StudioVis#renderBlocking} with an export key (what CompositeExportOverlay asks, frame by
 * frame from 0 at 30 fps on a renderer of its own). Each has its own VisRenderer, SpriteLayers slot and SpriteClock,
 * on the real GPU, the sheet loaded through Sprite Lab's own renderer, the sound through Studio's PCM copy and
 * {@link SoundHits}. The frame shown is read back from the picture: every frame of the TEST sheet is one flat colour,
 * calibrated first by holding each frame (Play = Hold one frame).</p>
 *
 * <p>Cases: own speed 1.5x and 0.7x (sheet 10 fps, 7 frames), a frame per beat and a frame per kick on a made 120 bpm
 * kick track (exact counts, awaited as the export's warm-up awaits them). Each case runs again as a CONTROL with the
 * old clock planted ({@link SpriteClock#benchFaultOldTicks}: frames ticked, beats counted as heard), which must
 * mismatch. Nothing of the owner's is read or written: the sheet and the sound are made in the app's files.</p>
 *
 * <pre>adb shell am start -n com.fadcam.beta/com.fadcam.vislab.studio.SpriteSpeedBenchActivity
 * results: adb logcat -s V4Bench   ("result case=speed1.5 moments=80 mismatches=0 exportFrames=7 unread=0" ..., "done")</pre>
 */
public final class SpriteSpeedBenchActivity extends Activity {

    private static final String TAG = "V4Bench";
    private static final int EXPORT_W = 128, EXPORT_H = 128, PREVIEW_W = 96, PREVIEW_H = 96;
    /** Flat, full-strength colours: they survive the sprite shader's gamma and stay far apart. */
    private static final int[] SHEET = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.MAGENTA, Color.CYAN, Color.WHITE};
    private static final float SHEET_FPS = 10f;
    private static final int RATE = 22050, SOUND_SECONDS = 10, BPM = 120;
    private static final VisControls AS_MADE = new VisControls(1f, 1f, 0f, 1f, 1f);

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        new Thread(this::run, "V4Bench").start();
    }

    private void run() {
        try {
            File dir = new File(getFilesDir(), "v4bench");
            if (!dir.isDirectory() && !dir.mkdirs()) Log.w(TAG, "could not make " + dir);
            JsonObject sheet = makeSheet(new File(dir, "v4bench-sheet.png"));
            File wav = new File(dir, "v4bench-kick120.wav");
            if (!wav.isFile() || wav.length() < 1000) makeKickWav(wav);
            Uri sound = Uri.fromFile(wav);
            warm(sound);
            String run = Long.toString(SystemClock.uptimeMillis());

            int[] refs = calibrate(sheet, sound, run);
            if (refs == null) {
                Log.i(TAG, "done");
                return;
            }
            int[] order = V4BenchJudge.previewOrder(7);
            Object[][] cases = {
                    {"speed1.5", SpriteClock.OWN_SPEED, 1.5f},
                    {"speed0.7", SpriteClock.OWN_SPEED, 0.7f},
                    {"beat", SpriteClock.PER_BEAT, 1f},
                    {"kick", SpriteClock.PER_KICK, 1f},
            };
            for (boolean fault : new boolean[]{false, true}) {
                for (Object[] c : cases) {
                    String name = (fault ? "control-" : "") + c[0];
                    String look = look(sheet, (Integer) c[1], (Float) c[2], 0f);
                    SpriteClock.benchFaultOldTicks = fault;
                    try {
                        compare(name, "v4bench-" + name + "-" + run, look, sound, order, refs);
                    } catch (RuntimeException e) {
                        Log.e(TAG, "result case=" + name + " failed", e);
                    } finally {
                        SpriteClock.benchFaultOldTicks = false;
                    }
                }
            }
        } catch (Throwable t) {
            Log.e(TAG, "failed", t);
        } finally {
            SpriteClock.benchFaultOldTicks = false;
        }
        Log.i(TAG, "done");
        runOnUiThread(this::finish);
    }

    /** The export's warm-up for this sound: Studio's PCM copy, then the exact beat and kick counts. */
    private void warm(@NonNull Uri sound) throws InterruptedException {
        long t0 = SystemClock.uptimeMillis();
        CountDownLatch baked = new CountDownLatch(1);
        PcmSidecar.bakeAsync(this, sound, new PcmSidecar.BakeCallback() {
            @Override public void onBaked(@NonNull File file) { baked.countDown(); }
            @Override public void onFailed(@NonNull String message) {
                Log.w(TAG, "sound copy failed: " + message);
                baked.countDown();
            }
        });
        baked.await(60, TimeUnit.SECONDS);
        SoundHits.await(this, sound, 60_000);
        HitCounts h = SoundHits.of(this, sound);
        double end = (V4BenchJudge.EXPORT_FRAMES - 1) / (double) V4BenchJudge.FPS;
        Log.i(TAG, "sound baked=" + PcmSidecar.isBaked(this, sound) + " counts=" + (h != null)
                + (h != null ? " beatsBy8s=" + h.beatsAt(end) + " kicksBy8s=" + h.kicksAt(end) : "")
                + " warmMs=" + (SystemClock.uptimeMillis() - t0));
    }

    /** Each frame's colour as the export draws it, Play = Hold one frame. Null (logged) when they cannot be told apart. */
    @Nullable
    private int[] calibrate(@NonNull JsonObject sheet, @NonNull Uri sound, @NonNull String run) {
        int n = SHEET.length;
        int[] refs = new int[n];
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            String look = look(sheet, SpriteClock.HOLD, 1f, i / (float) (n - 1));
            Bitmap b = StudioVis.get(this).renderBlocking(StudioVis.exportKey("v4bench-ref-" + run), look, sound,
                    0, 0, EXPORT_W, EXPORT_H, AS_MADE, null, null);
            refs[i] = b != null ? centre(b) : 0;
            if (b != null) b.recycle();
            sb.append(' ').append(String.format("%08X", refs[i]));
        }
        boolean opaque = true;
        for (int r : refs) if (Color.alpha(r) < 128) opaque = false;
        boolean ok = opaque && V4BenchJudge.distinct(refs);
        Log.i(TAG, "calibrate frames=" + n + " distinct=" + ok + " colours" + sb);
        if (!ok) Log.e(TAG, "result case=calibrate failed: the frames cannot be told apart by colour");
        return ok ? refs : null;
    }

    private void compare(@NonNull String name, @NonNull String id, @NonNull String look, @NonNull Uri sound,
                         @NonNull int[] order, @NonNull int[] refs) throws InterruptedException {
        StudioVis vis = StudioVis.get(this);
        long t0 = SystemClock.uptimeMillis();
        // The export: frame by frame from the start, as the exporter asks.
        int[] export = new int[V4BenchJudge.EXPORT_FRAMES];
        String exportKey = StudioVis.exportKey(id);
        for (int i = 0; i < export.length; i++) {
            long ms = V4BenchJudge.momentMs(i);
            Bitmap b = vis.renderBlocking(exportKey, look, sound, ms, ms, EXPORT_W, EXPORT_H, AS_MADE, null, null);
            export[i] = b != null ? frameOf(b, refs) : -1;
            if (b != null) b.recycle();
        }
        long t1 = SystemClock.uptimeMillis();
        // The preview: sent to each moment in turn, the picture taken once it says it is in.
        int[] preview = new int[order.length];
        String previewKey = StudioVis.previewKey(id);
        int unread = 0;
        for (int k = 0; k < order.length; k++) {
            long ms = V4BenchJudge.momentMs(order[k]);
            CountDownLatch ready = new CountDownLatch(1);
            vis.previewFrame(previewKey, look, sound, ms, ms, PREVIEW_W, PREVIEW_H, AS_MADE, null, ready::countDown);
            boolean in = ready.await(10, TimeUnit.SECONDS);
            Bitmap b = in ? vis.previewFrame(previewKey, look, sound, ms, ms, PREVIEW_W, PREVIEW_H, AS_MADE, null, null) : null;
            preview[k] = b != null && !b.isRecycled() ? frameOf(b, refs) : -1;
            if (preview[k] < 0) unread++;
        }
        long t2 = SystemClock.uptimeMillis();
        for (int e : export) if (e < 0) unread++;
        int bad = V4BenchJudge.mismatches(export, order, preview);
        StringBuilder firstBad = new StringBuilder();
        for (int k = 0, shown = 0; k < order.length && shown < 4; k++) {
            if (export[order[k]] == preview[k] && preview[k] >= 0) continue;
            firstBad.append(" @").append(V4BenchJudge.momentMs(order[k])).append("ms:export=").append(export[order[k]])
                    .append(",preview=").append(preview[k]);
            shown++;
        }
        Log.i(TAG, "result case=" + name + " moments=" + order.length + " mismatches=" + bad
                + " exportFrames=" + V4BenchJudge.framesSeen(export, refs.length) + " unread=" + unread
                + " exportMs=" + (t1 - t0) + " previewMs=" + (t2 - t1) + (firstBad.length() > 0 ? " first:" + firstBad : ""));
    }

    private static int frameOf(@NonNull Bitmap b, @NonNull int[] refs) {
        int c = centre(b);
        return Color.alpha(c) < 128 ? -1 : V4BenchJudge.nearest(c, refs);
    }

    private static int centre(@NonNull Bitmap b) {
        return b.getPixel(b.getWidth() / 2, b.getHeight() / 2);
    }

    /** One Sprite layer filling most of the picture, no music on its looks (pump, shake, split, halo all off). */
    @NonNull
    private static String look(@NonNull JsonObject sheet, int play, float speed, float frame) {
        JsonObject p = new JsonObject();
        p.addProperty("play", play);
        p.addProperty("speed", speed);
        p.addProperty("frame", frame);
        p.addProperty("size", 0.8f);
        p.addProperty("brightness", 1f);
        p.addProperty("pump", 0f);
        p.addProperty("shake", 0f);
        p.addProperty("halo", 0f);
        p.addProperty("split", 0f);
        p.addProperty("tint", 0f);
        JsonObject layer = new JsonObject();
        layer.addProperty("type", "sprite");
        layer.addProperty("name", "TEST sprite");
        layer.addProperty("add", 0);
        layer.add("p", p);
        layer.add("sheet", sheet);
        JsonArray layers = new JsonArray();
        layers.add(layer);
        JsonArray palette = new JsonArray();
        palette.add("#FFFFFF");
        palette.add("#000000");
        JsonObject j = new JsonObject();
        j.addProperty("format", "joy.vis/1");
        j.addProperty("id", "v4bench-test");
        j.addProperty("name", "TEST V4 bench sprite (agent)");
        j.add("palette", palette);
        j.addProperty("background", "#000000");
        j.add("layers", layers);
        return j.toString();
    }

    /** A 7 x 1 TEST sheet, each frame one flat colour, saved in the app's files; its Sprite Lab form. */
    @NonNull
    private static JsonObject makeSheet(@NonNull File png) throws Exception {
        int cell = 64;
        Bitmap b = Bitmap.createBitmap(SHEET.length * cell, cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint fill = new Paint();
        for (int i = 0; i < SHEET.length; i++) {
            fill.setColor(SHEET[i]);
            c.drawRect(i * cell, 0, (i + 1) * cell, cell, fill);
        }
        try (FileOutputStream out = new FileOutputStream(png)) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        b.recycle();
        SpriteSheet s = SpriteSheet.create("TEST V4 bench sheet (agent)", Uri.fromFile(png).toString());
        s.setGrid(SHEET.length, 1);
        s.setFps(SHEET_FPS);
        return s.toJson();
    }

    /** 10 s of low thumps at 120 bpm (60 Hz, 80 ms each), 22050 Hz mono 16-bit WAV, as VisReviewTest's kick track. */
    private static void makeKickWav(@NonNull File out) throws Exception {
        int frames = SOUND_SECONDS * RATE;
        short[] pcm = new short[frames];
        int every = RATE * 60 / BPM, len = RATE * 80 / 1000;
        for (int k = 0; k + len < frames; k += every) {
            for (int i = 0; i < len; i++) {
                double env = Math.exp(-6.0 * i / len);
                pcm[k + i] = (short) Math.round(env * Math.sin(2 * Math.PI * 60 * i / RATE) * 30000);
            }
        }
        ByteBuffer bb = ByteBuffer.allocate(44 + frames * 2).order(ByteOrder.LITTLE_ENDIAN);
        bb.put("RIFF".getBytes("US-ASCII")).putInt(36 + frames * 2).put("WAVE".getBytes("US-ASCII"));
        bb.put("fmt ".getBytes("US-ASCII")).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(RATE).putInt(RATE * 2).putShort((short) 2).putShort((short) 16);
        bb.put("data".getBytes("US-ASCII")).putInt(frames * 2);
        for (short s : pcm) bb.putShort(s);
        try (FileOutputStream f = new FileOutputStream(out)) {
            f.write(bb.array());
        }
    }
}
