package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.byId;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static com.fadcam.fadrec.ui.HoverRig.tap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.os.SystemClock;
import android.util.Log;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.media.FileLine;
import com.fadcam.media.FragmentFileWriter;
import com.fadcam.media.RecorderSays;
import com.fadcam.ui.livestrip.LiveJobs;
import com.fadcam.ui.livestrip.LiveStrip;

import org.junit.After;
import org.junit.Before;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** CAP-savedtoosoon: what {@link SavedTooSoonTest} and {@link SavedTooSoonScreenTest} share: it hears each time the strip begins to say "saved". */
abstract class SavedTooSoonCase extends LeftAndBackCase {
    private static final int SOON = 1, IN_TIME = 0;
    /** Each time the strip began to say it: whether a film was still being written then. */
    final List<Integer> said = Collections.synchronizedList(new java.util.ArrayList<>());
    private volatile boolean stands;
    long stopped;

    private final LiveJobs.Listener hears = () -> {
        LiveJobs.Job j = LiveStrip.JOBS.lead(SystemClock.elapsedRealtime());
        boolean now = j != null && j.kind == LiveJobs.Kind.RECORDING && j.state == LiveJobs.State.DONE;
        if (now && !stands) {
            said.add(FileLine.allWritten() ? IN_TIME : SOON);
            Log.i(TAG, "SAID SAVED | " + (stopped == 0 ? "before any Stop" : (SystemClock.elapsedRealtime() - stopped) + " ms after Stop") + " | all written " + FileLine.allWritten());
        }
        stands = now;
    };

    @Before public void listen() { LiveStrip.JOBS.addListener(hears); }

    @After public void listenNoMore() {
        LiveStrip.JOBS.removeListener(hears);
        FragmentFileWriter.fullAfterForTest = -1;
    }

    private volatile boolean over;

    /** The storage stands still, and once the take is over (say {@link #fullNow}) it takes nothing more. */
    void fullOnceStopped(FileLine line) { standsStill(line, 1); }

    /** The storage stands still until {@link #fullNow} or {@link #goesOn}; {@code full}: so many bytes it takes after that, below 0 all. */
    void standsStill(FileLine line, long full) {
        org.junit.Assert.assertNotNull("the film's own file line", line);
        over = false;
        line.then(() -> {
            long end = SystemClock.elapsedRealtime() + 150_000;
            while (!over && SystemClock.elapsedRealtime() < end) SystemClock.sleep(20);
            FragmentFileWriter.fullAfterForTest = full;
        });
        RecorderSays.saidForTest.clear();
    }

    void fullNow() { over = true; }

    void goesOn() { over = true; }

    /** Stop was pressed. Nothing is written for 45 s, and then everything: the film is there, called saved once, and no other word is said. */
    void stoodStill(String how) {
        while (SystemClock.elapsedRealtime() - stopped < 38_000) sleep(200);
        assertTrue("the storage did not stand still", !FileLine.allWritten());
        Log.i(TAG, "STUCK | " + how + " | 38 s after Stop | files " + fresh() + " | said " + said + " " + RecorderSays.saidForTest);
        com.fadcam.services.EmptyTake.onAppStart(rig.app);      // another part of the app starts: the film is not taken for a lost one
        while (SystemClock.elapsedRealtime() - stopped < 45_000) sleep(200);
        goesOn();
        written(40_000);
        sleep(2000);
        Log.i(TAG, "STUCK | " + how + " | written | files " + fresh() + " | said " + said + " " + RecorderSays.saidForTest);
        assertEquals(how + ": the film is there", 1, fresh().size());
        once(how);
        for (int id : RecorderSays.saidForTest) {
            assertTrue(how + ": told " + rig.app.getResources().getResourceEntryName(id), id != R.string.record_stopped_nothing_kept
                    && id != R.string.record_stopped_write_problem && id != R.string.record_maybe_saved && id != R.string.record_lost
                    && id != R.string.record_lost_long && id != R.string.record_cut_short);
        }
        assertEquals("and told again at the next start", "", nextStart());
    }

    /** Films go into a folder that the person chose, until its address is taken away again. */
    androidx.documentfile.provider.DocumentFile chosenFolder() throws Exception {
        shell("mkdir -p /sdcard/JoyTest");
        java.lang.reflect.Method choose = Class.forName("cc.joycreator.avatar.emu.AvatarSendToStudioTest")
                .getDeclaredMethod("chooseFolder", android.content.Context.class, File.class, StringBuilder.class);
        choose.setAccessible(true);
        File out = new File(rig.app.getFilesDir(), "avatar-emu/folder");
        out.mkdirs();
        picker(true);           // the walk switches it off
        choose.invoke(null, rig.app, out, new StringBuilder());
        picker(false);
        android.net.Uri tree = com.fadcam.joyfolder.android.JoyFolderHome.treeUri(rig.app);
        prefs.setCustomStorageUri(String.valueOf(tree));
        return androidx.documentfile.provider.DocumentFile.fromTreeUri(rig.app, tree);
    }

