package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.util.Log;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.EditText;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import cc.joycreator.fingers.FingerTime;

import com.fadcam.R;
import com.fadcam.looks.StateWalkFilmMaker;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.SolidColourFile;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.Assert;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What the sound walks through Studio share (SoundWalk*Test): a project of 8 s made in code, a finger on the editor's own
 * buttons, and an ear for the exported film.
 *
 * <p>The project: a silent film in two clips of 4 s, a red picture over it from 2 to 6 s, "song" (440 Hz) and "hum" (1000 Hz)
 * on a lane each, both 0 to 8 s. The two pitches tell the sounds apart in the film. Every walk exports the untouched project
 * first; a level is always told against that film at the same moment, so what the encoder does to a tone falls out.</p>
 *
 * <p>The model and the views are only read here. Everything that changes the project is a touch sent through the input system;
 * the two exceptions are words put into a text field that a touch has opened, and bringing a button of a row that scrolls
 * into sight. Checks are collected: a red one does not hide those after it.</p>
 */
final class SoundWalkRig {
    static final double SONG = 440, HUM = 1000, OTHER = 1900;
    static final double SONG_AT = 0.4, HUM_AT = 0.2, OTHER_AT = 0.3;
    /** How far a level may be from what was set, as a part of the untouched level: about half a decibel at full level. */
    static final double LEVEL_TOLERANCE = 0.06;
    /** Under this part of the untouched level a sound counts as gone (34 dB down). */
    static final double GONE = 0.02;
    /** How far a film's length may be from the untouched one's: one picture. */
    static final long LENGTH_TOLERANCE_MS = 100;
    /** Mean difference of a picture's colours, of 255, that a second encode may make. */
    static final double PICTURE_TOLERANCE = 4;
    private static final double[] LOOKED_AT = {1.25, 2.55, 3.75, 4.25, 5.55, 7.45};
    /** How far from those moments a picture may be, in s: at the cut the emulator drops several in a row. */
    private static final double NEAR = 0.51;
    private static final int RATE = 44100;
    /** Ten pictures a second: the cloud's emulator needs about a second to export one. */
    static final int FPS = 10;

    interface Body { void run() throws Exception; }

