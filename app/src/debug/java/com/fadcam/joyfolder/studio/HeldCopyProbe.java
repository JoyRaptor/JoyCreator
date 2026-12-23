package com.fadcam.joyfolder.studio;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.Placement;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.player.edit.EditStackStore;
import com.fadcam.utils.RecordingStoragePaths;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * DEBUG BUILDS ONLY. No main-thread call may wait for a copy into the Joy Creator folder (12-22: on the owner's phone one
 * copy took 5 to 73 seconds, and Undo waited for it). Holds a copy open for as long as it takes, exactly as a real one holds
 * things (the folder's one thread, StudioMirror's lock, a big file half written), and meanwhile calls, on the main thread, each
 * thing the screens ask for. One line per call and one verdict in the log under "HeldCopyProbe". Makes one project
 * "TEST held copy" and deletes it; the two files it holds never finish, so none is left in the folder.
 * adb shell am broadcast -n com.fadcam.beta/com.fadcam.joyfolder.studio.HeldCopyProbe
 *
 * <p>With {@code -e watch 60} it holds nothing: for that many seconds it says how long the main thread was not answering
 * (a pause of 300 ms or more, each with its length), for a check that presses buttons during a real copy.</p>
 */
public class HeldCopyProbe extends BroadcastReceiver {

    private static final String TAG = "HeldCopyProbe";
    /** The copy lets go after this long, so a call that does wait shows as a long time and not as a dead app. */
    private static final long HOLD_MS = 8000;
    private static final long ALLOWED_MS = 700;

    private interface Ask { void run() throws Exception; }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final CountDownLatch letGo = new CountDownLatch(1);
    private final List<String> slow = new ArrayList<>();
    /** How long each call takes on this phone with nothing in its way: only what is longer than that was waiting. */
    private final java.util.Map<String, Long> alone = new java.util.HashMap<>();
    private int asked;