    /** Opened from the folder as any player does, and played to its end. */
    private void played(android.net.Uri film) throws Exception {
        java.util.concurrent.CountDownLatch end = new java.util.concurrent.CountDownLatch(1);
        int[] broke = {0};
        android.media.MediaPlayer p = new android.media.MediaPlayer();
        try {
            p.setDataSource(rig.app, film);
            p.setOnErrorListener((m, what, more) -> {
                broke[0] = what;
                end.countDown();
                return true;
            });
            p.setOnCompletionListener(m -> end.countDown());
            p.prepare();
            p.start();
            boolean over = end.await(90, java.util.concurrent.TimeUnit.SECONDS);
            Log.i(TAG, "STUCK | a chosen folder | played " + p.getDuration() + " ms, to its end " + over + ", error " + broke[0]);
            assertTrue("it does not play to its end, error " + broke[0], over && broke[0] == 0);
        } finally {
            p.release();
        }
    }

    /** As {@link #stoodStill}, for a film in the chosen folder. */
    void stoodStillIn(androidx.documentfile.provider.DocumentFile root, List<android.net.Uri> there, int clock) throws Exception {
        while (SystemClock.elapsedRealtime() - stopped < 45_000) sleep(200);
        assertTrue("the storage did not stand still", !FileLine.allWritten());
        goesOn();
        written(40_000);
        sleep(4000);
        List<android.net.Uri> made = PressWaitsTest.films(root);
        made.removeAll(there);
        Log.i(TAG, "STUCK | a chosen folder | files " + made + " | said " + said + " " + RecorderSays.saidForTest);
        assertEquals("one new film in the folder", 1, made.size());
        try (android.os.ParcelFileDescriptor in = rig.app.getContentResolver().openFileDescriptor(made.get(0), "r")) {
            Log.i(TAG, "STUCK | a chosen folder | " + in.getStatSize() + " bytes");
            whole("stuck in a chosen folder", null, in.getFileDescriptor(), clock);
        }
        played(made.get(0));
        once("a chosen folder");
    }

    /** From now on this one file takes nothing more, as on a card that broke; every other file does. */
    static void breaks(FragmentFileWriter file) throws Exception {
        org.junit.Assert.assertNotNull("the older film's own writer", file);
        Field target = FragmentFileWriter.class.getDeclaredField("target");
        target.setAccessible(true);
        target.set(file, new FragmentFileWriter.Target() {
            @Override public void write(byte[] data) throws java.io.IOException { throw new java.io.IOException("broken, for a test"); }
            @Override public void flush() { }
            @Override public void truncate(long size) { }
        });
    }

    /** The older film's write fails while the next take films: the take that runs goes on, in the same file, and hears nothing of it. */
    void failsNow(String how, FragmentFileWriter older, java.util.concurrent.Callable<Boolean> films) throws Exception {
        java.util.Set<File> was = new java.util.HashSet<>(fresh());
        assertEquals(how + ": the next take's file", 1, was.size());
        RecorderSays.saidForTest.clear();
        int at = clock();
        breaks(older);
        goesOn();
        until("the older film's write fails", 20_000, older::hasFailed);
        long failed = SystemClock.elapsedRealtime();
        until(how + ": the person is told that nothing of the older film is kept", 8000, () -> RecorderSays.saidForTest.contains(R.string.record_stopped_nothing_kept));
        long after = SystemClock.elapsedRealtime() - failed;
        sleep(Math.max(0, 8000 - after));
        boolean runs = films.call();
        int now = clock();
        StringBuilder told = new StringBuilder();
        for (int id : RecorderSays.saidForTest) told.append(' ').append(rig.app.getResources().getResourceEntryName(id));
        Log.i(TAG, "OLDER FAILS | " + how + " | the next take films " + runs + ", clock " + at + " then " + now + " | files " + was + " then " + fresh() + " | told" + told + ", " + after + " ms after the failure");
        assertTrue(how + ": the take that runs was stopped", runs);
        assertEquals(how + ": the take that runs began another file", was, new java.util.HashSet<>(fresh()));
        assertEquals(how + ": what the person is told, once", " record_stopped_nothing_kept", told.toString());
    }

    /** Some of the film is on the card, so that it is kept. */
    void somethingWritten() { until("a piece of the film is on the card", 60_000, () -> !fresh().isEmpty() && only().length() > 5000); }

    /** Nothing of the film got in: that is said, once, and no file and no "saved" is left. */
    void nothingKept() { nothingKept(1); }