    final Context app = Emu.ins().getTargetContext();
    final String walk;
    final File out;
    final ProjectStorage st = new ProjectStorage(app);
    FaditorEditorActivity a;
    /** The project {@link #again} opens. */
    String id;
    private int fails, shots;
    private final List<String> red = new ArrayList<>();
    private final List<String> reported = new ArrayList<>();
    private final BroadcastReceiver done = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            synchronized (reported) { reported.add(String.valueOf(i.getStringExtra(ExportService.EXTRA_OUTPUT_PATH))); }
        }
    };

    SoundWalkRig(String walk) {
        this.walk = walk;
        out = Emu.dir("sound-walk/" + walk);
        // FFmpeg's ARM code cannot run on the cloud's emulator: there the sheet does not measure loudness.
        if (!"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0])) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;
        app.getSharedPreferences("faditor_ui", Context.MODE_PRIVATE).edit().putBoolean("coachmark_item_gestures_shown", true).commit();
        ContextCompat.registerReceiver(app, done, new IntentFilter(ExportService.ACTION_EXPORT_COMPLETED), ContextCompat.RECEIVER_EXPORTED);
    }

    // ── verdicts ────────────────────────────────────────────────────────────────────────────────────────────────

    void say(String line) {
        Log.i(Emu.TAG, line);
        try (FileWriter w = new FileWriter(new File(out, "measured.txt"), true)) { w.write(line + "\n"); } catch (java.io.IOException ignored) { }
    }

    void check(boolean ok, String what) {
        say((ok ? "PASS  " : "FAIL  ") + walk + ": " + what);
        if (!ok) { fails++; red.add(what); }
    }

    /** One piece of the walk: when it breaks off, that is said with a picture, and the walk goes on. */
    boolean step(String name, Body body) {
        say("STEP  " + walk + ": " + name);
        int before = fails;
        try {
            body.run();
        } catch (Throwable t) {
            check(false, name + " broke off: " + t);
            Log.w(Emu.TAG, name, t);
            try { shot("broke-off"); words(); } catch (Throwable ignored) { }
        }
        return fails == before;
    }

    /** The end of a walk: everything put away, and red when any check was. */
    void end() {
        try { app.unregisterReceiver(done); } catch (RuntimeException ignored) { }
        try { if (a != null) ui(() -> { a.finish(); return null; }); } catch (Exception ignored) { }
        Assert.assertEquals("checks that failed: " + red, 0, fails);
    }

    void shot(String name) throws Exception {
        Bitmap b = Emu.screen();
        if (b != null) Emu.save(b, new File(out, String.format(Locale.US, "%02d-%s.png", ++shots, name)));
    }

    /** Every word on the screen, for a walk that found no way on. */
    void words() throws Exception {
        StringBuilder s = new StringBuilder();
        ui(() -> { for (View r : roots()) tell(r, s); return null; });
        say("WORDS " + s);
    }

    private static void tell(View v, StringBuilder s) {
        if (v.getVisibility() != View.VISIBLE) return;
        CharSequence t = v instanceof TextView ? ((TextView) v).getText() : v.getContentDescription();
        if (t != null && t.length() > 0) s.append('[').append(t).append("] ");
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) tell(((ViewGroup) v).getChildAt(i), s);
    }

    // ── the project ─────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * A silent film of 8 s, its block going to and fro 48 pixels a picture: orange, or blue and the other way. Painted, not drawn through
     * the graphics chip: that left the first two pictures black in the file, and Studio was taken for black after opening (STU-openblack).
     */
    static void film(File to, boolean blue) throws Exception {
        StateWalkFilmMaker.make(to, FPS, 8 * FPS, blue, i -> { int d = i * 48 % 880; return Math.min(d, 880 - d) / 2; });
    }

    FaditorProject project() throws Exception {
        FaditorProject p = new FaditorProject("TEST sound walk " + walk);
        File film = new File(app.getFilesDir(), "TEST_walk_film.mp4");
        if (!film.exists()) film(film, false);
        for (int i = 0; i < 2; i++) {
            Clip c = new Clip(Uri.fromFile(film), 8000);
            c.setOutPointMs(4000 * (i + 1));
            c.setInPointMs(4000 * i);
            p.getTimeline().addClip(c);
        }
        Clip red = new Clip(SolidColourFile.ensure(app, Color.RED, 0f), 4000);
        red.setImageClip(true);
        red.setAudioMuted(true);
        red.setLayerId("video-a");
        red.setOverlayStartMs(2000);
        p.getTimeline().addOverlayClip(red);
        sound(p, "song", SONG, SONG_AT, "audio");
        sound(p, "hum", HUM, HUM_AT, "audio-2");
        return p;
    }

    private void sound(FaditorProject p, String name, double hz, double level, String lane) throws Exception {
        AudioClip c = new AudioClip(Uri.fromFile(tone(name, hz, level, 10)), 10_000);
        c.setOutPointMs(8000);
        c.setLabel(name);
        c.setLayerId(lane);
        c.setOffsetMs(0);
        p.getTimeline().addAudioClip(c, false);
    }

    /** The same project, its film with a sound of its own (1900 Hz all through) and "hum" alone on a lane. */
    FaditorProject projectWithOwnSound() throws Exception { return projectWithOwnSound(tone("own", OTHER, OTHER_AT, 8)); }

    /** The same with this for the film's sound. */
    FaditorProject projectWithOwnSound(File own) throws Exception {
        FaditorProject p = project();
        File to = heard(new File(app.getFilesDir(), "TEST_walk_film.mp4"), own, "TEST_walk_film_heard.mp4");
        for (int i = 0; i < 2; i++) p.getTimeline().getClip(i).setSourceUri(Uri.fromFile(to));
        for (AudioClip c : new ArrayList<>(p.getTimeline().getAudioClips())) if ("song".equals(c.getLabel())) p.getTimeline().removeAudioClip(c);
        return p;
    }

    /** A silent film with this for a sound of its own. */
    File heard(File silent, File own, String called) throws Exception {
        File to = new File(app.getFilesDir(), called);
        androidx.media3.transformer.EditedMediaItem picture = new androidx.media3.transformer.EditedMediaItem.Builder(
                androidx.media3.common.MediaItem.fromUri(Uri.fromFile(silent))).build();
        androidx.media3.transformer.EditedMediaItem sound = new androidx.media3.transformer.EditedMediaItem.Builder(
                androidx.media3.common.MediaItem.fromUri(Uri.fromFile(own))).build();
        java.util.concurrent.CountDownLatch made = new java.util.concurrent.CountDownLatch(1);
        Exception[] bad = new Exception[1];
        ui(() -> {
            new androidx.media3.transformer.Transformer.Builder(app).addListener(new androidx.media3.transformer.Transformer.Listener() {
                @Override public void onCompleted(@androidx.annotation.NonNull androidx.media3.transformer.Composition c,
                                                  @androidx.annotation.NonNull androidx.media3.transformer.ExportResult r) { made.countDown(); }
                @Override public void onError(@androidx.annotation.NonNull androidx.media3.transformer.Composition c,
                                              @androidx.annotation.NonNull androidx.media3.transformer.ExportResult r,
                                              @androidx.annotation.NonNull androidx.media3.transformer.ExportException e) { bad[0] = e; made.countDown(); }
            }).build().start(new androidx.media3.transformer.Composition.Builder(
                    new androidx.media3.transformer.EditedMediaItemSequence.Builder(picture).build(),
                    new androidx.media3.transformer.EditedMediaItemSequence.Builder(sound).build()).build(), to.getAbsolutePath());
            return null;
        });
        Assert.assertTrue("the test's film was made", made.await(180, java.util.concurrent.TimeUnit.SECONDS));
        if (bad[0] != null) throw bad[0];
        return to;
    }

    /** A film clip picked by a tap on its bar, the playhead taken to its middle first. */
    void pickClip(int i) throws Exception {
        String want = ui(() -> timeline().getClip(i).getId());
        goTo(ui(() -> (timeline().getClipStartMs(i) + timeline().getClip(i).getTrimmedDurationMs() / 2) / 1000.0));
        for (int go = 0; go < 3; go++) {
            float[] at = ui(() -> {
                Method m = EditorTimelineView.class.getDeclaredMethod("barOf", String.class);
                m.setAccessible(true);
                RectF r = new RectF((RectF) m.invoke(strip(), want));
                r.offset(-(Float) get(strip(), "scrollOffsetPx"), 0);
                int[] o = new int[2];
                strip().getLocationOnScreen(o);
                float d = app.getResources().getDisplayMetrics().density;
                return new float[]{o[0] + strip().getWidth() / 2f + 40 * d, o[1] + r.centerY()};
            });
            tapAt(at[0], at[1]);
            Emu.sleep(1500);
            if (picked().isEmpty() && ui(() -> (Integer) get(a, "selectedClipIndex")) == i) return;
        }
        throw new AssertionError("a tap on film clip " + i + " does not pick it");
    }
    /** A steady tone as a WAV file, on both sides. */
    File tone(String name, double hz, double level, int seconds) throws Exception {
        File f = new File(app.getFilesDir(), "TEST_" + name + ".wav");
        int n = RATE * seconds;
        ByteBuffer b = ByteBuffer.allocate(44 + n * 4).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(36 + n * 4).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 2)
                .putInt(RATE).putInt(RATE * 4).putShort((short) 4).putShort((short) 16).put("data".getBytes()).putInt(n * 4);
        for (int i = 0; i < n; i++) {
            short s = (short) Math.round(32767 * level * Math.sin(2 * Math.PI * hz * i / RATE));
            b.putShort(s).putShort(s);
        }
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        return f;
    }

    void open(FaditorProject p) throws Exception {
        Assert.assertTrue("the project saves", st.save(p));
        id = p.getId();
        start();
    }

    /** Started without ActivityScenario: with a dialog up something always moves, and it would wait for idle for good. */
    private void start() throws Exception {
        final FaditorEditorActivity old = a;
        a = null;
        app.startActivity(new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        for (int i = 0; i < 240 && a == null; i++) {
            Emu.sleep(250);
            Activity r = Emu.resumed();
            if (r instanceof FaditorEditorActivity && r != old && !r.isFinishing()) a = (FaditorEditorActivity) r;
        }
        Assert.assertNotNull("the editor opened", a);
        Assert.assertTrue("the project came up", until(60_000, () -> get(a, "project") != null && get(a, "editorTimeline") != null));
        Emu.sleep(5000);
    }

    /** Leaves by the editor's own Close and opens the project again from what was saved. */
    void leaveAndReopen() throws Exception {
        final Activity was = a;
        tap(R.id.btn_close);
        check(until(20_000, () -> was.isFinishing() || was.isDestroyed()), "Close leaves the editor");
        Emu.sleep(2000);
        start();
        double lit = pictureLit();
        for (int i = 0; i < 10 && lit <= 0.5; i++) { Emu.sleep(500); lit = pictureLit(); }
        shot("reopened");
        check(lit > 0.5, "opened again, the preview shows the film at its start: " + Math.round(lit * 100) + "% of it is not black");
    }

    /** The share of the preview's picture that is not black; a film at half its opacity still counts. (STU-openblack) */
    private double pictureLit() throws Exception {
        Rect c = ui(() -> {
            View layer = (View) get(a, "overlayLayer");
            Method m = FaditorEditorActivity.class.getDeclaredMethod("computeCanvasRect");
            m.setAccessible(true);
            RectF r = (RectF) m.invoke(a);
            int[] at = new int[2];
            layer.getLocationOnScreen(at);
            return new Rect(at[0] + Math.round(r.left), at[1] + Math.round(r.top), at[0] + Math.round(r.right), at[1] + Math.round(r.bottom));
        });
        Bitmap screen = Emu.screen();
        if (screen == null || !c.intersect(0, 0, screen.getWidth(), screen.getHeight())) return 0;
        Bitmap b = Bitmap.createScaledBitmap(Bitmap.createBitmap(screen.copy(Bitmap.Config.ARGB_8888, false), c.left, c.top, c.width(), c.height()), 96, 54, true);
        int lit = 0;
        for (int x = 0; x < 96; x++) for (int y = 0; y < 54; y++) {
            int p = b.getPixel(x, y);
            if (Math.max(Color.red(p), Math.max(Color.green(p), Color.blue(p))) > 16) lit++;
        }
        return lit / (96.0 * 54);
    }

    /** Opens the walk's project again after it was left. */
    void again() throws Exception { start(); }

    Timeline timeline() throws Exception { return ((FaditorProject) get(a, "project")).getTimeline(); }

    EditorTimelineView strip() throws Exception { return (EditorTimelineView) get(a, "editorTimeline"); }

    /** The sounds with this name, in the order they lie on the film. */
    List<AudioClip> sounds(String label) throws Exception {
        return ui(() -> {
            List<AudioClip> l = new ArrayList<>();
            for (AudioClip c : timeline().getAudioClips()) if (label.equals(c.getLabel())) l.add(c);
            l.sort((x, y) -> Long.compare(x.getOffsetMs(), y.getOffsetMs()));
            return l;
        });
    }

    AudioClip sound(String label) throws Exception {
        List<AudioClip> l = sounds(label);
        Assert.assertFalse("no sound called " + label, l.isEmpty());
        return l.get(0);
    }

    /** What the project says about its sounds: for the log only, never what a check on the film leans on. */
    String told() throws Exception {
        return ui(() -> {
            StringBuilder s = new StringBuilder();
            for (AudioClip c : timeline().getAudioClips()) {
                s.append(String.format(Locale.US, "%s %d-%d ms level %.2f%s keys", c.getLabel(), c.getOffsetMs(), c.getEndOnTimelineMs(),
                        c.getVolumeLevel(), c.isMuted() ? " MUTED" : ""));
                for (AudioClip.VolumeKeyframe k : c.getVolumeKeyframes()) s.append(String.format(Locale.US, " %d:%.2f", k.timeMs, k.volume));
                s.append("; ");
            }
            return s.toString();
        });
    }

    // ── the finger ──────────────────────────────────────────────────────────────────────────────────────────────

    static List<View> roots() {
        List<View> l = new ArrayList<>();
        for (View r : WindowInspector.getGlobalWindowViews()) if (r.isAttachedToWindow() && r.getVisibility() == View.VISIBLE) l.add(r);
        return l;
    }

    static View first(Predicate<View> p) {
        List<View> r = roots();
        for (int i = r.size() - 1; i >= 0; i--) {
            View hit = in(r.get(i), p);
            if (hit != null) return hit;
        }
        return null;
    }

    static View in(View v, Predicate<View> p) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v.isShown() && v.getWidth() > 0 && p.test(v)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View hit = in(((ViewGroup) v).getChildAt(i), p);
            if (hit != null) return hit;
        }
        return null;
    }

    /** Words or hover label: "=Mute" the whole of it, "Mute" a part. */
    static boolean says(View v, String what) {
        boolean whole = what.startsWith("=");
        String want = (whole ? what.substring(1) : what).toLowerCase(Locale.ROOT);
        for (CharSequence x : new CharSequence[]{v.getContentDescription(), v.getTooltipText(), v instanceof TextView ? ((TextView) v).getText() : null}) {
            if (x == null) continue;
            String have = x.toString().trim().toLowerCase(Locale.ROOT);
            if (whole ? have.equals(want) : have.contains(want)) return true;
        }
        return false;
    }

    View see(String what, long ms) throws Exception { return see(what, v -> says(v, what), ms); }

    View see(String name, Predicate<View> p, long ms) throws Exception {
        View v = look(p, ms);
        if (v == null) throw new AssertionError("nothing on the screen for \"" + name + "\"");
        return v;
    }

    View look(Predicate<View> p, long ms) throws Exception {
        View[] hit = new View[1];
        until(ms, () -> (hit[0] = first(p)) != null);
        return hit[0];
    }

    /** The view brought into sight in the row or page it scrolls in, and where it is on the screen. */
    Rect place(View v) throws Exception {
        ui(() -> v.requestRectangleOnScreen(new Rect(0, 0, v.getWidth(), v.getHeight()), true));
        Emu.sleep(500);
        return ui(() -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        });
    }

    void tap(View v) throws Exception {
        Rect r = place(v);
        tapAt(r.exactCenterX(), r.exactCenterY());
        Emu.sleep(900);
    }

    void tap(int viewId) throws Exception { tap(see(app.getResources().getResourceEntryName(viewId), v -> v.getId() == viewId, 8000)); }

    void tap(String what) throws Exception { tap(see(what, 8000)); }

    private static void send(long downAt, int action, float x, float y, boolean wait) { send(downAt, SystemClock.uptimeMillis(), action, x, y, wait, null); }

    private static void send(long downAt, long at, int action, float x, float y, boolean wait, FingerTime told) {
        MotionEvent e = MotionEvent.obtain(downAt, at, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        if (told != null) told.sending(e);
        Emu.ins().getUiAutomation().injectInputEvent(e, wait);
        e.recycle();
    }

    static void tapAt(float x, float y) {
        long t = SystemClock.uptimeMillis();
        send(t, MotionEvent.ACTION_DOWN, x, y, true);
        SystemClock.sleep(50);
        send(t, MotionEvent.ACTION_UP, x, y, true);
    }

    /**
     * Two taps as close together as a finger makes them; waiting for the app in between would make them two single ones. Each touch bears
     * the finger's own time: on a busy tablet the test itself got round to the second lift so late that the two were over 320 ms apart.
     */
    static void doubleTapAt(float x, float y) {
        FingerTime told = new FingerTime("SoundWalkRig double tap");
        long first = SystemClock.uptimeMillis();
        for (long t = first; t <= first + 130; t += 130) {
            until(t);
            send(t, t, MotionEvent.ACTION_DOWN, x, y, false, told);
            until(t + 50);
            send(t, t + 50, MotionEvent.ACTION_UP, x, y, false, told);
        }
        told.done();
        SystemClock.sleep(80);
    }

    private static void until(long at) {
        long left = at - SystemClock.uptimeMillis();
        if (left > 0) SystemClock.sleep(left);
    }

    /** Words put into the text field a touch has opened, and OK. */
    void type(String words) throws Exception {
        View f = see("a text field", v -> v instanceof EditText, 8000);
        ui(() -> { ((EditText) f).setText(words); return null; });
        // The keyboard comes up slowly here and pushes the box up: a touch on where OK was lands on the keyboard. So the keyboard is
        // waited for, then the box coming to rest; and OK is touched again while the box is still there, as a person would.
        for (int i = 0; i < 20 && !keyboard(f); i++) Emu.sleep(300);
        for (int go = 0; go < 3; go++) {
            View ok = look(v -> says(v, "=OK"), go == 0 ? 5000 : 500);
            if (ok == null) break;
            if (go > 0) say("INFO  " + walk + ": the box is still there; OK is touched again");
            Rect at = place(ok), before = null;
            for (int i = 0; i < 12 && !at.equals(before); i++) {
                Emu.sleep(600);
                before = at;
                at = place(ok);
            }
            tap(ok);
            Emu.sleep(1500);
        }
        Assert.assertNull("OK puts the box away", look(v -> v == f && v.isShown(), 500));
    }

    private static boolean keyboard(View field) throws Exception {
        return ui(() -> {
            android.view.WindowInsets w = field.getRootWindowInsets();
            return android.os.Build.VERSION.SDK_INT >= 30 && w != null && w.isVisible(android.view.WindowInsets.Type.ime());
        });
    }

    /** The playhead at a time, by the time display: tap it, type the time, OK. */
    void goTo(double second) throws Exception {
        tap(R.id.time_current);
        type(String.format(Locale.US, "0:%06.3f", second));
        long at = ui(() -> strip().getPlayheadPositionMs());
        Assert.assertTrue("the playhead went to " + second + " s: " + at, Math.abs(at - second * 1000) <= 60);
    }

    /** A row left folded shows only the sound's name on a thin line: its little arrow is tapped, as a person has to. */
    private void unfold(AudioClip c) throws Exception {
        for (int go = 0; go < 3; go++) if (!unfoldOnce(c)) return;
    }

    private boolean unfoldOnce(AudioClip c) throws Exception {
        float[] arrow = ui(() -> {
            Object rows = get(strip(), "layerRowRenderer");
            for (Object row : (List<?>) get(rows, "rows")) {
                com.fadcam.ui.faditor.layers.Track t = (com.fadcam.ui.faditor.layers.Track) get(row, "track");
                if (!t.isCollapsed()) continue;
                for (com.fadcam.ui.faditor.layers.TimedItem i : t.getItems()) if (c.getId().equals(i.getId())) {
                    RectF r = (RectF) get(row, "caretRect");
                    int[] o = new int[2];
                    strip().getLocationOnScreen(o);
                    return new float[]{o[0] + r.centerX() - (Float) get(strip(), "scrollOffsetPx"), o[1] + r.centerY() + (Float) get(rows, "lastAudioTopPx")};
                }
            }
            return null;
        });
        if (arrow == null) return false;
        say("INFO  " + walk + ": " + c.getLabel() + "'s row is folded; its arrow is tapped");
        tapAt(arrow[0], arrow[1]);
        Emu.sleep(1200);
        return true;
    }

    /** Where a sound's bar shows on the screen; the playhead is taken to its middle first when it does not. */
    @SuppressWarnings("unchecked")
    private float[] bar(AudioClip c) throws Exception {
        unfold(c);
        for (int go = 0; go < 2; go++) {
            ui(() -> {
                RectF r = ((Function<String, RectF>) get(strip(), "soundBody")).apply(c.getId());
                return r != null && strip().requestRectangleOnScreen(new Rect(0, Math.round(r.top), 1, Math.round(r.bottom)), true);
            });
            Emu.sleep(400);
            float[] at = ui(() -> {
                EditorTimelineView t = strip();
                RectF r = ((Function<String, RectF>) get(t, "soundBody")).apply(c.getId());
                if (r == null) return null;
                r = new RectF(r);
                r.offset(-(Float) get(t, "scrollOffsetPx"), 0);
                float d = app.getResources().getDisplayMetrics().density;
                float left = Math.max(r.left, 60 * d), right = Math.min(r.right, freeUpTo(t, d));
                if (right - left < 24 * d) return null;
                int[] o = new int[2];
                t.getLocationOnScreen(o);
                return new float[]{o[0] + (left + right) / 2, o[1] + r.centerY()};
            });
            if (at != null) return at;
            goTo((c.getOffsetMs() + c.getEndOnTimelineMs()) / 2000.0);
            Emu.sleep(800);
        }
        throw new AssertionError(c.getLabel() + " has no bar in sight");
    }

    /** The small picture and the close-up lie over the right of the timeline when they are open. */
    private float freeUpTo(EditorTimelineView t, float d) throws Exception {
        float free = t.getWidth() - 24 * d;
        int[] o = new int[2], c = new int[2];
        t.getLocationOnScreen(o);
        View small = ((com.fadcam.ui.faditor.player.PreviewPipController) get(a, "previewPip")).floatingWindow();
        if (small != null && small.isShown()) {
            small.getLocationOnScreen(c);
            free = Math.min(free, c[0] - o[0] - 8 * d);
        }
        return free;
    }

    String picked() throws Exception {
        return ui(() -> {
            int i = strip().getSelectedAudioIndex();
            return i < 0 ? "" : timeline().getAudioClip(i).getId();
        });
    }

    /** One tap on a sound's bar picks it. */
    void pick(AudioClip c) throws Exception {
        for (int go = 0; go < 3 && !c.getId().equals(picked()); go++) {
            float[] at = bar(c);
            tapAt(at[0], at[1]);
            Emu.sleep(1500);
        }
        Assert.assertEquals("a tap on " + c.getLabel() + " picks it", c.getId(), picked());
    }

    /** Two taps on a sound's bar open its drawer. */
    void drawer(AudioClip c) throws Exception {
        pick(c);
        for (int go = 0; go < 3; go++) {
            if (look(v -> says(v, "Tap to type an exact percentage"), 1500) != null) return;
            float[] at = bar(c);
            doubleTapAt(at[0], at[1]);
            // Long enough for a slow emulator: two more taps on a drawer that is just coming would put it away again.
            if (look(v -> says(v, "Tap to type an exact percentage"), 8000) != null) { Emu.sleep(1000); return; }
        }
        throw new AssertionError("two taps on " + c.getLabel() + " do not open its drawer");
    }

    /** The drawer put away the way a person does: Back. */
    void closeDrawer() throws Exception {
        if (look(v -> says(v, "Tap to type an exact percentage"), 500) == null) return;
        Emu.shell("input keyevent 4");
        Emu.sleep(1200);
        if (a.isFinishing()) throw new AssertionError("Back left the editor instead of closing the drawer");
    }

    /** One of the drawer's value pills: tap it, type the value, OK. */
    void set(String pill, String value) throws Exception {
        tap(see(pill, v -> says(v, pill) && says(v, "Tap to type"), 5000));
        type(value);
        View now = look(v -> says(v, pill) && says(v, "Tap to type"), 3000);
        say("INFO  " + walk + ": " + pill + ", typed " + value + ", reads " + (now instanceof TextView ? ui(() -> ((TextView) now).getText()) : "nothing"));
    }

    /** The sound's level by the Volume tool: its drawer opened by a tap, a tap on the bar where the level lies. */
    void volumeBar(double level) throws Exception {
        tap(R.id.tool_mute);
        volumeBarHere(level);
    }

    /** The same with that drawer open already. */
    void volumeBarHere(double level) throws Exception {
        Rect r = place(see("the volume bar", v -> v.getId() == R.id.volume_bar, 5000));
        float side = 16 * app.getResources().getDisplayMetrics().density;
        tapAt(r.left + side + (float) (level / 2) * (r.width() - 2 * side), r.exactCenterY());
        Emu.sleep(900);
        View says = see("the volume's number", v -> v.getId() == R.id.volume_drawer_value, 3000);
        say("INFO  " + walk + ": the Volume tool reads " + ui(() -> ((TextView) says).getText()));
    }

    /** Cuts a sound at a moment with the Split tool and deletes what comes after. */
    void cutOff(String label, double second) throws Exception {
        pick(sound(label));
        goTo(second);
        tap(R.id.tool_split);
        Emu.sleep(1000);
        List<AudioClip> two = sounds(label);
        check(two.size() == 2, "Split makes two of " + label + ": " + told());
        pick(two.get(1));
        tap(R.id.tool_delete);
        Emu.sleep(1000);
        check(sounds(label).size() == 1, "Delete takes the later piece of " + label + ": " + told());
    }
    void undo() throws Exception { tap(R.id.btn_undo); Emu.sleep(700); }

    void redo() throws Exception { tap(R.id.btn_redo); Emu.sleep(700); }

    /** Answers the system's file picker with a file instead of showing it. */
    static final class Picker extends Instrumentation.ActivityMonitor {
        volatile int asked;
        private final Uri uri;

        Picker(File f) { uri = Uri.fromFile(f); }

        @Override public Instrumentation.ActivityResult onStartActivity(Intent i) {
            if (!Intent.ACTION_OPEN_DOCUMENT.equals(i.getAction())) return null;
            asked++;
            return new Instrumentation.ActivityResult(Activity.RESULT_OK, new Intent().setData(uri));
        }
    }

    /** Holds the close-up at one moment of the film and sweeps to another; both have to be in sight beside the playhead. */
    void sweep(double from, double to) throws Exception {
        View wave = see("the close-up", v -> v.getClass().getSimpleName().equals("CloseUpView"), 5000);
        Rect r = place(wave);
        float second = 112 * app.getResources().getDisplayMetrics().density;
        double head = ui(() -> strip().getPlayheadPositionMs()) / 1000.0;
        float x0 = r.exactCenterX() + (float) (from - head) * second, x1 = r.exactCenterX() + (float) (to - head) * second, y = r.top + r.height() * 0.3f;
        long t = SystemClock.uptimeMillis();
        send(t, MotionEvent.ACTION_DOWN, x0, y, true);
        SystemClock.sleep(900);
        for (int i = 1; i <= 20; i++) {
            send(t, MotionEvent.ACTION_MOVE, x0 + (x1 - x0) * i / 20, y, true);
            SystemClock.sleep(25);
        }
        SystemClock.sleep(200);
        send(t, MotionEvent.ACTION_UP, x1, y, true);
        Emu.sleep(900);
    }

    /** The stretch the close-up holds picked, in seconds of the film. */
    double[] swept() throws Exception {
        com.fadcam.ui.faditor.sound.SoundDesk d = (com.fadcam.ui.faditor.sound.SoundDesk) get(a, "soundDesk");
        return ui(() -> d.focus().picked() ? new double[]{d.focus().from() / 1000.0, d.focus().to() / 1000.0} : null);
    }

    // ── the export ──────────────────────────────────────────────────────────────────────────────────────────────

    /** Export, by its button; {@code sheet} does what is wanted in the sheet before "Export now". */
    File export(String name, Body sheet) throws Exception {
        int had;
        synchronized (reported) { had = reported.size(); }
        tap(R.id.btn_export);
        see("=Export now", 20_000);
        Emu.sleep(1000);
        View field = see("the file's name", v -> v instanceof EditText, 5000);
        ui(() -> { ((EditText) field).setText("TEST_walk_" + walk + "_" + name); return null; });
        Emu.sleep(700);
        if (sheet != null) sheet.run();
        shot("sheet-" + name);
        long from = SystemClock.uptimeMillis();
        tap("=Export now");
        View end = look(v -> v.getId() == R.id.export_btn_done, 300_000);
        shot("exported-" + name);
        if (end == null) { words(); throw new AssertionError("no \"Export complete\" for " + name); }
        until(15_000, () -> { synchronized (reported) { return reported.size() > had; } });
        String path;
        synchronized (reported) { path = reported.size() > had ? reported.get(reported.size() - 1) : null; }
        Assert.assertNotNull("the export told where " + name + " is", path);
        say("INFO  " + walk + ": " + name + " exported in " + (SystemClock.uptimeMillis() - from) / 1000 + " s");
        backFromExport();
        return Emu.exportedFile(app, path, "TEST_walk_" + walk + "_" + name + (path.endsWith(".m4a") ? ".m4a" : ".mp4"));
    }

    /** A tick box of the export sheet, touched. */
    void tick(String what) throws Exception {
        View box = see(what, v -> v instanceof android.widget.CheckBox && says(v, what), 5000);
        tap(box);
        Assert.assertTrue(what + " is ticked", ui(() -> ((android.widget.CheckBox) box).isChecked()));
    }

    /** Every file the exports have told of since {@code from} of them, once no more came for 20 s. */
    List<File> filesSince(int from, int wanted) throws Exception {
        long last = SystemClock.uptimeMillis();
        int seen = -1;
        while (SystemClock.uptimeMillis() - last < (seen < from + wanted ? 90_000 : 20_000)) {
            int n = filesTold();
            if (n != seen) { seen = n; last = SystemClock.uptimeMillis(); }
            SystemClock.sleep(500);
        }
        backFromExport();
        List<File> l = new ArrayList<>();
        List<String> now;
        synchronized (reported) { now = new ArrayList<>(reported.subList(from, reported.size())); }
        for (String r : now) {
            say("INFO  " + walk + ": the export told of " + r.substring(r.lastIndexOf('/') + 1));
            l.add(Emu.exportedFile(app, r, "TEST_walk_stem_" + l.size() + ".m4a"));
        }
        return l;
    }

    int filesTold() { synchronized (reported) { return reported.size(); } }

    /** Back to the editor from the export's own page (its Done leaves the editor). */
    void backFromExport() throws Exception {
        Emu.sleep(1500);
        for (int i = 0; i < 3; i++) {
            View back = look(v -> v.getId() == R.id.export_btn_back, 1500);
            if (back == null) return;
            tap(back);
            Emu.sleep(2500);
        }
    }

    Film film(String name) throws Exception {
        Film f = new Film(export(name, null), true);
        say("INFO  " + walk + ": " + name + " is " + f);
        return f;
    }

    /** An exported film: both sides of its sound, and its pictures. */
    static final class Film {
        double[] left = new double[0], right = new double[0];
        int rate = RATE;
        long lengthMs;
        int pictures;
        /** The pictures near the moments looked at, by their own time in the file (us). */
        final java.util.TreeMap<Long, Bitmap> looks = new java.util.TreeMap<>();

        Film(File f, boolean picture) throws Exception {
            MediaMetadataRetriever m = new MediaMetadataRetriever();
            m.setDataSource(f.getPath());
            lengthMs = Long.parseLong(m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            MediaExtractor x = new MediaExtractor();
            x.setDataSource(f.getPath());
            int sound = -1;
            for (int i = 0; i < x.getTrackCount(); i++) {
                String mime = String.valueOf(x.getTrackFormat(i).getString(MediaFormat.KEY_MIME));
                if (mime.startsWith("audio/") && sound < 0) sound = i;
                if (!mime.startsWith("video/")) continue;
                x.selectTrack(i);
                while (x.getSampleTime() >= 0) {
                    pictures++;
                    for (double s : LOOKED_AT) if (Math.abs(x.getSampleTime() / 1e6 - s) < NEAR) looks.put(x.getSampleTime(), null);
                    if (!x.advance()) break;
                }
                x.unselectTrack(i);
            }
            if (!picture) looks.clear();
            for (Long t : new ArrayList<>(looks.keySet())) {
                Bitmap b = m.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST);
                looks.put(t, b == null ? null : Bitmap.createScaledBitmap(b, 96, 54, true).copy(Bitmap.Config.ARGB_8888, false));
            }
            m.release();
            if (sound >= 0) hear(x, sound);
            x.release();
        }

        private void hear(MediaExtractor x, int track) throws Exception {
            x.selectTrack(track);
            x.seekTo(0, MediaExtractor.SEEK_TO_CLOSEST_SYNC);
            MediaFormat mf = x.getTrackFormat(track);
            MediaCodec c = MediaCodec.createDecoderByType(mf.getString(MediaFormat.KEY_MIME));
            c.configure(mf, null, null, 0);
            c.start();
            java.io.ByteArrayOutputStream l = new java.io.ByteArrayOutputStream();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int sides = mf.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            rate = mf.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            boolean fed = false, end = false;
            long firstUs = -1;
            while (!end) {
                if (!fed) {
                    int i = c.dequeueInputBuffer(10_000);
                    if (i >= 0) {
                        int n = x.readSampleData(c.getInputBuffer(i), 0);
                        fed = n < 0;
                        c.queueInputBuffer(i, 0, Math.max(0, n), fed ? 0 : Math.max(0, x.getSampleTime()), fed ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        if (!fed) x.advance();
                    }
                }
                int o = c.dequeueOutputBuffer(info, 10_000);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    sides = c.getOutputFormat().getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    rate = c.getOutputFormat().getInteger(MediaFormat.KEY_SAMPLE_RATE);
                }
                if (o < 0) continue;
                if (info.size > 0) {
                    if (firstUs < 0) firstUs = info.presentationTimeUs;
                    byte[] b = new byte[info.size];
                    c.getOutputBuffer(o).get(b);
                    l.write(b);
                }
                end = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                c.releaseOutputBuffer(o, false);
            }
            c.stop();
            c.release();
            java.nio.ShortBuffer s = ByteBuffer.wrap(l.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
            int n = s.remaining() / sides;
            left = new double[n];
            right = new double[n];
            for (int i = 0; i < n; i++) {
                left[i] = s.get(i * sides) / 32768.0;
                right[i] = s.get(i * sides + (sides > 1 ? 1 : 0)) / 32768.0;
            }
        }

        /** How loud a pitch is around a moment (0.2 s of it), on the left or the right; 1 = full scale. */
        double at(double second, double hz, boolean onRight) {
            double[] x = onRight ? right : left;
            int n = rate / 5, from = (int) Math.round(second * rate) - n / 2;
            if (from < 0 || from + n > x.length) return 0;
            double re = 0, im = 0, all = 0;
            for (int i = 0; i < n; i++) {
                double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / n), p = 2 * Math.PI * hz * i / rate;
                re += w * x[from + i] * Math.cos(p);
                im += w * x[from + i] * Math.sin(p);
                all += w;
            }
            return 2 * Math.hypot(re, im) / all;
        }

        double at(double second, double hz) { return at(second, hz, false); }

        @Override public String toString() {
            return String.format(Locale.US, "%d ms, %d pictures, sound %.2f s at %d", lengthMs, pictures, left.length / (double) rate, rate);
        }
    }

    /** The untouched film must have both sounds all the way through, or nothing can be told against it. */
    Film base() throws Exception {
        Film f = film("untouched");
        double at = 0;
        for (double s = 0.5; s < 8; s += 0.5) at = Math.max(at, Math.max(Math.abs(f.at(s, SONG) / SONG_AT - 1), Math.abs(f.at(s, HUM) / HUM_AT - 1)));
        Assert.assertTrue("the untouched film has song and hum at their own levels throughout (off by " + at + ")", at < LEVEL_TOLERANCE);
        check(f.lengthMs > 7900 && f.lengthMs < 8200, "the untouched film is 8 s long: " + f.lengthMs + " ms");
        return f;
    }

    /** The level of a pitch in a film at some moments, as a part of its own level ({@code full}), against what was set. */
    void level(Film f, String what, double hz, double full, double[] at, double[] want) {
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < at.length; i++) {
            double got = f.at(at[i], hz) / full;
            boolean near = want[i] == 0 ? got < GONE : Math.abs(got - want[i]) <= LEVEL_TOLERANCE;
            ok &= near;
            s.append(String.format(Locale.US, "%s%.2f s: %.2f (set %.2f)%s", i == 0 ? "" : ", ", at[i], got, want[i], near ? "" : " <--"));
        }
        check(ok, what + ": " + s);
    }

    void level(Film f, String what, double hz, double full, double want, double... at) {
        double[] w = new double[at.length];
        Arrays.fill(w, want);
        level(f, what, hz, full, at, w);
    }

    /** The picture and the timing are as in the untouched film. */
    void samePicture(Film was, Film now, String when) throws Exception {
        check(Math.abs(now.lengthMs - was.lengthMs) <= LENGTH_TOLERANCE_MS && Math.abs(now.pictures - was.pictures) <= 2,
                when + ": as long as before (" + was.lengthMs + " ms, " + was.pictures + " pictures; now " + now.lengthMs + " ms, " + now.pictures + ")");
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < LOOKED_AT.length; i++) {
            // The emulator's encoder leaves out a picture now and then, not always the same one: the nearest that both films have.
            Long one = null, two = null;
            for (Long t : was.looks.keySet()) for (Long u : now.looks.keySet()) {
                if (Math.abs(t - u) < 5000 && Math.abs(t / 1e6 - LOOKED_AT[i]) < NEAR
                        && (one == null || Math.abs(t / 1e6 - LOOKED_AT[i]) < Math.abs(one / 1e6 - LOOKED_AT[i]))) { one = t; two = u; }
            }
            double d = one == null ? 255 : differs(was.looks.get(one), now.looks.get(two));
            s.append(String.format(Locale.US, " %.2f s: %.1f", one == null ? LOOKED_AT[i] : one / 1e6, d));
            if (one == null) s.append(" (no picture that both films have within half a second: " + was.looks.keySet() + " / " + now.looks.keySet() + ")");
            if (d <= PICTURE_TOLERANCE) continue;
            ok = false;
            if (one == null || was.looks.get(one) == null || now.looks.get(two) == null) continue;
            Emu.save(was.looks.get(one), new File(out, String.format(Locale.US, "%02d-was-%.2f.png", ++shots, one / 1e6)));
            Emu.save(now.looks.get(two), new File(out, String.format(Locale.US, "%02d-now-%.2f.png", ++shots, two / 1e6)));
        }
        check(ok, when + ": the same pictures (mean difference of 255, at most " + PICTURE_TOLERANCE + "):" + s);
    }

    /** How far two films' pictures are apart around a moment (mean of 255), or -1 with no picture there in both. */
    static double change(Film was, Film now, double second) {
        for (Long t : was.looks.keySet()) for (Long u : now.looks.keySet()) {
            if (Math.abs(t - u) < 5000 && Math.abs(t / 1e6 - second) < NEAR) return differs(was.looks.get(t), now.looks.get(u));
        }
        return -1;
    }

    private static double differs(Bitmap x, Bitmap y) {
        if (x == null || y == null || x.getWidth() != y.getWidth()) return 255;
        long sum = 0;
        for (int i = 0; i < x.getWidth(); i++) for (int j = 0; j < x.getHeight(); j++) {
            int p = x.getPixel(i, j), q = y.getPixel(i, j);
            sum += Math.abs(Color.red(p) - Color.red(q)) + Math.abs(Color.green(p) - Color.green(q)) + Math.abs(Color.blue(p) - Color.blue(q));
        }
        return sum / 3.0 / x.getWidth() / x.getHeight();
    }

    // ── the drawer's tabs, sliders and keys ─────────────────────────────────────────────────────────────────────

    /** One of the drawer's own tabs, in its upper lines ("Sound", "Effects", "Move"). */
    void tab(String name) throws Exception {
        tap(see("the tab " + name, v -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            return says(v, "=" + name) && at[1] < 130 * v.getResources().getDisplayMetrics().density;
        }, 5000));
        Emu.sleep(700);
    }

    /** A sound's Effects page: its drawer by two taps, then the tab. */
    void effects(AudioClip c) throws Exception { drawer(c); tab("Effects"); }

    /** Back to the drawer's first tab, and the drawer away. */
    void leaveEffects() throws Exception { tab("Sound"); closeDrawer(); }

    /** An effect picked in the Effects page; the picker is opened first when the clip has cards already. */
    void addEffect(String name) throws Exception {
        // From the front of its label: "Echo. " is also the end of "Remove room echo. ", a clean-up.
        Predicate<View> chip = v -> v.getContentDescription() != null && v.getContentDescription().toString().startsWith(name + ". ");
        if (look(chip, 1500) == null) tap("Add an effect or clean-up to this clip");
        tap(see(name, chip, 5000));
        Emu.sleep(700);
    }

    /** A finger put on a slider where {@code along} (0 to 1) of its way is. */
    void slide(String label, double along) throws Exception {
        View bar = see("the slider " + label, v -> v instanceof android.widget.SeekBar && says(v, label), 5000);
        Rect r = place(bar);
        int left = bar.getPaddingLeft(), right = bar.getPaddingRight();
        tapAt(r.left + left + (float) along * (r.width() - left - right), r.exactCenterY());
        Emu.sleep(900);
        say("INFO  " + walk + ": the slider reads " + ui(bar::getContentDescription));
    }

    /** The keyframe diamond that shows. */
    void diamond() throws Exception { tap(app.getString(R.string.desc_keyframe_toggle)); }

    List<com.fadcam.ui.faditor.audio.fx.AudioFxCard> cards(String label) throws Exception {
        AudioClip c = sound(label);
        return ui(() -> {
            List<com.fadcam.ui.faditor.audio.fx.AudioFxCard> l = new ArrayList<>();
            if (c.getAudioFx() != null) for (int i = 0; i < c.getAudioFx().size(); i++) l.add(c.getAudioFx().get(i));
            return l;
        });
    }

    String cardsTold(String label) throws Exception {
        StringBuilder s = new StringBuilder(label).append(':');
        for (com.fadcam.ui.faditor.audio.fx.AudioFxCard c : cards(label)) s.append(' ').append(c.toJson());
        return s.toString();
    }

    /** How loud a steady pitch is behind an echo once its repeats have built up: they fall on the pitch's own wave. */
    static double echoed(double hz, double delayMs, double repeats, double mix) {
        double p = -2 * Math.PI * hz * delayMs / 1000, dr = 1 - repeats * Math.cos(p), di = -repeats * Math.sin(p), n = dr * dr + di * di;
        double qr = (Math.cos(p) * dr + Math.sin(p) * di) / n, qi = (Math.sin(p) * dr - Math.cos(p) * di) / n;
        return Math.hypot(1 + mix * qr, mix * qi);
    }

    /** The Echo card as it comes. */
    static double echoed(double hz) { return echoed(hz, 300, 0.35, 0.35); }

    /** A sound file as the app keeps its cleaned copies: AAC in an MP4 box. */
    void asCopy(File wav, File to) throws Exception {
        java.util.concurrent.CountDownLatch made = new java.util.concurrent.CountDownLatch(1);
        Exception[] bad = new Exception[1];
        ui(() -> {
            new androidx.media3.transformer.Transformer.Builder(app).addListener(new androidx.media3.transformer.Transformer.Listener() {
                @Override public void onCompleted(@androidx.annotation.NonNull androidx.media3.transformer.Composition c,
                                                  @androidx.annotation.NonNull androidx.media3.transformer.ExportResult r) { made.countDown(); }
                @Override public void onError(@androidx.annotation.NonNull androidx.media3.transformer.Composition c,
                                              @androidx.annotation.NonNull androidx.media3.transformer.ExportResult r,
                                              @androidx.annotation.NonNull androidx.media3.transformer.ExportException e) { bad[0] = e; made.countDown(); }
            }).build().start(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(wav)), to.getAbsolutePath());
            return null;
        });
        Assert.assertTrue("the test's copy was made", made.await(120, java.util.concurrent.TimeUnit.SECONDS));
        if (bad[0] != null) throw bad[0];
    }

    // ── what the preview plays ──────────────────────────────────────────────────────────────────────────────────

    /** Every sound's tape by the clip's id, while {@link #listenIn} is on; a player made anew has a new one. */
    private final java.util.Map<String, Tape> tapes = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.Map<String, Float> gates = new java.util.concurrent.ConcurrentHashMap<>();

    /** Puts a tape behind every sound's own player. Before the editor opens; {@link #listenOff} when done. */
    void listenIn() {
        com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer.debugTail = (clip, clock) -> {
            Tape t = new Tape(clip.getOffsetMs(), clock);
            tapes.put(clip.getId(), t);
            return t;
        };
    }

    static void listenOff() { com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer.debugTail = null; }

    /** Plays from one moment to another by the Play button. */
    void play(double from, double to) throws Exception {
        goTo(from);
        Emu.sleep(1500);
        gates.clear();
        tap(R.id.btn_play_pause);
        long end = SystemClock.uptimeMillis() + 60_000;
        while (SystemClock.uptimeMillis() < end && ui(() -> strip().getPlayheadPositionMs()) < to * 1000) {
            ui(() -> {
                List<?> players = (List<?>) get(a, "audioPlayers");
                for (int i = 0; i < players.size() && i < timeline().getAudioClips().size(); i++) {
                    if (!(players.get(i) instanceof com.fadcam.ui.faditor.compositor.AudioClipPreviewPlayer)) continue;
                    Object p = get(players.get(i), "player");
                    if (p != null) gates.put(timeline().getAudioClip(i).getId(), ((androidx.media3.common.Player) p).getVolume());
                }
                return null;
            });
            SystemClock.sleep(200);
        }
        long at = ui(() -> strip().getPlayheadPositionMs());
        tap(R.id.btn_play_pause);
        check(at >= to * 1000 - 100, "the preview played from " + from + " to " + to + " s: it got to " + at + " ms");
    }

    /** How loud a sound's player gives its pitch at a moment, its own volume knob counted in; NaN when it did not play there. */
    double played(String label, double second, double hz, boolean right) throws Exception {
        String of = sound(label).getId();
        Tape t = tapes.get(of);
        Float gate = gates.get(of);
        return t == null || gate == null ? Double.NaN : t.at(second, hz, right) * gate;
    }

    /** As {@link #level}, for the preview. */
    void playedLevel(String label, String what, double hz, double full, boolean right, double[] at, double[] want) throws Exception {
        StringBuilder s = new StringBuilder();
        boolean ok = true;
        for (int i = 0; i < at.length; i++) {
            double got = played(label, at[i], hz, right) / full;
            boolean near = want[i] == 0 ? got < GONE : Math.abs(got - want[i]) <= LEVEL_TOLERANCE;
            ok &= near;
            s.append(String.format(Locale.US, "%s%.2f s: %.2f (set %.2f)%s", i == 0 ? "" : ", ", at[i], got, want[i], near ? "" : " <--"));
        }
        check(ok, what + ": " + s);
    }

    /** What one sound's player put out, both sides, piece by piece from each place it was started at. */
    static final class Tape extends androidx.media3.common.audio.BaseAudioProcessor {
        private final long offsetMs;
        private final com.fadcam.ui.faditor.compositor.PreviewStreamClock clock;
        private final List<Long> starts = new ArrayList<>();
        private final List<java.io.ByteArrayOutputStream> parts = new ArrayList<>();
        private boolean fresh = true;
        private int rate, sides;

        Tape(long offsetMs, com.fadcam.ui.faditor.compositor.PreviewStreamClock clock) { this.offsetMs = offsetMs; this.clock = clock; }

        @Override protected AudioFormat onConfigure(AudioFormat in) {
            rate = in.sampleRate;
            sides = in.channelCount;
            return in.encoding == androidx.media3.common.C.ENCODING_PCM_16BIT ? in : AudioFormat.NOT_SET;
        }

        @Override public void queueInput(ByteBuffer in) {
            int n = in.remaining();
            if (n == 0) return;
            byte[] x = new byte[n];
            in.get(x);
            replaceOutputBuffer(n).put(x).flip();
            synchronized (this) {
                if (fresh) {
                    starts.add(Math.max(0, clock.nextInputClipUs()));
                    parts.add(new java.io.ByteArrayOutputStream());
                    fresh = false;
                }
                parts.get(parts.size() - 1).write(x, 0, n);
            }
        }

        @Override protected void onFlush() {
            if (clock.carriesOn()) return;   // a speed nudge is no break
            synchronized (this) { fresh = true; }
        }

        /** From the last piece that has the moment whole. */
        synchronized double at(double second, double hz, boolean right) {
            for (int k = parts.size() - 1; k >= 0; k--) {
                java.nio.ShortBuffer b = ByteBuffer.wrap(parts.get(k).toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer();
                double[] x = new double[b.remaining() / sides];
                for (int i = 0; i < x.length; i++) x[i] = b.get(i * sides + (right && sides > 1 ? 1 : 0)) / 32768.0;
                double got = pitch(x, rate, second - offsetMs / 1000.0 - starts.get(k) / 1e6, hz);
                if (!Double.isNaN(got)) return got;
            }
            return Double.NaN;
        }
    }

    /** How strong a pitch is in the fifth of a second around a moment; NaN when that is not there whole. */
    static double pitch(double[] x, int rate, double second, double hz) {
        int n = rate / 5, from = (int) Math.round(second * rate) - n / 2;
        if (from < 0 || from + n > x.length) return Double.NaN;
        double re = 0, im = 0;
        for (int i = 0; i < n; i++) {
            double w = 1 - Math.cos(2 * Math.PI * i / n), p = 2 * Math.PI * hz * i / rate;
            re += x[from + i] * w * Math.cos(p);
            im += x[from + i] * w * Math.sin(p);
        }
        return 2 * Math.hypot(re, im) / n;
    }
    // ── the main thread ─────────────────────────────────────────────────────────────────────────────────────────

    static <T> T ui(Callable<T> c) throws Exception {
        FutureTask<T> t = new FutureTask<>(c);
        Emu.ins().runOnMainSync(t);
        try { return t.get(); } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
            throw e;
        }
    }

    /** Asks on the main thread, four times a second. */
    static boolean until(long ms, Callable<Boolean> c) throws Exception {
        long end = SystemClock.uptimeMillis() + ms;
        do {
            if (ui(c)) return true;
            SystemClock.sleep(250);
        } while (SystemClock.uptimeMillis() < end);
        return false;
    }

    static Object get(Object on, String name) throws Exception {
        for (Class<?> c = on.getClass(); c != null; c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) if (f.getName().equals(name)) { f.setAccessible(true); return f.get(on); }
        }
        throw new NoSuchFieldException(name);
    }
}
