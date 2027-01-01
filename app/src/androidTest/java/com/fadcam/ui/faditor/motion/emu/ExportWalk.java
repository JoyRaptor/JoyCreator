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
import android.widget.TextView;

import androidx.test.core.app.ActivityScenario;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.timeline.EditorTimelineView;

import org.junit.After;
import org.junit.Before;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** The editor open on a TEST project, and an export of it: what the ExportOnceMore tests and {@link ExportBackTest} share. */
abstract class ExportWalk {
    static final String ONCE_MORE = "com.fadcam.EXPORT_ONCE_MORE";
    static final String STARTED = "com.fadcam.EXPORT_STARTED", PROGRESS = "com.fadcam.EXPORT_PROGRESS";
    static final String COMPLETED = "com.fadcam.EXPORT_COMPLETED", ERROR = "com.fadcam.EXPORT_ERROR";
    static final String CANCELLED = "com.fadcam.EXPORT_CANCELLED";
    static final int FRAMES = 150, STOPS_AT = 40;
    static final long FILM_MS = 5000L, HEAD_MS = 2000L;

    final Context app = MotionEmu.ins().getTargetContext();
    final List<Intent> told = new ArrayList<>();
    final BroadcastReceiver ear = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            synchronized (told) { told.add(new Intent(i)); }
            if (!PROGRESS.equals(i.getAction())) MotionEmu.log("once-more told " + i.getAction() + " " + i.getStringExtra("error_class"));
        }
    };
    ActivityScenario<FaditorEditorActivity> sc;
    FaditorEditorActivity ed;
    FaditorProject project;
    final File film = new File(app.getCacheDir(), "motion-emu-oncemore.mp4");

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
        if (count(ERROR) > 0) failureWords();   // its window is up: left open, Joybot's figure in it never rests and sc.close() waits for ever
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

    // ── tools ─────────────────────────────────────────────────────────

    void launch() throws Exception {
        sc = ActivityScenario.launch(new Intent(app, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, project.getId()));
        AtomicReference<FaditorEditorActivity> got = new AtomicReference<>();
        sc.onActivity(got::set);
        ed = got.get();
        waitUntil("the preview is up", 20, this::playerThere);
        Thread.sleep(1500);
    }

    void export(int stopsAt, boolean once) throws Exception {
        synchronized (told) { told.clear(); }
        Intent door = new Intent().setClassName(app, "com.fadcam.ui.faditor.export.ExportDebugActivity")
                .putExtra("project_id", project.getId()).putExtra("keep_awake", false)
                .putExtra("encoder_fails", stopsAt).putExtra("encoder_fails_once", once);
        main(() -> { ed.startActivity(door); return null; });
    }

    /** The export screen closed by its arrow: the person goes on working. */
    void madeSmall() throws Exception {
        Thread.sleep(400);
        main(() -> { call("minimizeExportToBackground"); return null; });
        waitUntil("the preview is there while it exports", 10, this::playerThere);
    }

    void assertPausedAtHead() throws Exception {
        Thread.sleep(1200);
        assertFalse("paused", main(() -> manager().isPlaying()));
        assertEquals("the playhead has not moved", HEAD_MS, main(() -> timeline().getPlayheadPositionMs()), 120);
        assertEquals("the picture is the playhead's", HEAD_MS, main(() -> manager().getCurrentPosition()), 120);
    }

    /** The words on screen once the failure's window is up. Asked only once, the first reading of a run was empty: Android's window list had just been asked for. */
    static String failureWords() throws Exception {
        String shown = "";
        for (int i = 0; i < 20 && !shown.contains("Export failed"); i++) {
            if (i > 0) Thread.sleep(1000);
            shown = ExportSnapshotFailTest.screenText();
        }
        return shown;
    }

    boolean playerThere() throws Exception { return main(() -> manager().activeVideoPlayer() != null); }

    com.fadcam.ui.faditor.player.FaditorPlayerManager manager() throws Exception {
        return (com.fadcam.ui.faditor.player.FaditorPlayerManager) field(ed, "playerManager");
    }
    EditorTimelineView timeline() throws Exception { return (EditorTimelineView) field(ed, "editorTimeline"); }
    FaditorProject project() throws Exception { return (FaditorProject) field(ed, "project"); }
    String title() throws Exception { return main(() -> ((TextView) field(ed, "exportTitle")).getText().toString()); }

    static Object field(Object of, String name) throws Exception {
        Field f = FaditorEditorActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(of);
    }

    void call(String name) throws Exception {
        Method m = FaditorEditorActivity.class.getDeclaredMethod(name);
        m.setAccessible(true);
        m.invoke(ed);
    }

    static <T> T main(Callable<T> c) throws Exception {
        AtomicReference<T> got = new AtomicReference<>();
        AtomicReference<Exception> bad = new AtomicReference<>();
        MotionEmu.ins().runOnMainSync(() -> {
            try { got.set(c.call()); } catch (Exception e) { bad.set(e); }
        });
        if (bad.get() != null) throw bad.get();
        return got.get();
    }

    int count(String action) {
        int n = 0;
        synchronized (told) { for (Intent i : told) if (action.equals(i.getAction())) n++; }
        return n;
    }

    /** Progress readings above nothing that say they are the second try's. */
    int secondTryProgress() {
        int n = 0;
        synchronized (told) {
            for (Intent i : told) if (PROGRESS.equals(i.getAction()) && i.getBooleanExtra("once_more", false) && i.getFloatExtra("progress", 0f) > 0f) n++;
        }
        return n;
    }

    Intent waitFor(String action, int seconds) throws Exception {
        for (long end = SystemClock.uptimeMillis() + seconds * 1000L; SystemClock.uptimeMillis() < end; Thread.sleep(40)) {
            synchronized (told) { for (Intent i : told) if (action.equals(i.getAction())) return i; }
            if ((ONCE_MORE.equals(action) || COMPLETED.equals(action)) && count(ERROR) > 0) break;   // it will not come any more
        }
        StringBuilder all = new StringBuilder();
        synchronized (told) { for (Intent i : told) if (!PROGRESS.equals(i.getAction())) all.append(' ').append(i.getAction()).append('(').append(i.getStringExtra("error_class")).append(')'); }
        throw new AssertionError(action + " was not told; told:" + all);
    }

    interface Yes { boolean is() throws Exception; }

    static void waitUntil(String what, int seconds, Yes y) throws Exception {
        for (long end = SystemClock.uptimeMillis() + seconds * 1000L; SystemClock.uptimeMillis() < end; Thread.sleep(40)) if (y.is()) return;
        assertTrue(what, y.is());
    }

    String notices() {
        StringBuilder sb = new StringBuilder();
        for (StatusBarNotification n : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            android.os.Bundle x = n.getNotification().extras;
            sb.append(x.getCharSequence("android.title")).append(" | ").append(x.getCharSequence("android.text"))
                    .append(" | ").append(x.getCharSequence("android.bigText")).append('\n');
        }
        return sb.toString();
    }

    int exportPid() {
        for (ActivityManager.RunningAppProcessInfo p : app.getSystemService(ActivityManager.class).getRunningAppProcesses()) {
            if (p.processName.endsWith(":export")) return p.pid;
        }
        return -1;
    }

    String list() throws Exception {
        File f = new File(app.getFilesDir(), "faditor/export_carry_on.json");
        try { return f.isFile() ? text(f) : ""; } catch (java.io.IOException renamed) { return ""; }
    }

    int jobsOnTheList() throws Exception {
        String s = list();
        org.json.JSONArray a = s.isEmpty() ? null : new org.json.JSONObject(s).optJSONArray("jobs");
        return a == null ? 0 : a.length();
    }

    /** The project as the app would write it now from what is saved. */
    String saved() throws Exception {
        FaditorProject p = new ProjectStorage(app).load(project.getId());
        assertNotNull("the project is there", p);
        org.json.JSONObject o = new org.json.JSONObject(new ProjectStorage(app).toJson(p));
        return String.valueOf(o.opt("timeline"));
    }

    File exportsFolder() {
        File own = app.getExternalFilesDir(null);
        return own != null ? own : app.getFilesDir();
    }

    static void assertNoHalfFilm(File dir) {
        List<String> half = new ArrayList<>();
        look(dir, half, 0);
        assertEquals("no half film is left", new ArrayList<String>(), half);
    }

    static void look(File d, List<String> half, int depth) {
        File[] all = d == null || depth > 5 ? null : d.listFiles();
        if (all == null) return;
        for (File f : all) {
            if (f.isDirectory()) look(f, half, depth + 1);
            else if (f.getName().endsWith(".exporting")) half.add(f.getPath());
        }
    }

    static long lengthOf(File f) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            return Long.parseLong(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
        } finally {
            r.release();
        }
    }

    static String text(File f) throws java.io.IOException {
        try (FileInputStream in = new FileInputStream(f)) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static void shot(String name) throws Exception {
        Bitmap b = MotionEmu.ins().getUiAutomation().takeScreenshot();
        if (b != null) MotionEmu.save(b, new File(MotionEmu.dir("export-once-more"), name + ".png"));
    }
}
