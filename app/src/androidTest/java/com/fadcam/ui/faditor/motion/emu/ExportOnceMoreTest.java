package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.ActivityManager;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.widget.TextView;

import androidx.lifecycle.Lifecycle;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/**
 * STU-exportretry: when the phone's video encoder stops in the middle of an export, the export is made once more by
 * itself. The encoder is the test's own (the debug door's {@code encoder_fails}): at a given picture it throws the real
 * fault, a video encoder's "encoding failed". The editor is open on the project, its export made small.
 *
 * <p>Nothing here names what only the new code has, so the same file runs on the code before it, where
 * {@link #stoppedOnceIsMadeInTheSecondTry} and {@link #stoppedTwiceIsToldAndCanBeTriedAgain} must fail.</p>
 */
@RunWith(AndroidJUnit4.class)
public class ExportOnceMoreTest {
    private static final String ONCE_MORE = "com.fadcam.EXPORT_ONCE_MORE";
    private static final String STARTED = "com.fadcam.EXPORT_STARTED", PROGRESS = "com.fadcam.EXPORT_PROGRESS";
    private static final String COMPLETED = "com.fadcam.EXPORT_COMPLETED", ERROR = "com.fadcam.EXPORT_ERROR";
    private static final String CANCELLED = "com.fadcam.EXPORT_CANCELLED";
    private static final int FRAMES = 150, STOPS_AT = 40;
    private static final long FILM_MS = 5000L, HEAD_MS = 2000L;

