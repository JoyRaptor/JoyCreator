package com.fadcam.ui.faditor.tools.sound;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;

import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.audio.BakedAudioCache;
import com.fadcam.ui.faditor.layers.ObjectPalette;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayDeque;
import java.util.Collections;

/**
 * DEBUG ONLY. The sound drawer's real Effects tab on a made-up clip, working itself: it presses the buttons a person
 * would, waits for what should appear, checks it, and saves a picture of every step. No project is opened or saved.
 * Lines go to logcat (tag SOUNDLOOK) as PASS / FAIL / INFO; "SOUNDLOOK DONE" ends the run.
 */
public final class SoundFxLookActivity extends Activity implements SoundEffectsTab.Host {
    static final String TAG = "SOUNDLOOK";
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ArrayDeque<Runnable> steps = new ArrayDeque<>();
    private final ArrayDeque<Runnable> undos = new ArrayDeque<>();
    private FrameLayout root;
    private ObjectDrawer drawer;
    AudioClip clip;
    private BakedAudioCache cache;
    private File shots;
    private long playhead = 4000;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        shots = new File(getExternalFilesDir(null), "soundlook");
        shots.mkdirs();
        File[] old = shots.listFiles();
        if (old != null) for (File f : old) f.delete();
        root = new FrameLayout(this);
        root.setBackgroundColor(Studio.SURFACE);
        setContentView(root);
        String wav = getIntent().getStringExtra("wav");
        clip = new AudioClip(Uri.fromFile(new File(wav == null ? "/none.wav" : wav)), getIntent().getIntExtra("ms", 24000));
        drawer = new ObjectDrawer(this);
        root.addView(drawer, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        drawer.setAudioOnly(true);
        drawer.setAccent(ObjectPalette.AUDIO);
        drawer.show(Collections.singletonList(new ObjectDrawer.Tab(getString(com.fadcam.R.string.drawer_tab_effects), com.fadcam.R.drawable.ic_fx_24,
                c -> SoundEffectsTab.build(c, clip, this))), Collections.emptyList(), false);
        String look = getIntent().getStringExtra("look");
        if ("preview".equals(look)) previewLook();
        if ("eq".equals(look)) { play(wav); eqLook(); }
        if ("gen".equals(look)) { play(wav); genLook(); }
        main.postDelayed(this::next, 1200);
    }

    // ── the clean-up preview, end to end on this phone's own FFmpeg and models ──

    private void previewLook() {
        shot("01_picker");
        press("Remove background noise");
        pause(250);
        shot("02_rendering");
        await("the preview renders", 60_000, () -> CleanUpPreview.forClip(clip.getId()) != null && !CleanUpPreview.forClip(clip.getId()).rendering());
        pause(1500);
        check("the run time is told", () -> find(root, "The whole clip") != null);
        shot("03_after");
        steps.add(() -> { PairSwitch s = pair(root); if (s != null) s.set(false); go(110); });
        shot("04_melting");
        pause(700);
        shot("05_before");
        steps.add(() -> { playhead = 12000; go(0); });
        press("Hear about 5 seconds");
        await("another spot renders", 60_000, () -> CleanUpPreview.forClip(clip.getId()) != null && !CleanUpPreview.forClip(clip.getId()).rendering());
        pause(1200);
        shot("06_other_spot");
        press("Clean up the whole clip");
        pause(2500);
        shot("07_baking");
        await("the whole clip bakes", 120_000, () -> clip.getSourceUri() != null && find(root, "Remove this clean-up") != null
                || CleanUpTarget.of(clip) != null && CleanUpTarget.of(clip).hasCard());
        pause(800);
        shot("08_card");
        check("previews left nothing behind", () -> {
            String[] left = new File(getCacheDir(), "voice-preview/audio_baked").list();
            return left == null || left.length == 0;
        });
    }

    // ── a stack of cards that make, shape and repeat sound, each lit by what it lets out ──

