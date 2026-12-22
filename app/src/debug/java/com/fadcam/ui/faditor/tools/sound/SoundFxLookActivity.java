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
    @Override public void refreshCards() { }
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
        super.onDestroy();
    }
}