    /** Part way through a big file for as long as the copy is held; then it breaks off, so the half-written file is removed. */
    private final class Stuck extends InputStream {
        final CountDownLatch reached;
        boolean given;
        Stuck(CountDownLatch reached) { this.reached = reached; }
        @Override public int read() { return -1; }
        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (!given) { given = true; return Math.min(len, 4096); }
            reached.countDown();
            hold();
            throw new IOException("the probe's copy stops here");
        }
    }

    private void hold() {
        try { letGo.await(HOLD_MS, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        if (intent.hasExtra("watch")) { watch(Integer.parseInt(intent.getStringExtra("watch"))); return; }
        new Thread(() -> {
            JoyFolder jf = JoyFolderHome.open(app);
            if (jf == null) { Log.i(TAG, "NO FOLDER: choose a Joy Creator folder first; nothing judged"); return; }
            // everything once with nothing held: what is slow by itself is not taken for waiting
            ProjectStorage storage = new ProjectStorage(app);
            FaditorProject first = new FaditorProject("TEST held copy one");
            storage.save(first);
            CountDownLatch measured = new CountDownLatch(1);
            for (Object[] a : asks(app, jf, storage, first)) main.post(() -> {
                long t0 = SystemClock.elapsedRealtime();
                try { ((Ask) a[1]).run(); } catch (Exception ignored) { }
                alone.put((String) a[0], SystemClock.elapsedRealtime() - t0);
            });
            main.post(measured::countDown);
            try { measured.await(); JoyFolderHome.io().submit(() -> { }).get(); } catch (Exception e) { return; }
            FaditorProject p = new FaditorProject("TEST held copy");
            storage.save(p);
            storage.load(p.getId());
            CountDownLatch held = new CountDownLatch(3);
            JoyFolderHome.io().execute(() -> {
                synchronized (StudioMirror.class) { held.countDown(); hold(); }
            });
            new Thread(() -> {
                try { jf.addFile("", "TEST held copy.mp4", new Stuck(held), "probe"); } catch (IOException expected) { Log.i(TAG, "copy: " + expected.getMessage()); }
            }, "held-add").start();
            new Thread(() -> {
                try { jf.writeAtomicFrom("TEST held copy.joybrush", new Stuck(held)); } catch (IOException expected) { Log.i(TAG, "write: " + expected.getMessage()); }
            }, "held-write").start();
            try {
                if (!held.await(6, TimeUnit.SECONDS)) { Log.i(TAG, "FAIL the copy could not be held open"); letGo.countDown(); return; }
            } catch (InterruptedException e) { return; }
            Log.i(TAG, "a copy is held open");
            for (Object[] a : asks(app, jf, storage, p)) main.post(() -> ask((String) a[0], (Ask) a[1]));
            main.post(() -> {
                boolean stillHeld = letGo.getCount() > 0;
                letGo.countDown();
                Log.i(TAG, slow.isEmpty() && stillHeld ? "PASS " + asked + " calls on the main thread, none waited for the copy"
                        : "FAIL waited for the copy: " + slow);
            });
        }, "held-copy-probe").start();
    }

    private void watch(int seconds) {
        final long end = SystemClock.uptimeMillis() + seconds * 1000L;
        final long[] at = {SystemClock.uptimeMillis(), 0};
        Log.i(TAG, "watching the main thread for " + seconds + " s");
        main.postDelayed(new Runnable() {
            @Override public void run() {
                long now = SystemClock.uptimeMillis(), pause = now - at[0] - 50;
                at[0] = now;
                at[1] = Math.max(at[1], pause);
                if (pause >= 300) Log.i(TAG, "PAUSE " + pause + " ms");
                if (now < end) main.postDelayed(this, 50); else Log.i(TAG, "WATCHED longest " + at[1] + " ms");
            }
        }, 50);
    }

    private void ask(String what, Ask a) {
        long t0 = SystemClock.elapsedRealtime();
        String err = "";
        try { a.run(); } catch (Exception e) { err = " (" + e + ")"; }
        long ms = SystemClock.elapsedRealtime() - t0;
        asked++;
        Long before = alone.get(what);
        boolean waited = ms - (before == null ? 0 : before) > ALLOWED_MS;
        if (waited) slow.add(what + " " + ms + " ms");
        Log.i(TAG, (waited ? "WAITED " : "ok ") + what + ": " + ms + " ms, " + before + " ms with no copy" + err);
    }

    private static Object[] of(String what, Ask a) { return new Object[]{what, a}; }

    private static List<Object[]> asks(Context app, JoyFolder jf, ProjectStorage storage, FaditorProject p) {
        final String id = p.getId();
        final String gallery = "content://media/external/video/media/1";
        final String tree = SharedPreferencesManager.getInstance(app).getCustomStorageUri();
        final String[] writing = new String[1];
        List<Object[]> all = new ArrayList<>();
        // Undo, Redo, opening
        // Not here, because only worker threads ask them (every caller read 12-22): usedByAnyProject, folderPathOf(s).
        all.add(of("Undo: was anything moved", () -> StudioMirror.anyMoved(app)));
        all.add(of("Undo: where a file went", () -> StudioMirror.movedTo(app, gallery)));
        all.add(of("noting a move", () -> StudioMirror.rememberMoved(app, Collections.emptyMap())));
        all.add(of("open a project", () -> storage.load(id)));
        // saving, leaving
        all.add(of("save now", () -> storage.save(p)));
        all.add(of("save in the background", () -> storage.saveAsync(p)));
        all.add(of("leave Studio: wait for the save", storage::flushPendingWrites));
        all.add(of("after a save", () -> StudioMirror.onProjectSaved(app, id)));
        all.add(of("copies owed", () -> StudioMirror.catchUpOwed(app)));
        // lists and cards
        all.add(of("the project list", storage::listProjects));
        all.add(of("files outside", () -> { StudioMirror.outside(app, id); StudioMirror.isOutside(app, gallery); }));
        all.add(of("a file's name and size", () -> { StudioMirror.nameOf(app, gallery); StudioMirror.sizeOf(app, gallery); }));
        all.add(of("Library: edited mark", () -> EditStackStore.warm(app, () -> { })));
        all.add(of("Library: next edited mark", () -> { EditStackStore.loaded(); EditStackStore.peekEdited("x"); EditStackStore.warm(app, () -> { }); }));
        all.add(of("the folder", () -> { JoyFolderHome.isReachable(app); JoyFolderHome.open(app); }));
        all.add(of("the folder's index", () -> { jf.index.items(); jf.index.get("x"); }));
        // Recently deleted
        all.add(of("Recently deleted", () -> JoyTrashBridge.items(app)));
        all.add(of("Recently deleted: tidy", () -> jf.emptyOlderThan(System.currentTimeMillis(), Long.MAX_VALUE)));
        // recording and export
        all.add(of("a recording's name", () -> RecordingStoragePaths.recordingName(app, tree, RecordingStoragePaths.JoyKind.CAMERA, 0, ".mp4")));
        all.add(of("a recording's place", () -> RecordingStoragePaths.getSafCameraSourceDir(app, tree, RecordingStoragePaths.CameraSource.BACK, false)));
        all.add(of("an export's place", () -> jf.prepareDir(Placement.What.EXPORT, null, null, null)));
        all.add(of("start an export", () -> writing[0] = jf.beginWrite("TEST held copy export.mp4", System.currentTimeMillis())));
        all.add(of("cancel an export", () -> jf.dropWrite(writing[0])));
        all.add(of("save the folder's lists", () -> { jf.saveRoles(); jf.saveIndex(); }));
        // delete
        all.add(of("delete a project", () -> storage.delete(id)));
        return all;
    }
}