    private void genLook() {
        press("Tone or noise. ");
        pause(1200);
        shot("01_tone");
        press("Square: ");
        pause(500);
        press("Add an effect or c");
        pause(300);
        press("Reverb. ");
        pause(1500);
        shot("02_stack");
        check("the tone is lit", () -> clip.getOrCreateAudioFx().get(0).live != null && clip.getOrCreateAudioFx().get(0).live.flowing());
        press("Pink noise: ");
        pause(500);
        check("noise has no pitch slider", () -> find(drawer, "Pitch") == null);
        shot("03_noise");
        steps.add(() -> {   // keys: quiet here, loud later, and the slider travels with the playhead
            com.fadcam.ui.faditor.audio.fx.AudioFxCard c = clip.getOrCreateAudioFx().get(0);
            c.set("level", 0.1f);
            c.addKey(2000);
            c.setAt("level", 0.9f, 6000);
            playhead = 4000;
            Runnable tick = (Runnable) tickOf(drawer);
            if (tick != null) tick.run();
            go(400);
        });
        shot("04_keys");
        check("half-way between two keys the volume is half-way", () -> Math.abs(clip.getOrCreateAudioFx().get(0).getAt("level", 4000) - 0.5f) < 0.01f);
    }

    private static Object tickOf(View v) {
        Object t = v.getTag(com.fadcam.R.id.faditor_tag_row_refresh);
        if (t instanceof Runnable) return t;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            Object f = tickOf(((ViewGroup) v).getChildAt(i));
            if (f != null) return f;
        }
        return null;
    }

    // ── the EQ, with the test sound really going through it ──

    private void eqLook() {
        shot("01_picker");
        press("EQ. ");
        pause(1500);
        shot("02_fresh");
        press("Voice is muddy. ");
        pause(1500);
        shot("03_muddy");
        check("the curve moved", () -> Math.abs(com.fadcam.ui.faditor.audio.fx.EqBand.sumDb(bands(), 280, 48000) + 4.5) < 1);
        steps.add(() -> { EqGraphView g = graph(root); if (g != null) drag(g, 1, 0.62f, 0.24f); go(420); });
        shot("04_dragging");
        steps.add(() -> { EqGraphView g = graph(root); if (g != null) touch(g, android.view.MotionEvent.ACTION_UP, dragX, dragY); go(300); });
        check("the dragged point landed", () -> bands()[1].hz > 1000 && bands()[1].gainDb > 5);
        check("a drag is one undo step", () -> undos.size() == 3);
        press("Hear only the part");
        pause(900);
        shot("05_hear_one");
        press("Hear only the part");
        steps.add(() -> { PairSwitch s = pair(root); if (s != null) s.set(false); go(900); });
        shot("06_before");
        steps.add(() -> { PairSwitch s = pair(root); if (s != null) s.set(true); go(100); });
        press("Phone call. ");
        pause(1200);
        shot("07_phone");
        steps.add(() -> { while (!undos.isEmpty()) undos.pop().run(); go(400); });
        check("undo takes the card away again", () -> clip.getOrCreateAudioFx().isEmpty());
    }

    private com.fadcam.ui.faditor.audio.fx.EqBand[] bands() { return com.fadcam.ui.faditor.audio.fx.EqBand.all(clip.getOrCreateAudioFx().get(0)); }

    private float dragX, dragY;
    private long downAt;

    /** A finger takes point {@code i} and carries it to a spot on the graph, and stays there. */
    private void drag(EqGraphView g, int i, float toX, float toY) {
        float d = getResources().getDisplayMetrics().density, w = g.getWidth() - 20 * d, h = g.getHeight() - 24 * d;
        com.fadcam.ui.faditor.audio.fx.EqBand b = bands()[i];
        float x0 = 10 * d + EqScale.x(b.hz) * w, y0 = 6 * d + EqScale.y(EqScale.height(b)) * h;
        dragX = 10 * d + toX * w;
        dragY = 6 * d + toY * h;
        touch(g, android.view.MotionEvent.ACTION_DOWN, x0, y0);
        for (int k = 1; k <= 12; k++) touch(g, android.view.MotionEvent.ACTION_MOVE, x0 + (dragX - x0) * k / 12, y0 + (dragY - y0) * k / 12);
    }

    private void touch(View v, int action, float x, float y) {
        long now = android.os.SystemClock.uptimeMillis();
        if (action == android.view.MotionEvent.ACTION_DOWN) downAt = now;
        android.view.MotionEvent e = android.view.MotionEvent.obtain(downAt, now, action, x, y, 0);
        v.dispatchTouchEvent(e);
        e.recycle();
    }

    private static EqGraphView graph(View v) {
        if (v instanceof EqGraphView) return (EqGraphView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            EqGraphView g = graph(((ViewGroup) v).getChildAt(i));
            if (g != null) return g;
        }
        return null;
    }

    private final com.fadcam.ui.faditor.audio.fx.AudioFxCardChain chain = new com.fadcam.ui.faditor.audio.fx.AudioFxCardChain(null);
    private volatile boolean playing;

    /** The 16-bit mono 48 kHz test sound through the clip's own card chain in real time (not to the speaker). */
    private void play(String wav) {
        playing = true;
        new Thread(() -> {
            try {
                byte[] all = java.nio.file.Files.readAllBytes(new File(wav).toPath());
                chain.configure(new androidx.media3.common.audio.AudioProcessor.AudioFormat(48000, 1, androidx.media3.common.C.ENCODING_PCM_16BIT));
                chain.flush();
                for (int at = 44; playing; at += 1920) {
                    if (at + 1920 > all.length) at = 44;
                    java.nio.ByteBuffer b = java.nio.ByteBuffer.allocateDirect(1920).order(java.nio.ByteOrder.nativeOrder());
                    b.put(all, at, 1920).flip();
                    chain.queueInput(b);
                    chain.getOutput();
                    Thread.sleep(20);
                }
            } catch (Exception e) { say(false, "test sound: " + e); }
        }, "look-sound").start();
    }

    // ── the little driver ──

    interface Is { boolean yes(); }

    void go(long ms) { main.postDelayed(this::next, ms); }

    private void next() {
        Runnable r = steps.poll();
        if (r == null) { Log.i(TAG, "SOUNDLOOK DONE"); return; }
        try { r.run(); } catch (RuntimeException e) { say(false, "step threw " + e); Log.e(TAG, "step", e); next(); }
    }

    void step(Runnable r) { steps.add(() -> { r.run(); go(0); }); }

    void pause(long ms) { steps.add(() -> go(ms)); }

    static void say(boolean ok, String what) { Log.i(TAG, (ok ? "PASS " : "FAIL ") + what); }

    void check(String what, Is is) { steps.add(() -> { say(is.yes(), what); go(0); }); }

    void press(String label) {
        steps.add(() -> {
            View v = find(root, label);
            say(v != null, "press '" + label + "'");
            if (v != null) v.performClick();
            go(60);
        });
    }

    void await(String what, long limitMs, Is is) {
        steps.add(new Runnable() {
            long began;
            @Override public void run() {
                long now = android.os.SystemClock.elapsedRealtime();
                if (began == 0) began = now;
                if (is.yes()) { say(true, what + " (" + (now - began) + " ms)"); go(0); }
                else if (now - began > limitMs) { say(false, what + ": not within " + limitMs + " ms"); go(0); }
                else main.postDelayed(this, 100);
            }
        });
    }

    void shot(String name) {
        steps.add(() -> {
            Bitmap b = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(b));
            new Thread(() -> {
                try (FileOutputStream o = new FileOutputStream(new File(shots, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
                catch (Exception e) { Log.w(TAG, "shot " + e); }
            }).start();
            go(0);
        });
    }

    static View find(View v, String label) {
        CharSequence d = v.getContentDescription();
        CharSequence t = v instanceof android.widget.TextView ? ((android.widget.TextView) v).getText() : null;
        CharSequence h = v.getTooltipText();
        if (v.getVisibility() == View.VISIBLE && (starts(d, label) || starts(t, label) || starts(h, label))) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View f = find(((ViewGroup) v).getChildAt(i), label);
            if (f != null) return f;
        }
        return null;
    }

    private static boolean starts(CharSequence s, String label) { return s != null && s.toString().startsWith(label); }

    private static PairSwitch pair(View v) {
        if (v instanceof PairSwitch) return (PairSwitch) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            PairSwitch p = pair(((ViewGroup) v).getChildAt(i));
            if (p != null) return p;
        }
        return null;
    }

    // ── host ──
    @Override public long playheadMs() { return playhead; }
    @Override public void seekTo(long ms) { playhead = ms; }
    @Override public void onChanged() { }
    @Override public void recordUndo(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo) { undos.push(undo); }
    @Override public void refreshCards() { chain.setStack(clip.getAudioFx()); }
    @Override public void runStudioVoice() { }
    @Override public void hearDry(boolean dry) { }
    @NonNull @Override public File projectDir() {
        File d = new File(getCacheDir(), "soundlook-project");
        d.mkdirs();
        return d;
    }
    @NonNull @Override public BakedAudioCache cache() {
        if (cache == null) cache = new BakedAudioCache(this);
        return cache;
    }

    @Override protected void onDestroy() {
        CleanUpPreview.end();
        playing = false;
        super.onDestroy();
    }
}
