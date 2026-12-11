package com.fadcam.vislab.studio;

import android.app.Activity;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import cc.joycreator.avatar.file.CharacterAssets;
import cc.joycreator.avatar.perform.Take;
import cc.joycreator.avatar.studio.CharacterLoader;

import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.VisLabKeys;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.waveform.PcmSidecar;
import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.model.KeyKnobs;
import com.fadcam.vislab.room.VisLabSession;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * DEBUG BUILDS ONLY (POINTS VL-d): the 12-04 builds on a real GPU, through the path Studio's export draws a VisLab look
 * with ({@link StudioVis#renderBlocking} with {@link VisControls#at} of a real {@link WaveformOverlayInstance}, exactly
 * as CompositeExportOverlay calls it; the preview draws on the same GL lane and reads back the same way).
 *
 * <ul>
 *   <li>(a) a look's own key knobs: Sound City heard through a synthetic 120 bpm WAV, at its knobs as made and with
 *       each of its key knobs at 188%. Every case is its own Studio item (its own renderer) drawn frame by frame from 0
 *       at 30 fps, and pictures of the SAME moments (2, 3, 4 s) are compared, so the look's own motion is never taken
 *       for the knob. Controls: the look as made drawn twice (must be the same picture), and a key knob of a layer
 *       type the look does not have ({@code plasma.complexity}, must change nothing). ms per frame is logged per case.</li>
 *   <li>(b) a performing Avatar Studio character inside a look (R9 "shows"): an in-memory TEST timeline (nothing saved)
 *       where Trap Halo's picture layer shows a sprite item that is the built-in Topps character with a synthetic take
 *       (rests until 2.5 s, then turns, opens its mouth on "Aa" and shuts its eyes). Its twin item has a still take (the
 *       resting values throughout). At 1.5 s both takes say the same, so the pictures must match (control); at 3.5 s and
 *       5.07 s they must differ. A third item shows the layer's own picture, so the avatar is seen to be there at all.</li>
 * </ul>
 *
 *   <li>(c) {@code -e mode follow} (W1-P007, 12-11): a look's key knob FOLLOWS an object, baked by
 *       {@link VisKnobFollow#apply} with the knob's own range, exactly as the Style tab's "A knob follows" row does. The
 *       object holds still until 1 s, then moves across until 4 s. At 0.5 s the knob is at its value as made, so the
 *       picture must equal the look as made (control); at 3 s and 4 s it must differ. A still object bakes nothing
 *       (STILL) and must draw the look as made (control). Only this case runs in this mode. Planted fault
 *       {@code -e fault nobake}: nothing is baked, and "moved" must FAIL.</li>
 * </ul>
 *
 * <pre>adb shell am start -n com.fadcam.beta/com.fadcam.vislab.studio.LookKnobAvatarBenchActivity [-e look sound-city] [-e mode follow]
 * results: adb logcat -s VldBench ; pictures in Android/data/com.fadcam.beta/files/vld-bench/ (adb pull)</pre>
 */
public final class LookKnobAvatarBenchActivity extends Activity {
    private static final String TAG = "VldBench";
    private static final int W = 540, H = 960;
    private static final int FPS = 30;
    /** (a) moments compared, in frames at 30 fps: 2, 3 and 4 s. */
    private static final int[] KNOB_AT = {60, 90, 120};
    private static final float MOVED = 1.88f;
    private static final String IGNORED_KNOB = "plasma.complexity";
    /** (b) 1.5 s (takes agree), 3.5 s and 5.07 s (one breath, 1/0.28 s, after 1.5 s: the breathing is in step). */
    private static final int[] AVATAR_AT = {45, 105, 152};
    private static final int TAKE_SWITCH_FRAME = 75;   // 2.5 s
    private static final String AVATAR_LOOK = "trap-halo";

    private File dir;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String look = getIntent().getStringExtra("look");
        final String id = look != null ? look : "sound-city";
        followMode = "follow".equals(getIntent().getStringExtra("mode"));
        noBake = "nobake".equals(getIntent().getStringExtra("fault"));
        new Thread(() -> {
            try {
                run(id);
            } catch (Throwable t) {
                Log.e(TAG, "failed: bench stopped", t);
            }
            Log.i(TAG, "done");
            runOnUiThread(this::finish);
        }, "vld-bench").start();
    }

    private void run(@NonNull String lookId) throws Exception {
        dir = new File(getExternalFilesDir(null), "vld-bench");
        if (dir.isDirectory()) {
            File[] old = dir.listFiles();
            if (old != null) for (File f : old) if (f.getName().endsWith(".png")) f.delete();
        }
        dir.mkdirs();
        CountDownLatch loaded = new CountDownLatch(1);
        VisLabSession session = VisLabSession.get(this);
        session.whenLoaded(loaded::countDown);
        if (!loaded.await(15, TimeUnit.SECONDS)) Log.w(TAG, "looks not read in 15 s; going on");
        if (followMode) {
            follow(session, lookId);
            return;
        }
        knobs(session, lookId);
        avatar(session);
    }

    private boolean followMode;
    /** Planted fault ({@code -e fault nobake}): the follow is never baked, so "moved" must FAIL. */
    private boolean noBake;

    // ------------------------------------------------------------------ (c) a knob follows an object

    /** Moments compared: 0.5 s (still at the start), 3 s and 4 s (moved). */
    private static final int[] FOLLOW_AT = {15, 90, 120};

    private void follow(@NonNull VisLabSession session, @NonNull String lookId) throws Exception {
        String json = session.lookJson(lookId);
        if (json == null) { Log.e(TAG, "failed: no look " + lookId); return; }
        List<KeyKnobs.Pick> picks = KeyKnobs.of(JsonParser.parseString(json).getAsJsonObject(), VisLab.get(this).types());
        if (picks.isEmpty()) { Log.e(TAG, "failed: look " + lookId + " offers no key knobs"); return; }
        String key = VisLabKeys.knobKey(picks.get(0).name);
        Uri sound = synthSound();
        // across: 0.2 until 1 s, then straight to 0.8 at 4 s, then held
        com.fadcam.ui.faditor.tools.KnobFollow.Sampler across = t ->
                t <= 1000 ? 0.2f : t >= 4000 ? 0.8f : 0.2f + 0.6f * (t - 1000) / 3000f;
        com.fadcam.ui.faditor.tools.KnobFollow.Sampler fixed = t -> 0.5f;
        com.fadcam.ui.faditor.tools.KnobFollow.Source moving = new com.fadcam.ui.faditor.tools.KnobFollow.Source(
                "TEST moving", 0L, 6000L, across, fixed, fixed, fixed);
        com.fadcam.ui.faditor.tools.KnobFollow.Source still = new com.fadcam.ui.faditor.tools.KnobFollow.Source(
                "TEST still", 0L, 6000L, fixed, fixed, fixed, fixed);

        long run = System.currentTimeMillis();
        String[] names = {"base", "follow", "follow-still"};
        Map<String, int[][]> shots = new LinkedHashMap<>();
        for (String name : names) {
            WaveformOverlayInstance o = new WaveformOverlayInstance("vlf-" + name + "-" + run, "bars");
            o.setVisLook(lookId);
            if (!name.equals("base") && !(noBake && name.equals("follow"))) {
                int n = VisKnobFollow.apply(o.getVisKeys(), key, VisLabKeys.minOf(key), VisLabKeys.maxOf(key),
                        name.equals("follow") ? moving : still, 0, 0L, 6000L);
                Log.i(TAG, "follow bake case=" + name + " knob=" + key + " keys=" + n);
            }
            double[] ms = new double[2];
            shots.put(name, drawItem(o, json, sound, FOLLOW_AT, FOLLOW_AT[FOLLOW_AT.length - 1], "follow_" + name, ms));
        }
        int[][] base = shots.get("base"), f = shots.get("follow"), st = shots.get("follow-still");
        double atStart = LookBenchJudge.changedFraction(base[0], f[0]);
        double moved = Math.max(LookBenchJudge.changedFraction(base[1], f[1]), LookBenchJudge.changedFraction(base[2], f[2]));
        double stillFrac = fraction(base, st);
        double control = Math.max(atStart, stillFrac);
        Log.i(TAG, String.format(Locale.US, "result case=follow knob=%s start=%.4f moved=%.4f still=%.4f",
                key, atStart, moved, stillFrac));
        Log.i(TAG, "verdict case=follow-start " + (LookBenchJudge.still(atStart) ? "PASS" : "FAIL")
                + " (before the object moves the knob is as made)");
        Log.i(TAG, "verdict case=follow-still-object " + (LookBenchJudge.still(stillFrac) ? "PASS" : "FAIL")
                + " (a still object bakes nothing)");
        Log.i(TAG, "verdict case=follow-moved " + LookBenchJudge.verdict(moved, control)
                + String.format(Locale.US, " changed=%.4f control=%.4f", moved, control));
    }

    // ------------------------------------------------------------------ (a) key knobs

    private void knobs(@NonNull VisLabSession session, @NonNull String lookId) throws Exception {
        String json = session.lookJson(lookId);
        if (json == null) {
            Log.e(TAG, "failed: no look " + lookId);
            return;
        }
        List<KeyKnobs.Pick> picks = KeyKnobs.of(JsonParser.parseString(json).getAsJsonObject(), VisLab.get(this).types());
        StringBuilder sb = new StringBuilder();
        for (KeyKnobs.Pick p : picks) sb.append(sb.length() == 0 ? "" : ",").append(p.name).append(':').append(p.label);
        Log.i(TAG, "keys look=" + lookId + " knobs=" + sb);
        if (picks.isEmpty()) {
            Log.e(TAG, "failed: look " + lookId + " offers no key knobs");
            return;
        }
        Uri sound = synthSound();
        Log.i(TAG, "sound " + (sound != null && PcmSidecar.isBaked(this, sound) ? "heard" : "deaf") + " " + sound);

        Map<String, Map<String, Float>> cases = new LinkedHashMap<>();
        cases.put("base", null);
        cases.put("control-same", null);
        for (KeyKnobs.Pick p : picks) cases.put(p.label.toLowerCase(Locale.ROOT) + "188", one(p.name));
        cases.put("control-ignored", one(IGNORED_KNOB));

        Map<String, int[][]> shots = new LinkedHashMap<>();
        Map<String, double[]> cost = new LinkedHashMap<>();
        long run = System.currentTimeMillis();
        for (Map.Entry<String, Map<String, Float>> c : cases.entrySet()) {
            WaveformOverlayInstance o = new WaveformOverlayInstance("vld-" + c.getKey() + "-" + run, "bars");
            o.setVisLook(lookId);
            if (c.getValue() != null) {
                for (Map.Entry<String, Float> k : c.getValue().entrySet()) {
                    o.getVisKeys().set(VisLabKeys.knobKey(k.getKey()), k.getValue());
                }
            }
            double[] ms = new double[2];
            shots.put(c.getKey(), drawItem(o, json, sound, KNOB_AT, KNOB_AT[KNOB_AT.length - 1], "knob_" + c.getKey(), ms));
            cost.put(c.getKey(), ms);
        }
        int[][] base = shots.get("base");
        double sameFrac = fraction(base, shots.get("control-same"));
        double ignoredFrac = fraction(base, shots.get("control-ignored"));
        double control = Math.max(sameFrac, ignoredFrac);
        for (Map.Entry<String, int[][]> e : shots.entrySet()) {
            String name = e.getKey();
            if (name.equals("base")) {
                logCase(name, null, 0, 0, cost.get(name));
                continue;
            }
            double frac = fraction(base, e.getValue());
            String knob = cases.get(name) == null ? "none" : cases.get(name).keySet().iterator().next();
            logCase(name, knob, mean(base, e.getValue()), frac, cost.get(name));
            if (name.startsWith("control-")) {
                Log.i(TAG, "verdict case=" + name + " " + (LookBenchJudge.still(frac) ? "PASS" : "FAIL")
                        + " (a control must stay the same picture)");
            } else {
                Log.i(TAG, "verdict case=" + name + " " + LookBenchJudge.verdict(frac, control)
                        + String.format(Locale.US, " changed=%.4f control=%.4f", frac, control));
            }
        }
    }

    private static Map<String, Float> one(@NonNull String knob) {
        Map<String, Float> m = new LinkedHashMap<>();
        m.put(knob, MOVED);
        return m;
    }

    private void logCase(String name, @Nullable String knob, double diff, double frac, double[] ms) {
        Log.i(TAG, String.format(Locale.US, "result case=%s knob=%s diff=%.3f changed=%.4f msPerFrame=%.2f worstMs=%.2f fps=%.1f size=%dx%d",
                name, knob == null ? "none" : knob, diff, frac, ms[0], ms[1], ms[0] > 0 ? 1000 / ms[0] : 0, W, H));
    }

    /** A 6 s 44.1 kHz 120 bpm kick and bass hum (RecorderLookBench's), as a WAV, copied to Studio's PCM cache. */
    @Nullable
    private Uri synthSound() throws IOException, InterruptedException {
        File wav = new File(dir, "vld-beat.wav");
        int rate = 44100, n = rate * 6;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 2).put("WAVE".getBytes());
        b.put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
                .putShort((short) 2).putShort((short) 16);
        b.put("data".getBytes()).putInt(n * 2);
        for (int i = 0; i < n; i++) {
            double t = i / (double) rate;
            double beat = t % 0.5;
            double kick = Math.exp(-beat * 18) * Math.sin(2 * Math.PI * (55 + 90 * Math.exp(-beat * 30)) * t);
            double hum = 0.25 * Math.sin(2 * Math.PI * 82 * t) + 0.08 * Math.sin(2 * Math.PI * 3300 * t) * ((i / 2400) % 2);
            b.putShort((short) Math.max(-32767, Math.min(32767, (kick * 0.8 + hum) * 26000)));
        }
        try (FileOutputStream out = new FileOutputStream(wav)) {
            out.write(b.array());
        }
        Uri u = Uri.fromFile(wav);
        CountDownLatch done = new CountDownLatch(1);
        PcmSidecar.bakeAsync(this, u, new PcmSidecar.BakeCallback() {
            @Override public void onBaked(@NonNull File file) { done.countDown(); }
            @Override public void onFailed(@NonNull String message) {
                Log.w(TAG, "sound copy failed: " + message);
                done.countDown();
            }
        });
        done.await(60, TimeUnit.SECONDS);
        return u;
    }

    // ------------------------------------------------------------------ (b) a performing avatar in a look

    private void avatar(@NonNull VisLabSession session) throws Exception {
        String base = session.lookJson(AVATAR_LOOK);
        if (base == null) {
            Log.e(TAG, "failed: no look " + AVATAR_LOOK + " for the avatar case");
            return;
        }
        JsonObject look = JsonParser.parseString(base).getAsJsonObject();
        int layer = -1;
        JsonArray layers = look.getAsJsonArray("layers");
        for (int i = 0; i < layers.size(); i++) {
            JsonObject l = layers.get(i).getAsJsonObject();
            if (l.has("type") && "image".equals(l.get("type").getAsString())) layer = i;
        }
        if (layer < 0) {
            Log.e(TAG, "failed: " + AVATAR_LOOK + " has no picture layer");
            return;
        }
        // The whole character, larger, not cropped round (what a person sets in the look's picture layer).
        JsonObject p = layers.get(layer).getAsJsonObject().getAsJsonObject("p");
        if (p == null) layers.get(layer).getAsJsonObject().add("p", p = new JsonObject());
        p.addProperty("circle", 0);
        p.addProperty("size", 0.55);
        String json = look.toString();
        String charRef = CharacterLoader.assetRef(CharacterAssets.TOPPS);
        Log.i(TAG, "avatar look=" + AVATAR_LOOK + " layer=" + layer + " character=" + charRef
                + " found=" + (CharacterLoader.load(this, charRef) != null));

        long run = System.currentTimeMillis();
        Timeline t = new Timeline();   // TEST timeline, in memory only: nothing is saved
        SpriteOverlayItem performing = character("vld-avatar-performing-" + run, charRef, takeJson(true));
        SpriteOverlayItem still = character("vld-avatar-still-" + run, charRef, takeJson(false));
        t.addSpriteOverlay(performing);
        t.addSpriteOverlay(still);
        WaveformOverlayInstance showsPerforming = showing(t, "vld-look-performing-" + run, layer, performing);
        WaveformOverlayInstance showsStill = showing(t, "vld-look-still-" + run, layer, still);
        WaveformOverlayInstance ownPicture = showing(t, "vld-look-own-" + run, layer, null);
        t.resolveSpaceLinks();   // R9: the shown items resolved, as on project load
        Log.i(TAG, "avatar refs performing=" + showsPerforming.getVisShowRefs().size()
                + " still=" + showsStill.getVisShowRefs().size() + " own=" + ownPicture.getVisShowRefs().size());

        int last = AVATAR_AT[AVATAR_AT.length - 1];
        double[] msP = new double[2], msS = new double[2], msO = new double[2];
        int[][] P = drawItem(showsPerforming, json, null, AVATAR_AT, last, "avatar_performing", msP);
        int[][] S = drawItem(showsStill, json, null, AVATAR_AT, last, "avatar_still", msS);
        int[][] O = drawItem(ownPicture, json, null, new int[]{AVATAR_AT[0]}, AVATAR_AT[0], "avatar_ownpicture", msO);

        double control = LookBenchJudge.changedFraction(P[0], S[0]);
        Log.i(TAG, String.format(Locale.US, "result case=avatar-control-agree moment=%dms diff=%.3f changed=%.4f msPerFrame=%.2f",
                ms(AVATAR_AT[0]), LookBenchJudge.meanDiff(P[0], S[0]), control, msP[0]));
        Log.i(TAG, "verdict case=avatar-control-agree " + (LookBenchJudge.still(control) ? "PASS" : "FAIL")
                + " (same take values at the same moment must give the same picture)");
        for (int i = 1; i < AVATAR_AT.length; i++) {
            double frac = LookBenchJudge.changedFraction(P[i], S[i]);
            Log.i(TAG, String.format(Locale.US, "result case=avatar-perform moment=%dms diff=%.3f changed=%.4f msPerFrame=%.2f",
                    ms(AVATAR_AT[i]), LookBenchJudge.meanDiff(P[i], S[i]), frac, msP[0]));
            Log.i(TAG, "verdict case=avatar-perform moment=" + ms(AVATAR_AT[i]) + "ms " + LookBenchJudge.verdict(frac, control)
                    + String.format(Locale.US, " changed=%.4f control=%.4f", frac, control));
        }
        double shown = LookBenchJudge.changedFraction(O[0], S[0]);
        Log.i(TAG, String.format(Locale.US, "result case=avatar-shown moment=%dms diff=%.3f changed=%.4f msPerFrame=%.2f",
                ms(AVATAR_AT[0]), LookBenchJudge.meanDiff(O[0], S[0]), shown, msS[0]));
        Log.i(TAG, "verdict case=avatar-shown " + LookBenchJudge.verdict(shown, control)
                + " (the avatar replaces the layer's own picture)");
        // For the eye only: the still avatar across moments also carries the look's own motion (not judged).
        Log.i(TAG, String.format(Locale.US, "info across-moments performing=%.4f still=%.4f (includes the look's own motion)",
                LookBenchJudge.changedFraction(P[0], P[2]), LookBenchJudge.changedFraction(S[0], S[2])));
        Log.i(TAG, String.format(Locale.US, "result case=avatar-cost msPerFrame=%.2f worstMs=%.2f still=%.2f own=%.2f",
                msP[0], msP[1], msS[0], msO[0]));
    }

    private static long ms(int frame) {
        return Math.round(frame * 1000.0 / FPS);
    }

    @NonNull
    private static SpriteOverlayItem character(@NonNull String id, @NonNull String ref, @NonNull String take) {
        SpriteOverlayItem s = new SpriteOverlayItem(id, "vld-test-no-sheet");
        s.setCharacterRef(ref);
        s.setCharacterTake(take);
        s.setTimeRange(0, 10_000);
        return s;
    }

    @NonNull
    private static WaveformOverlayInstance showing(@NonNull Timeline t, @NonNull String id, int layer,
                                                   @Nullable SpriteOverlayItem shown) {
        WaveformOverlayInstance o = new WaveformOverlayInstance(id, "bars");
        o.setVisLook(AVATAR_LOOK);
        if (shown != null) o.getVisShow().put(WaveformOverlayInstance.visFollowKey(AVATAR_LOOK, layer), shown.getId());
        t.addWaveformOverlay(o);
        return o;
    }

    /**
     * A take of 160 frames at 30 fps. Performing: resting until {@link #TAKE_SWITCH_FRAME}, then turned, mouth open on
     * "Aa", eyes shut. Still: the resting values throughout (one-sample lanes hold their value, AVA_FORMAT B4).
     */
    @NonNull
    static String takeJson(boolean performing) {
        Take t = new Take();
        t.fps = FPS;
        t.n = 160;
        String[] lanes = {"turnX", "turnY", "mouth", "vis", "blinkL", "blinkR"};
        Object[] rest = {0.0, 0.0, 0.0, "Neutral", 0.0, 0.0};
        Object[] act = {0.8, -0.3, 0.9, "Aa", 1.0, 1.0};
        for (int k = 0; k < lanes.length; k++) {
            List<Object> lane = new ArrayList<>();
            if (!performing) {
                lane.add(rest[k]);
            } else {
                for (int f = 0; f < t.n; f++) lane.add(f < TAKE_SWITCH_FRAME ? rest[k] : act[k]);
            }
            t.ch.put(lanes[k], lane);
        }
        try {
            return t.toJson().toString();
        } catch (org.json.JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ drawing

    /**
     * Draws item {@code o}'s look frame by frame from 0 to {@code lastFrame} at 30 fps, as the export does, keeping the
     * pictures at {@code at} (and saving them as PNGs). {@code ms} gets {mean, worst} ms per frame, the first 10 frames
     * (shader builds) left out.
     */
    @NonNull
    private int[][] drawItem(@NonNull WaveformOverlayInstance o, @NonNull String json, @Nullable Uri sound,
                             int[] at, int lastFrame, @NonNull String name, double[] ms) {
        StudioVis vis = StudioVis.get(this);
        String key = StudioVis.exportKey(o.getId());
        int[][] out = new int[at.length][];
        double sum = 0, worst = 0;
        int timed = 0;
        for (int f = 0; f <= lastFrame; f++) {
            long tl = ms(f);
            long t0 = System.nanoTime();
            Bitmap b = vis.renderBlocking(key, json, sound, tl, tl, W, H,
                    VisControls.at(o, tl, W / (float) H), null, null);
            double d = (System.nanoTime() - t0) / 1e6;
            if (f >= 10) {
                sum += d;
                worst = Math.max(worst, d);
                timed++;
            }
            if (b == null) {
                Log.e(TAG, "failed: " + name + " drew no picture at " + tl + " ms (VisLab cannot draw it here)");
                break;
            }
            for (int i = 0; i < at.length; i++) {
                if (at[i] != f) continue;
                int[] px = new int[W * H];
                b.getPixels(px, 0, W, 0, 0, W, H);
                out[i] = px;
                save(b, name + "_" + tl + "ms.png");
            }
            b.recycle();
        }
        ms[0] = timed > 0 ? sum / timed : 0;
        ms[1] = worst;
        return out;
    }

    private void save(@NonNull Bitmap b, @NonNull String file) {
        try (FileOutputStream o = new FileOutputStream(new File(dir, file))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, o);
        } catch (IOException e) {
            Log.w(TAG, "save failed " + file, e);
        }
    }

    /** The largest changed share over the compared moments (a missing picture counts as wholly changed). */
    private static double fraction(int[][] a, int[][] b) {
        double m = 0;
        for (int i = 0; i < a.length; i++) m = Math.max(m, LookBenchJudge.changedFraction(a[i], b[i]));
        return m;
    }

    private static double mean(int[][] a, int[][] b) {
        double s = 0;
        for (int i = 0; i < a.length; i++) s += LookBenchJudge.meanDiff(a[i], b[i]);
        return s / a.length;
    }
}