    private final Context app = MotionEmu.ins().getTargetContext();
    private final List<Intent> told = new ArrayList<>();
    private final BroadcastReceiver ear = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            synchronized (told) { told.add(new Intent(i)); }
            if (!PROGRESS.equals(i.getAction())) MotionEmu.log("once-more told " + i.getAction() + " " + i.getStringExtra("error_class"));
        }
    };
    private ActivityScenario<FaditorEditorActivity> sc;
    private FaditorEditorActivity ed;
    private FaditorProject project;
    private final File film = new File(app.getCacheDir(), "motion-emu-oncemore.mp4");

    @Before public void open() throws Exception {
        IntentFilter f = new IntentFilter();
        for (String a : new String[] {ONCE_MORE, STARTED, PROGRESS, COMPLETED, ERROR, CANCELLED}) f.addAction(a);
        androidx.core.content.ContextCompat.registerReceiver(app, ear, f, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        if (!film.isFile()) MotionFootageTransitionTest.film(film, 640, 360, FRAMES);
        project = new FaditorProject("TEST once more");
        project.getTimeline().addClip(new Clip(Uri.fromFile(film), FILM_MS));
        assertTrue("the project saves", new ProjectStorage(app).save(project));
        launch();
        main(() -> { timeline().seekToTimelineMs(HEAD_MS); return null; });
        Thread.sleep(1500);
    }

    @After public void close() throws Exception {
        try {
            com.fadcam.ui.faditor.export.ExportSheetParts.stop(app);
        } catch (RuntimeException ignored) { }
        for (int i = 0; i < 3; i++) {   // the failure dialog is not cancellable
            android.view.accessibility.AccessibilityNodeInfo close = ExportSnapshotFailTest.node("Close");
            if (close == null) break;
            close.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
            Thread.sleep(500);
        }
        app.unregisterReceiver(ear);
        if (sc != null) sc.close();
        Thread.sleep(1500);
    }

    // ── the two cases that are red on the code before ─────────────────

    @Test public void stoppedOnceIsMadeInTheSecondTry() throws Exception {
        String before = saved();
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        waitUntil("the preview lets its players go", 5, () -> !playerThere());
        // The bar and the words: screen and notice say "once more"
        waitUntil("the notice says it", 5, () -> notices().contains("Trying once more"));
        assertEquals("the export screen's title", "Trying once more…", title());
        // An edit meanwhile: kept and saved, and not in this film
        main(() -> {
            project().getTimeline().addClip(new Clip(Uri.fromFile(film), FILM_MS));
            call("saveProjectNow");
            return null;
        });
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        waitUntil("the preview is back", 10, this::playerThere);
        assertTrue("the notice still says it: " + notices(), notices().contains("Trying once more"));
        assertPausedAtHead();
        shot("second-try");
        Intent done = waitFor(COMPLETED, 120);
        assertEquals("one second try", 1, count(ONCE_MORE));
        assertEquals("the export screen is not opened again", 1, count(STARTED));
        assertEquals("nothing failed", 0, count(ERROR));
        File made = new File(String.valueOf(done.getStringExtra("output_path")));
        MotionEmu.log("once-more film " + made + " " + made.length());
        assertTrue("the film is there: " + made, made.length() > 0);
        assertEquals("the project as it was when Export was pressed", FILM_MS, lengthOf(made), 400);
        assertNoHalfFilm(made.getParentFile());
        waitUntil("the edit is saved", 10, () -> new ProjectStorage(app).load(project.getId()).getTimeline().getClipCount() == 2);
        assertFalse("the edit changed the project", before.equals(saved()));
        //noinspection ResultOfMethodCallIgnored
        made.delete();
    }

    @Test public void stoppedTwiceIsToldAndCanBeTriedAgain() throws Exception {
        String before = saved();
        export(STOPS_AT, false);
        Intent failed = waitFor(ERROR, 180);
        Thread.sleep(6000);   // a third try would begin in this time
        assertEquals("exactly one second try", 1, count(ONCE_MORE));
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        String shown = failureWords();
        shot("stopped-twice");
        assertTrue("its own words (got: " + shown + ")", shown.contains("The phone stopped twice while making this film"));
        assertTrue("Retry is offered (got: " + shown + ")", ExportSnapshotFailTest.hasLine(shown, "Retry"));
        assertTrue("the notice has the words: " + notices(), notices().contains("The phone stopped twice"));
        assertEquals("the project is untouched", before, saved());
        assertNoHalfFilm(exportsFolder());
        assertEquals("nothing is left to carry on", 0, jobsOnTheList());
    }

    // ── the folder the person chose ───────────────────────────────────

    /**
     * There the film is written straight into the folder, and a half one is taken out of it on a thread of its own. The
     * encoder stops in both tries, so no film ever arrives: the folder must be as it was, and never hold two half films.
     */
    @Test public void noHalfFilmStaysInTheChosenFolder() throws Exception {
        org.junit.Assume.assumeTrue("SKIPPED: no Joy Creator folder is chosen here",
                com.fadcam.joyfolder.android.JoyFolderHome.isReachable(app));
        java.util.Set<String> before = halfInTheFolder();
        export(STOPS_AT, false);
        int most = 0;
        for (long end = SystemClock.uptimeMillis() + 240_000L; SystemClock.uptimeMillis() < end && count(ERROR) == 0; Thread.sleep(150)) {
            java.util.Set<String> now = halfInTheFolder();
            now.removeAll(before);
            most = Math.max(most, now.size());
        }
        assertEquals("told", 1, count(ERROR));
        assertEquals("one second try", 1, count(ONCE_MORE));
        waitUntil("the folder is as it was", 15, () -> halfInTheFolder().equals(before));
        MotionEmu.log("once-more folder: at most " + most + " half film(s) at once");
        assertEquals("the half film was written in the folder, and the first one was gone before the second", 1, most);
    }

    private java.util.Set<String> halfInTheFolder() throws Exception {
        java.util.Set<String> names = new java.util.TreeSet<>();
        for (com.fadcam.joyfolder.JoyFs.Entry e : com.fadcam.joyfolder.android.JoyFolderHome.open(app).fs.list(com.fadcam.joyfolder.JoyFolder.WRITING)) names.add(e.name);
        return names;
    }

    // ── cancelled ─────────────────────────────────────────────────────

    @Test public void cancelledInTheRestStaysCancelled() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        cancelAndNothingMore();
    }

    @Test public void cancelledInTheSecondTryStaysCancelled() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        cancelAndNothingMore();
    }

    private void cancelAndNothingMore() throws Exception {
        com.fadcam.ui.faditor.export.ExportSheetParts.stop(app);
        waitFor(CANCELLED, 15);
        int then;
        synchronized (told) { then = told.size(); }
        Thread.sleep(8000);
        assertEquals("no film and no failure is told", 0, count(COMPLETED) + count(ERROR));
        synchronized (told) { assertTrue("it does not go on: " + (told.size() - then), told.size() - then <= 1); }
        waitUntil("the preview is back", 5, this::playerThere);
        assertPausedAtHead();
        assertNoHalfFilm(exportsFolder());
        assertEquals("nothing is left to carry on", 0, jobsOnTheList());
    }

    // ── the mark outlives the process ─────────────────────────────────

    @Test public void theExportProcessEndedInTheSecondTryIsNotTriedAThirdTime() throws Exception {
        export(STOPS_AT, false);
        waitFor(ONCE_MORE, 120);
        int first = exportPid();
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0 || count(ERROR) > 0);
        assertEquals("still in the second try", 0, count(ERROR));
        android.os.Process.killProcess(exportPid());
        MotionEmu.log("once-more ended the export's process " + first);
        Intent failed = waitFor(ERROR, 150);   // Android starts it again, it carries on, and the encoder stops
        Thread.sleep(6000);
        assertTrue("another process told it", exportPid() != first);
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        assertEquals("no third try", 1, count(ONCE_MORE));
    }

    // ── coming and going in the rest ──────────────────────────────────

    @Test public void leavingAndComingBackInTheRestDoesNotTakeTheDecoders() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        waitUntil("the preview lets its players go", 5, () -> !playerThere());
        sc.moveToState(Lifecycle.State.CREATED);
        sc.moveToState(Lifecycle.State.RESUMED);
        if (secondTryProgress() == 0) assertFalse("back in the rest: the preview still rests", playerThere());
        // Play says why nothing plays, and a drag is kept
        boolean resting = !playerThere();
        main(() -> { ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick(); return null; });
        Thread.sleep(300);
        if (resting) {
            shot("play-in-the-rest");
            String shown = ExportSnapshotFailTest.screenText();
            assertTrue("the words (got: " + shown + ")", shown.contains("The picture is back in a moment"));
        }
        main(() -> { timeline().seekToTimelineMs(3000L); return null; });
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        waitUntil("the preview is back", 10, this::playerThere);
        Thread.sleep(1500);
        if (resting) assertFalse("it does not play by itself", main(() -> manager().isPlaying()));
        assertEquals("where the drag left it", 3000L, main(() -> timeline().getPlayheadPositionMs()), 120);
        assertEquals("and the picture with it", 3000L, main(() -> manager().getCurrentPosition()), 120);
        waitFor(COMPLETED, 120);
    }

    @Test public void endedWhileTheAppIsInTheBackThePreviewIsThereOnReturn() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        sc.moveToState(Lifecycle.State.CREATED);
        waitFor(COMPLETED, 150);
        assertEquals("no failure", 0, count(ERROR));
        sc.moveToState(Lifecycle.State.RESUMED);
        waitUntil("the preview is there", 10, this::playerThere);
        Thread.sleep(1500);
        assertPausedAtHead();
        // and it plays when asked
        main(() -> { ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick(); return null; });
        waitUntil("it plays", 10, () -> main(() -> manager().isPlaying()));
    }

    @Test public void anEditorOpenedInTheSecondTryShowsIt() throws Exception {
        export(STOPS_AT, true);
        waitFor(STARTED, 60);
        madeSmall();
        waitFor(ONCE_MORE, 90);
        sc.close();
        launch();
        waitUntil("the second try moves on", 60, () -> secondTryProgress() > 0);
        int seen = secondTryProgress();
        waitUntil("one more progress reading", 20, () -> secondTryProgress() > seen || count(COMPLETED) > 0);
        assertEquals("still running, or this shows nothing", 0, count(COMPLETED));
        assertEquals("the export screen is up", View.VISIBLE, (int) main(() -> ((View) field(ed, "exportProgressOverlay")).getVisibility()));
        assertEquals("and says which try", "Trying once more…", title());
        shot("opened-in-second-try");
        waitFor(COMPLETED, 120);
    }

    // ── a long film's parts ───────────────────────────────────────────

    /** Its part has a second try of its own; the whole film does not begin again for it. */
    @Test public void aPartThatAlwaysStopsIsTriedTwiceAndTold() throws Exception {
        threeParts();
        String since = now();
        exportParts("0:9");
        Intent failed = waitFor(ERROR, 180);
        Thread.sleep(6000);
        assertEquals("tries of the part", 2, stopsOfPart(0, since));
        assertEquals("the film does not begin again", 0, count(ONCE_MORE));
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        String shown = failureWords();
        assertTrue("its words (got: " + shown + ")", shown.contains("The phone stopped twice while making this film"));
        assertTrue("Retry is offered (got: " + shown + ")", ExportSnapshotFailTest.hasLine(shown, "Retry"));
    }

    /**
     * The part's own second try is only for a part that stops while other work runs. After one part used it, the parts go
     * one at a time, and with the sound done the last one stops alone, tried once: then the film begins again, its finished
     * parts are kept, and that part has the one try left.
     */
    @Test public void aPartThatStopsAloneHasItsSecondTryInTheFilmsSecondTry() throws Exception {
        threeParts();
        String since = now();
        exportParts("0:1,2:9");
        Intent failed = waitFor(ERROR, 300);
        Thread.sleep(6000);
        assertEquals("the first part", 1, stopsOfPart(0, since));
        assertEquals("the last part: twice is the most", 2, stopsOfPart(2, since));
        assertTrue("the film begins again at most once", count(ONCE_MORE) <= 1);
        MotionEmu.log("once-more parts: the film began again " + count(ONCE_MORE) + " time(s)");
        assertEquals("told once", 1, count(ERROR));
        assertEquals("ExportEncoderGaveUp", failed.getStringExtra("error_class"));
        assertEquals("this case is for the road outside the part's own second try", 1, count(ONCE_MORE));
    }

    private void threeParts() throws Exception {
        sc.close();
        project = new FaditorProject("TEST once more in parts");
        for (int i = 0; i < 3; i++) project.getTimeline().addClip(new Clip(Uri.fromFile(film), FILM_MS));
        assertTrue("the project saves", new ProjectStorage(app).save(project));
        launch();
    }

    private void exportParts(String which) throws Exception {
        synchronized (told) { told.clear(); }
        Intent door = new Intent().setClassName(app, "com.fadcam.ui.faditor.export.ExportDebugActivity")
                .putExtra("project_id", project.getId()).putExtra("keep_awake", false)
                .putExtra("encoder_fails", STOPS_AT).putExtra("encoder_fails_parts", which).putExtra("part_ms", FILM_MS);
        main(() -> { ed.startActivity(door); return null; });
    }

    private static String now() { return new java.text.SimpleDateFormat("MM-dd HH:mm:ss.SSS", java.util.Locale.US).format(new java.util.Date()); }

    /** How many encoders that stop were given to this part, from the app's own log. */
    private static int stopsOfPart(int part, String since) throws Exception {
        Process p = new ProcessBuilder("logcat", "-d", "-v", "time", "-T", since, "-s", "StoppingEncoder").redirectErrorStream(true).start();
        int n = 0;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) if (l.endsWith("a stopping encoder for part " + part)) n++;
        }
        MotionEmu.log("once-more part " + part + " stopped " + n + " time(s)");
        return n;
    }

    // ── what stays as it was ──────────────────────────────────────────

    @Test public void anExportWithoutTheFaultGoesAsBefore() throws Exception {
        export(0, false);
        waitFor(STARTED, 60);
        madeSmall();
        boolean marked = false, away = false;
        for (int i = 0; i < 1200 && count(COMPLETED) + count(ERROR) == 0; i++) {
            marked |= list().contains("once_more");
            away |= !playerThere();
            Thread.sleep(100);
        }
        assertEquals("made", 1, count(COMPLETED));
        assertEquals("no second try", 0, count(ONCE_MORE) + secondTryProgress());
        assertFalse("nothing is written for one", marked);
        assertFalse("the preview never rests", away);
        // Play goes as ever
        main(() -> { ed.findViewById(com.fadcam.R.id.btn_play_pause).performClick(); return null; });
        waitUntil("it plays", 10, () -> main(() -> manager().isPlaying()));
    }

    @Test public void onlyAVideoEncodersFaultIsTriedAgain() throws Exception {
        Method in = Class.forName("com.fadcam.ui.faditor.export.EncoderStopped").getDeclaredMethod("in", Throwable.class);
        in.setAccessible(true);
        Exception real = fault(4002, true, false);
        assertEquals("the real fault", true, in.invoke(null, real));
        assertEquals("a long film's part", true, in.invoke(null, new IllegalStateException("Part 3 of 12: stopped", real)));
        assertEquals("a sound encoder", false, in.invoke(null, fault(4002, false, false)));
        assertEquals("a format the phone cannot encode", false, in.invoke(null, fault(4003, true, false)));
        assertEquals("a decoder", false, in.invoke(null, fault(3002, true, true)));
        assertEquals("anything else", false, in.invoke(null, new java.io.IOException("encoder codec")));
        assertEquals("nothing", false, in.invoke(null, new Object[] {null}));
    }

    private static Exception fault(int code, boolean video, boolean decoder) {
        return androidx.media3.transformer.ExportException.createForCodec(new IllegalStateException("x"), code,
                new androidx.media3.transformer.ExportException.CodecInfo("format", video, decoder, "name"));
    }

    // ── tools ─────────────────────────────────────────────────────────

    private void launch() throws Exception {
        sc = ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, project.getId()));
        AtomicReference<FaditorEditorActivity> got = new AtomicReference<>();
        sc.onActivity(got::set);
        ed = got.get();
        waitUntil("the preview is up", 20, this::playerThere);
        Thread.sleep(1500);
    }

    private void export(int stopsAt, boolean once) throws Exception {
        synchronized (told) { told.clear(); }
        Intent door = new Intent().setClassName(app, "com.fadcam.ui.faditor.export.ExportDebugActivity")
                .putExtra("project_id", project.getId()).putExtra("keep_awake", false)
                .putExtra("encoder_fails", stopsAt).putExtra("encoder_fails_once", once);
        main(() -> { ed.startActivity(door); return null; });
    }

    /** The export screen closed by its arrow: the person goes on working. */
    private void madeSmall() throws Exception {
        Thread.sleep(400);
        main(() -> { call("minimizeExportToBackground"); return null; });
        waitUntil("the preview is there while it exports", 10, this::playerThere);
    }

    private void assertPausedAtHead() throws Exception {
        Thread.sleep(1200);
        assertFalse("paused", main(() -> manager().isPlaying()));
        assertEquals("the playhead has not moved", HEAD_MS, main(() -> timeline().getPlayheadPositionMs()), 120);
        assertEquals("the picture is the playhead's", HEAD_MS, main(() -> manager().getCurrentPosition()), 120);
    }

    /** The words on screen once the failure's window is up. Asked only once, the first reading of a run was empty: Android's window list had just been asked for. */
    private static String failureWords() throws Exception {
        String shown = "";
        for (int i = 0; i < 20 && !shown.contains("Export failed"); i++) {
            if (i > 0) Thread.sleep(1000);
            shown = ExportSnapshotFailTest.screenText();
        }
        return shown;
    }

    private boolean playerThere() throws Exception { return main(() -> manager().activeVideoPlayer() != null); }

    private com.fadcam.ui.faditor.player.FaditorPlayerManager manager() throws Exception {
        return (com.fadcam.ui.faditor.player.FaditorPlayerManager) field(ed, "playerManager");
    }
    private EditorTimelineView timeline() throws Exception { return (EditorTimelineView) field(ed, "editorTimeline"); }
    private FaditorProject project() throws Exception { return (FaditorProject) field(ed, "project"); }
    private String title() throws Exception { return main(() -> ((TextView) field(ed, "exportTitle")).getText().toString()); }

    private static Object field(Object of, String name) throws Exception {
        Field f = FaditorEditorActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    private void call(String name) throws Exception {
        Method m = FaditorEditorActivity.class.getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(ed);
    }

    private static <T> T main(Callable<T> c) throws Exception {
        AtomicReference<T> got = new AtomicReference<>();
        AtomicReference<Exception> bad = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            try { got.set(c.call()); } catch (Exception e) { bad.set(e); }
        });
        if (bad.get() != null) throw bad.get();
        return got.get();
    }

    private int count(String action) {
        int n = 0;
        synchronized (told) { for (Intent i : told) if (action.equals(i.getAction())) n++; }
        return n;
    }

    /** Progress readings above nothing that say they are the second try's. */
    private int secondTryProgress() {
        int n = 0;
        synchronized (told) {
            for (Intent i : told) if (PROGRESS.equals(i.getAction()) && i.getBooleanExtra("once_more", false) && i.getFloatExtra("progress", 0f) > 0f) n++;
        }
        return n;
    }

    private Intent waitFor(String action, int seconds) throws Exception {
        for (long end = SystemClock.uptimeMillis() + seconds * 1000L; SystemClock.uptimeMillis() < end; Thread.sleep(40)) {
            synchronized (told) { for (Intent i : told) if (action.equals(i.getAction())) return i; }
            if ((ONCE_MORE.equals(action) || COMPLETED.equals(action)) && count(ERROR) > 0) break;   // it will not come any more
        }
        StringBuilder all = new StringBuilder();
        synchronized (told) { for (Intent i : told) if (!PROGRESS.equals(i.getAction())) all.append(' ').append(i.getAction()).append('(').append(i.getStringExtra("error_class")).append(')'); }
        throw new AssertionError(action + " was not told; told:" + all);
    }

    private interface Yes { boolean is() throws Exception; }

    private static void waitUntil(String what, int seconds, Yes y) throws Exception {
        for (long end = SystemClock.uptimeMillis() + seconds * 1000L; SystemClock.uptimeMillis() < end; Thread.sleep(40)) if (y.is()) return;
        assertTrue(what, y.is());
    }

    private String notices() {
        StringBuilder sb = new StringBuilder();
        for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            android.os.Bundle x = n.getNotification().extras;
            sb.append(x.getCharSequence("android.title")).append(" | ").append(x.getCharSequence("android.text"))
                    .append(" | ").append(x.getCharSequence("android.bigText")).append('\n');
        }
        return sb.toString();
    }

    private int exportPid() {
        for (ActivityManager.RunningAppProcessInfo p : app.getSystemService(ActivityManager.class).getRunningAppProcesses()) {
            if (p.processName.endsWith(":export")) return p.pid;
        }
        return -1;
    }

    private String list() throws Exception {
        File f = new File(app.getFilesDir(), "faditor/export_carry_on.json");
        try { return f.isFile() ? text(f) : ""; } catch (java.io.IOException renamed) { return ""; }
    }

    private int jobsOnTheList() throws Exception {
        String s = list();
        org.json.JSONArray a = s.isEmpty() ? null : new org.json.JSONObject(s).optJSONArray("jobs");
        return a == null ? 0 : a.length();
    }

    /** The project as the app would write it now from what is saved. */
    private String saved() throws Exception {
        FaditorProject p = new ProjectStorage(app).load(project.getId());
        assertNotNull("the project is there", p);
        org.json.JSONObject o = new org.json.JSONObject(new ProjectStorage(app).toJson(p));
        return String.valueOf(o.opt("timeline"));
    }

    private File exportsFolder() {
        File own = app.getExternalFilesDir(null);
        return own != null ? own : app.getFilesDir();
    }

    private static void assertNoHalfFilm(File dir) {
        List<String> half = new ArrayList<>();
        look(dir, half, 0);
        assertEquals("no half film is left", new ArrayList<String>(), half);
    }

    private static void look(File d, List<String> half, int depth) {
        File[] all = d == null || depth > 5 ? null : d.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) look(f, half, depth + 1);
            else if (f.getName().endsWith(".exporting")) half.add(f.getPath());
        }
    }

    private static long lengthOf(File f) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            return Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        } finally {
            r.release();
        }
    }

    private static String text(File f) throws java.io.IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void shot(String name) throws Exception {
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
        if (b != null) MotionEmu.save(b, new File(MotionEmu.dir("export-once-more"), name + ".png"));
    }
}