    /** @param films so many were lost, and each of them is told */
    void nothingKept(int films) {
        sleep(4000);
        int none = Collections.frequency(RecorderSays.saidForTest, R.string.record_stopped_nothing_kept);
        int shorter = Collections.frequency(RecorderSays.saidForTest, R.string.record_stopped_write_problem);
        boolean card = says(word(R.string.library_recording_saved)) != null;
        Log.i(TAG, "NOTHING KEPT | told that nothing is kept " + none + ", that it is shorter " + shorter + " | saved " + said + " | the card " + card + " | files " + fresh());
        rig.shot(shot("nothing_kept"));
        mine.addAll(fresh());
        assertEquals("called saved", "[]", said.toString());
        assertTrue("the card says it is saved", !card);
        assertEquals("told that nothing is kept, told that it is shorter, files", films + " 0 0", none + " " + shorter + " " + fresh().size());
        assertEquals("and told again at the next start", "", nextStart());
    }

    /** The app is started again, by all it can know (the notes of a take are its process's, and that one is made to be gone): what does it say then? */
    String nextStart() {
        for (String note : new String[]{"open_take", "late_take"}) {
            android.content.SharedPreferences n = rig.app.getSharedPreferences(note, 0);
            Log.i(TAG, "NEXT START | " + note + " " + n.getAll());
            if (n.contains("pid")) n.edit().putInt("pid", 999_999).commit();
        }
        RecorderSays.saidForTest.clear();
        com.fadcam.services.EmptyTake.onAppStart(rig.app);
        sleep(3000);
        StringBuilder out = new StringBuilder();
        for (int id : RecorderSays.saidForTest) out.append(out.length() == 0 ? "" : " ").append(rig.app.getResources().getResourceEntryName(id));
        Log.i(TAG, "NEXT START | says [" + out + "]");
        return out.toString();
    }

    void shortened() {
        sleep(4000);
        int told = Collections.frequency(RecorderSays.saidForTest, R.string.record_stopped_write_problem);
        boolean card = says(word(R.string.library_recording_saved)) != null;
        Log.i(TAG, "SHORTENED | told " + told + " | saved " + said + " | the card " + card + " | files " + fresh());
        rig.shot(shot("shortened"));
        assertEquals("called saved", "[]", said.toString());
        assertTrue("the card says it is saved", !card);
        assertEquals("told that it is shorter", 1, told);
        assertEquals("and told again at the next start", "", nextStart());
    }

    int stop(int slow) throws Exception {
        said.clear();
        stopped = SystemClock.elapsedRealtime();
        return end(slow);
    }

    void written(long ms) {
        until("all is written", ms, FileLine::allWritten);
        Log.i(TAG, "ALL WRITTEN | " + (SystemClock.elapsedRealtime() - stopped) + " ms after Stop | said so far " + said);
    }

    void once(String how) {
        long end = SystemClock.elapsedRealtime() + 8000;
        while (said.isEmpty() && SystemClock.elapsedRealtime() < end) sleep(100);
        sleep(2000);
        assertEquals(how + ": called saved (1 = while it was still being written, 0 = when it was)", "[0]", said.toString());
    }

    File mineToo() {
        File f = only();
        before.add(f);
        mine.add(f);
        return f;
    }

    void next() {
        covered();
        sleep(700);
        tap(byId(R.id.capture_record));
        until("the next take films", 40_000, () -> prefs.isRecordingInProgress() && !fresh().isEmpty());
    }

    void toScreen() {
        Log.i(TAG, "SKIPPED: Android's question before a take of the screen: it is allowed beforehand, a script never answers it");
        shell("appops set " + rig.app.getPackageName() + " PROJECT_MEDIA allow");
        walkIn();
        mode(R.string.capture_ui_mode_screen_hint);
    }

    void screen() {
        prefs.setScreenRecordingAudioSource(Constants.AUDIO_SOURCE_MIC);
        prefs.setScreenRecordingMuted(false);
        toScreen();
        hit(R.id.capture_record);
        until("filming", 30_000, () -> prefs.isScreenRecordingInProgress() && clock() >= 5);
    }

    static Object work(Class<?> service) throws Exception {
        Object thread = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
        for (Object s : ((Map<?, ?>) field(thread, "mServices")).values()) if (service.isInstance(s)) return field(s, "work");
        throw new AssertionError("no " + service.getSimpleName());
    }

    /** Each recorder keeps it somewhere else. */
    static FileLine line(Object in, int deep) throws Exception { return find(FileLine.class, in, deep); }

    static <T> T find(Class<T> what, Object in, int deep) throws Exception {
        if (what.isInstance(in)) return what.cast(in);
        if (in == null || deep == 0) return null;
        for (Class<?> c = in.getClass(); c != null && (c.getName().startsWith("com.fadcam") || c.getName().startsWith("cc.joycreator")); c = c.getSuperclass()) {
            for (Field f : c.getDeclaredFields()) {
                if (f.getType().isPrimitive() || Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                T found = find(what, f.get(in), deep - 1);
                if (found != null) return found;
            }
        }
        return null;
    }
}
