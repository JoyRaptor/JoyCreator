package com.fadcam.ui.faditor;

import android.app.Activity;
import android.app.Application;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.audio.fx.Bleep;
import com.fadcam.ui.faditor.audio.fx.EqBand;
import com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.transcript.NamedTranscript;
import com.fadcam.ui.faditor.transcript.Transcript;
import com.fadcam.ui.faditor.transcript.TranscriptWord;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.ArrayDeque;
import java.util.List;

/**
 * DEBUG BUILDS ONLY. The sound cards proved in the REAL editor on a project of its own ("TEST sound proof (agent)"): adds a
 * tone from the Add sheet, works its cards, carries one past another, bleeps a word from the transcript, plays the timeline
 * and writes down exactly what each sound lane's player put out, then saves. The queue script exports the project and
 * compares the file with what the preview played.
 *
 * <pre>am start -n com.fadcam.beta/com.fadcam.ui.faditor.SoundProofActivity -e wav (path of a 24 s 48 kHz mono wav)</pre>
 * logcat SOUNDPROOF; files/soundproof/ holds pictures, NAME.pcm per lane and NAME.txt (offset, channels, rate, where it was flushed).
 */
public final class SoundProofActivity extends Activity {
    static final String TAG = "SOUNDPROOF", NAME = "TEST sound proof (agent)";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Run run;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (run != null) run.stop();
        run = new Run(getApplication(), getIntent().getStringExtra("wav"));
        Intent i = new Intent(this, FaditorEditorActivity.class);
        String id = run.seed();
        if (id == null) { say(false, "the test project could not be saved"); finish(); return; }
        i.putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id);
        startActivity(i);
        finish();
    }

    static void say(boolean ok, String what) { Log.i(TAG, (ok ? "PASS " : "FAIL ") + what); }

    private static final class Run implements Application.ActivityLifecycleCallbacks {
        final Application app;
        final String wav;
        final File out;
        final ArrayDeque<Runnable> steps = new ArrayDeque<>();
        FaditorEditorActivity ed;
        String projectId, voiceId, toneId;
        boolean begun;

        Run(Application app, String wav) {
            this.app = app;
            this.wav = wav;
            out = new File(app.getExternalFilesDir(null), "soundproof");
            out.mkdirs();
            File[] old = out.listFiles();
            if (old != null) for (File f : old) f.delete();
            app.registerActivityLifecycleCallbacks(this);
            AudioClipPreviewPlayer.debugTail = (clip, clock) -> new Recorder(new File(out, clip.getId()), clip.getOffsetMs(), clock);
        }

        void stop() {
            app.unregisterActivityLifecycleCallbacks(this);
            AudioClipPreviewPlayer.debugTail = null;
        }

        /** A silent 24 s colour film, and speech cut from 2 s in, with an EQ whose keys sweep and a transcript. */
        String seed() {
            FaditorProject p = new FaditorProject(NAME);
            projectId = p.getId();
            Uri still = SolidColourFile.ensure(app, 0xFF2F6FDF, 0f);
            Clip film = new Clip(still, 24_000L);
            film.setSourceDurationMs(3_600_000L);
            film.setImageClip(true);
            film.setAudioMuted(true);
            p.getTimeline().addClip(film);
            AudioClip v = new AudioClip(Uri.fromFile(new File(wav)), 24_000);
            v.setInPointMs(2_000);
            v.setOutPointMs(20_000);
            v.setOffsetMs(1_000);
            v.setLabel("TEST voice");
            voiceId = v.getId();
            AudioFxCard eq = v.getOrCreateAudioFx().add(AudioFxTypes.EQ);
            new EqBand(EqBand.PEAK, true, 300, 9, 1).to(eq, 0);
            eq.addKey(1_000);
            new EqBand(EqBand.PEAK, true, 4_000, 9, 1).to(eq, 0, 12_000);
            Transcript t = new Transcript();
            for (int i = 0; i < 30; i++) t.words.add(new TranscriptWord("word" + i, 2_200 + i * 550, 2_600 + i * 550));
            v.addTranscript(new NamedTranscript("t1", "Transcript", "whisper", t));
            p.getTimeline().addAudioClip(v);
            return new ProjectStorage(app).save(p) ? projectId : null;
        }

        @Override public void onActivityResumed(@NonNull Activity a) {
            if (!(a instanceof FaditorEditorActivity)) return;
            ed = (FaditorEditorActivity) a;
            if (begun) return;
            begun = true;
            plan();
            MAIN.postDelayed(this::next, 6_000);
        }

        void plan() {
            shot("01_editor");
            // ── a tone of its own, from the Add sheet ──
            step(() -> call(field("editorTimeline"), "seekToTimelineMs", 3_000L));
            pause(600);
            step(() -> press(ed.findViewById(R.id.tool_add_asset), "Add"));
            pause(1_200);
            step(() -> press(inSheets(ed.getString(R.string.gen1_add_row)), "Tone or noise in the Add sheet"));
            pause(2_500);
            step(() -> {
                List<AudioClip> l = clips();
                say(l.size() == 2, "Add makes a second sound (" + l.size() + ")");
                if (l.size() < 2) return;
                AudioClip t = l.get(1);
                toneId = t.getId();
                say(Math.abs(t.getOffsetMs() - 3_000) < 60 && t.getTrimmedDurationMs() == 5_000 && AudioFxTypes.TONE.equals(t.getOrCreateAudioFx().get(0).id),
                        "it stands at the playhead (" + t.getOffsetMs() + " ms), 5 s long, with a Tone card");
            });
            shot("02_tone_added");
            // ── its cards, in its real drawer ──
            step(() -> invoke("showAudioDrawer", AudioClip.class, clip(toneId)));
            pause(900);
            step(() -> ((com.fadcam.ui.faditor.tools.ObjectDrawer) field("objectDrawer")).selectTab(1));
            pause(900);
            step(() -> press(inEditor(ed.getString(R.string.gen1_square)), "Square"));
            pause(500);
            step(() -> press(inEditor(ed.getString(R.string.aud1_fx_add_hover)), "Add effect"));
            pause(400);
            step(() -> press(inEditor("EQ. "), "EQ"));
            pause(900);
            shot("03_two_cards");
            step(() -> say(order().equals("tone eq "), "two cards on the tone: " + order()));
            step(() -> carry(inEditor(ed.getString(R.string.gen1_drag_hover, ed.getString(R.string.gen1_tone))), 900));
            pause(80);
            shot("04_carrying");
            step(this::letGo);
            pause(700);
            step(() -> say(order().equals("eq tone "), "carried below the EQ: " + order()));
            shot("05_carried");
            step(() -> press(ed.findViewById(R.id.btn_undo), "Undo"));
            pause(1_200);
            step(() -> say(order().equals("tone eq "), "one Undo puts it back: " + order()));
            step(() -> {   // a tone that slides and is shaped by the EQ under it, so the comparison has something to hold
                AudioFxStack s = clip(toneId).getOrCreateAudioFx();
                s.get(0).set("wave", 0);
                s.get(0).set("hz", 300);
                s.get(0).addKey(500);
                s.get(0).setAt("hz", 1_800, 4_500);
                new EqBand(EqBand.PEAK, true, 900, -9, 1).to(s.get(1), 0);
                invoke("refreshAudioClipCards", AudioClip.class, clip(toneId));
                ((com.fadcam.ui.faditor.tools.ObjectDrawer) field("objectDrawer")).hide();
            });
            pause(700);
            shot("06_keys_on_timeline");
            // ── a word bleeped from the transcript ──
            step(() -> call(field("editorTimeline"), "selectLayerItemById", voiceId));
            pause(500);
            step(() -> press(ed.findViewById(R.id.tool_transcript), "Transcript"));
            pause(2_000);
            step(() -> invoke("showWordScrubDrawer", int.class, 14));
            pause(1_200);
            step(() -> {
                View bar = ed.findViewById(R.id.editor_top_bar), words = (View) field("transcriptView");
                int under = top(ed.findViewById(R.id.word_scrub_drawer)) + ed.findViewById(R.id.word_scrub_drawer).getHeight();
                say(bar.getVisibility() != View.VISIBLE, "the title bar gives way to the word drawer");
                View first = firstShown((ViewGroup) ed.findViewById(R.id.transcript_panel));
                say(first != null && top(first) >= under && top(words) >= under, "the transcript starts below the drawer (" + (first == null ? "?" : top(first)) + ", drawer ends " + under + ")");
            });
            step(() -> press(ed.findViewById(R.id.word_scrub_bleep), "Bleep"));
            pause(900);
            step(() -> {
                AudioFxStack s = clip(voiceId).getAudioFx();
                long mid = 2_400 + 14 * 550 - 2_000;
                say(Bleep.at(s, mid) && !Bleep.at(s, mid - 300) && !Bleep.at(s, mid + 300), "the word is bleeped, its neighbours are not");
                say(ed.findViewById(R.id.word_scrub_bleep).isSelected(), "the button is lit");
            });
            shot("07_bleep");
            step(() -> press(ed.findViewById(R.id.word_scrub_close), "Close"));
            pause(700);
            step(() -> say(ed.findViewById(R.id.editor_top_bar).getVisibility() == View.VISIBLE && ed.findViewById(R.id.transcript_panel).getPaddingTop() < 60,
                    "closed: the title bar is back and the transcript is up again"));
            shot("07a_word_closed");
            // ── an adjustment layer over the tone's stretch, with an echo and an EQ on everything beneath it ──
            step(() -> {
                com.fadcam.ui.faditor.model.AdjustmentLayer l = new com.fadcam.ui.faditor.model.AdjustmentLayer();
                l.setLayerId("test-layer");
                l.setStartMs(10_000);
                l.setDurationMs(4_000);
                new EqBand(EqBand.HIGH_CUT, true, 1_500, 0, 0.8).to(l.getAudioFx().add(AudioFxTypes.EQ), 0);
                l.getAudioFx().get(0).addKey(500);
                l.getAudioFx().get(0).addKey(3_000);
                l.getAudioFx().add(AudioFxTypes.ECHO);
                ((FaditorProject) field("project")).getTimeline().addAdjustmentLayer(l);
                invoke("syncTimelineOverlays");
                invoke("showAdjustmentDrawer", com.fadcam.ui.faditor.model.AdjustmentLayer.class, l);
            });
            pause(900);
            step(() -> ((com.fadcam.ui.faditor.tools.ObjectDrawer) field("objectDrawer")).selectTab(1));
            pause(900);
            step(() -> say(inEditor(ed.getString(R.string.gen1_layer_note)) != null, "the layer's Sound tab shows its cards"));
            step(() -> {
                View panel = ed.findViewById(R.id.transcript_panel), drawer = (View) field("objectDrawer");
                View first = firstShown((ViewGroup) panel);
                say(panel.getVisibility() != View.VISIBLE || first != null && top(first) >= top(drawer) + drawer.getHeight(),
                        "no transcript shows through the drawer (" + (panel.getVisibility() == View.VISIBLE ? "it starts below" : "it stepped aside") + ")");
            });
            shot("07b_layer_sound");
            step(() -> ((com.fadcam.ui.faditor.tools.ObjectDrawer) field("objectDrawer")).hide());
            pause(600);
            step(() -> say(ed.findViewById(R.id.transcript_panel).getVisibility() == View.VISIBLE && ed.findViewById(R.id.transcript_panel).getPaddingTop() < 60,
                    "the drawer is gone: the transcript is back in its place"));
            shot("07c_marks");
            // ── play it all and write down what comes out ──
            step(() -> call(field("editorTimeline"), "seekToTimelineMs", 0L));
            pause(1_500);
            step(() -> { Recorder.on = true; press(ed.findViewById(R.id.btn_play_pause), "Play"); });
            pause(12_000);
            shot("08_playing");
            pause(9_500);
            step(() -> { press(ed.findViewById(R.id.btn_play_pause), "Pause"); Recorder.on = false; });
            pause(800);
            step(() -> { Recorder.closeAll(); invoke("saveProjectNow"); });
            pause(1_500);
            step(() -> Log.i(TAG, "PROJECT " + projectId + " VOICE " + voiceId + " TONE " + toneId));
        }

        // ── reaching into the editor ──

        List<AudioClip> clips() { return ((FaditorProject) field("project")).getTimeline().getAudioClips(); }

        AudioClip clip(String id) {
            for (AudioClip c : clips()) if (c.getId().equals(id)) return c;
            throw new IllegalStateException("no sound " + id);
        }

        String order() {
            StringBuilder b = new StringBuilder();
            for (AudioFxCard c : clip(toneId).getOrCreateAudioFx().cards()) b.append(c.id).append(' ');
            return b.toString();
        }

        Object field(String name) {
            try {
                Field f = FaditorEditorActivity.class.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(ed);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        }

        void invoke(String name) {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod(name);
                m.setAccessible(true);
                m.invoke(ed);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
        }

        void invoke(String name, Class<?> type, Object arg) {
            try {
                Method m = FaditorEditorActivity.class.getDeclaredMethod(name, type);
                m.setAccessible(true);
                m.invoke(ed, arg);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
        }

        static void call(Object on, String name, Object arg) {
            for (Method m : on.getClass().getMethods()) {
                if (!m.getName().equals(name) || m.getParameterTypes().length != 1) continue;
                try { m.invoke(on, arg); return; } catch (ReflectiveOperationException e) { throw new IllegalStateException(name, e); }
            }
            throw new IllegalStateException("no " + name);
        }

        View inEditor(String label) { return find(ed.getWindow().getDecorView(), label); }

        View inSheets(String label) {
            for (androidx.fragment.app.Fragment f : ed.getSupportFragmentManager().getFragments()) {
                if (!(f instanceof androidx.fragment.app.DialogFragment)) continue;
                android.app.Dialog d = ((androidx.fragment.app.DialogFragment) f).getDialog();
                View v = d == null || d.getWindow() == null ? null : find(d.getWindow().getDecorView(), label);
                if (v != null) return v;
            }
            return null;
        }

        static View find(View v, String label) {
            if (v.getVisibility() != View.VISIBLE) return null;
            CharSequence t = v instanceof android.widget.TextView ? ((android.widget.TextView) v).getText() : null;
            for (CharSequence s : new CharSequence[]{v.getContentDescription(), t, android.os.Build.VERSION.SDK_INT >= 26 ? v.getTooltipText() : null})
                if (s != null && s.toString().startsWith(label)) return v;
            if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
                View f = find(((ViewGroup) v).getChildAt(i), label);
                if (f != null) return f;
            }
            return null;
        }

        static void press(View v, String what) {
            View on = v;
            while (on != null && !on.isClickable()) on = on.getParent() instanceof View ? (View) on.getParent() : null;
            say(on != null, "press " + what);
            if (on != null) on.performClick();
        }

        static int top(View v) {
            int[] at = new int[2];
            v.getLocationInWindow(at);
            return at[1];
        }

        /** The highest button or word field on show in the panel, its full-height resize handle aside. */
        static View firstShown(ViewGroup g) {
            View best = null;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c.getVisibility() != View.VISIBLE || c.getId() == R.id.transcript_resize_handle) continue;
                View f = c instanceof ViewGroup ? firstShown((ViewGroup) c) : c;
                if (f != null && f.getHeight() > 0 && (best == null || top(f) < top(best))) best = f;
            }
            return best;
        }

        // ── a finger on a card's handle ──

        View handle;
        float handY;
        long downAt;

        void carry(View h, float dy) {
            say(h != null, "the card has a handle");
            handle = h;
            if (h == null) return;
            handY = 0;
            downAt = android.os.SystemClock.uptimeMillis();
            touch(MotionEvent.ACTION_DOWN);
            for (int i = 1; i <= 15; i++) { handY = dy * i / 15; touch(MotionEvent.ACTION_MOVE); }
        }

        void letGo() { if (handle != null) touch(MotionEvent.ACTION_UP); }

        void touch(int action) {
            MotionEvent e = MotionEvent.obtain(downAt, android.os.SystemClock.uptimeMillis(), action, 10, 500 + handY, 0);
            handle.dispatchTouchEvent(e);
            e.recycle();
        }

        // ── steps ──

        void next() {
            Runnable r = steps.poll();
            if (r == null) { stop(); Log.i(TAG, "SOUNDPROOF DONE"); return; }
            try { r.run(); } catch (RuntimeException e) { say(false, "a step threw " + e + " / " + e.getCause()); Log.e(TAG, "step", e); next(); }
        }

        void step(Runnable r) { steps.add(() -> { r.run(); MAIN.post(this::next); }); }
        void pause(long ms) { steps.add(() -> MAIN.postDelayed(this::next, ms)); }

        /** What the screen really shows: drawing the views by hand leaves out the picture whenever a layer draws it on the graphics chip. */
        void shot(String name) {
            steps.add(() -> {
                View v = ed.getWindow().getDecorView();
                Bitmap b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888);
                android.view.PixelCopy.request(ed.getWindow(), b, how -> {
                    if (how != android.view.PixelCopy.SUCCESS) Log.w(TAG, name + ": no picture (" + how + ")");
                    try (FileOutputStream f = new FileOutputStream(new File(out, name + ".png"))) { b.compress(Bitmap.CompressFormat.PNG, 100, f); }
                    catch (java.io.IOException e) { Log.w(TAG, "shot " + e); }
                    next();
                }, MAIN);
            });
        }

        @Override public void onActivityCreated(@NonNull Activity a, Bundle b) { }
        @Override public void onActivityStarted(@NonNull Activity a) { }
        @Override public void onActivityPaused(@NonNull Activity a) { }
        @Override public void onActivityStopped(@NonNull Activity a) { }
        @Override public void onActivitySaveInstanceState(@NonNull Activity a, @NonNull Bundle b) { }
        @Override public void onActivityDestroyed(@NonNull Activity a) { }
    }

    /** Last in a sound lane's chain: passes the sound on and writes it down, noting where each flush fell. */
    private static final class Recorder extends BaseAudioProcessor {
        static volatile boolean on;
        static final List<Recorder> ALL = new java.util.concurrent.CopyOnWriteArrayList<>();
        final File base;
        final long offsetMs;
        final StringBuilder notes = new StringBuilder();
        OutputStream pcm;
        long bytes;
        AudioFormat f;

        final com.fadcam.ui.faditor.compositor.PreviewStreamClock clock;
        /** Where on the clip the first recorded sample stands: the editor starts a lane a moment late and skips ahead by as much. */
        long startUs = -1;

        Recorder(File base, long offsetMs, com.fadcam.ui.faditor.compositor.PreviewStreamClock clock) {
            this.base = base;
            this.clock = clock;
            this.offsetMs = offsetMs;
            ALL.add(this);
        }

        @Override protected AudioFormat onConfigure(AudioFormat in) {
            f = in;
            return in.encoding == C.ENCODING_PCM_16BIT ? in : AudioFormat.NOT_SET;
        }

        @Override public void queueInput(ByteBuffer in) {
            int n = in.remaining();
            if (n == 0) return;
            byte[] x = new byte[n];
            in.get(x);
            ByteBuffer o = replaceOutputBuffer(n);
            o.put(x).flip();
            if (!on) return;
            synchronized (this) {
                if (startUs < 0) startUs = Math.max(0, clock.nextInputClipUs());
                try {
                    if (pcm == null) pcm = new BufferedOutputStream(new FileOutputStream(base.getPath() + ".pcm"));
                    pcm.write(x);
                    bytes += n;
                } catch (java.io.IOException e) { Log.w(TAG, "record " + e); }
            }
        }

        @Override protected void onFlush() { if (on && !clock.carriesOn()) notes.append("flush ")   /* a speed nudge is no break */.append(bytes).append('\n'); }

        static void closeAll() {
            for (Recorder r : ALL) synchronized (r) {
                if (r.pcm == null) continue;
                try (FileOutputStream t = new FileOutputStream(r.base.getPath() + ".txt")) {
                    r.pcm.close();
                    t.write(("offsetMs " + r.offsetMs + "\nstartUs " + Math.max(0, r.startUs) + "\nrate " + r.f.sampleRate + "\nchannels " + r.f.channelCount + "\n" + r.notes).getBytes());
                } catch (java.io.IOException e) { Log.w(TAG, "record " + e); }
                r.pcm = null;
            }
            ALL.clear();
        }
    }
}
