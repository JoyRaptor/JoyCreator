package com.fadcam.joyfolder.studio;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.util.AtomicFile;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.data.VideoIndexRepository;
import com.fadcam.joyfolder.InsideTakes;
import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.LegacyFolderMove;
import com.fadcam.joyfolder.RecordingsMove;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.joyfolder.android.SafJoyFs;
import com.fadcam.model.TrashItem;
import com.fadcam.ui.player.edit.EditStackStore;
import com.fadcam.ui.player.edit.TrailStore;
import com.fadcam.utils.RecordingStoragePaths;
import com.fadcam.utils.TrashManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;

/**
 * FR2-d on the phone: {@link RecordingsMove}'s rules with the real folder, projects, Library and Trash. It starts only when the
 * person asks on the Space page, runs on a thread of its own (a 2 GB film must not hold up the folder's one thread), and is
 * finished by later starts of the app.
 *
 * <p>The log is a file of its own inside the app, where the originals are: an older build put back on top never meets it. What
 * moved is also written in plain words in the folder ({@link #WORDS}).</p>
 */
public final class RecordingsMoveRun {

    private static final String TAG = "RecordingsMove";
    private static final String PREFS = "recordings_move", ASKED = "asked";
    static final String WORDS = JoyFolder.HIDDEN + "/Moved recordings.txt";

    /**
     * Held until the results of the TEST takes have been looked at (orchestrator, 12-23): only takes named "TEST fr2d…" may move, on
     * any phone. Turning this on is the owner's or the orchestrator's step, not a clean-up.
     */
    private static final boolean REAL_TAKES = false;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Object ONE_AT_A_TIME = new Object();
    private static boolean ranThisProcess;
    private static volatile Set<String> hidden;
    private static volatile java.util.Map<String, String> copies;

    /** What is going on, for the Space page; null when nothing is. */
    @Nullable private static volatile String now;
    private static volatile boolean stopAsked;

    /** Debug doors only: the clock runs this far ahead, so a check need not wait a day. */
    public static volatile long aheadForTest;

    /** Debug door only, for one call: takes of any name may move (step 4, the Note 9), and at most so many, the oldest first. */
    public static volatile boolean realForTest;
    public static volatile int mostForTest;

    private RecordingsMoveRun() {}

    // ── what the Space page and the lists ask ───────────────────────────────

    /** The originals whose checked copy in the folder is in use. Not on the main thread. */
    @WorkerThread
    @NonNull
    public static Set<String> hidden(@NonNull Context c) {
        Set<String> h = hidden;
        if (h == null) {
            try {
                h = new RecordingsMove(null, store(c), null).hidden();
            } catch (IOException e) {
                h = Collections.emptySet();
            }
            hidden = h;
        }
        // with the folder away the ones in the app are the ones to show
        return h.isEmpty() || JoyFolderHome.isReachable(c) ? h : Collections.emptySet();
    }

    /**
     * The copies in the folder that are takes now: where each lies in the folder, and where its original lay inside the app.
     * They are shown as takes whatever they are called. Not on the main thread.
     */
    @WorkerThread
    @NonNull
    public static java.util.Map<String, String> copies(@NonNull Context c) {
        java.util.Map<String, String> m = copies;
        if (m == null) {
            try {
                m = new RecordingsMove(null, store(c), null).copies();
            } catch (IOException e) {
                m = Collections.emptyMap();
            }
            copies = m;
        }
        return m;
    }

    /** How it stands. */
    public static final class Status {
        /** Something can be moved, moves, waits for its day or can be put back: worth showing. */
        public boolean live() { return plan != null || waiting > 0 || undoable > 0 || now != null; }

        /** Takes kept only inside the app. */
        int inside;
        long insideBytes;
        /** What can be moved now, and how; null when there is no folder to move to, or nothing. */
        RecordingsMove.Plan plan;
        /** In the folder and in use; their originals wait. When the first of them goes. */
        int waiting;
        long nextAt;
        /** Can still be put back. */
        int undoable;
        /** "name: why" of those that stay inside the app. */
        final List<String> kept = new ArrayList<>();
        /** What the app's Trash holds, when room is what is missing. */
        long trashBytes;
    }

    @WorkerThread
    @NonNull
    public static Status status(@NonNull Context c) {
        Status s = new Status();
        List<File> all = InsideTakes.list(RecordingStoragePaths.getInternalBaseDirs(c));
        Set<String> copied = hidden(c);
        all.removeIf(f -> copied.contains(f.getPath()));
        s.inside = all.size();
        s.insideBytes = InsideTakes.bytes(all);
        try {
            RecordingsMove m = new RecordingsMove(null, store(c), new OnPhone(c, null));
            for (RecordingsMove.Line l : m.lines()) {
                boolean there = new File(l.from).isFile();
                if (l.state.equals("copied")) {
                    s.waiting++;
                    long at = l.at + RecordingsMove.WAIT_MS;
                    if (s.nextAt == 0 || at < s.nextAt) s.nextAt = at;
                }
                if (l.state.equals("copied") || (l.state.equals("trashed") && inTrash(c, new File(l.from)) != null)) s.undoable++;
                if (l.state.equals("kept") && there) s.kept.add(new File(l.from).getName() + ": " + l.note);
            }
            List<File> may = allowed(c, all);
            if (!may.isEmpty() && JoyFolderHome.isReachable(c)) s.plan = m.plan(may);
        } catch (IOException e) {
            FLog.w(TAG, "the log cannot be read: nothing is offered", e);
        }
        for (TrashItem it : TrashManager.loadTrashMetadata(c)) s.trashBytes += it.getSizeBytes();
        return s;
    }

    /** What is going on in a few words, or null. */
    @Nullable
    static String now() {
        return now;
    }

    /**
     * A recording really runs: the saved "in progress" is on and its recorder is in the foreground, as Android demands of one. The
     * saved word alone stays on for good when a recorder dies (the Note 9, 12-23: 15 hours old), and the camera's service also
     * lives while nothing is recorded (emulator run 51457152508); either would stop the move for no reason.
     */
    static boolean recording(@NonNull Context c) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        return (p.isRecordingInProgress() && (inForeground(c, com.fadcam.services.RecordingService.class)
                || inForeground(c, com.fadcam.dualcam.service.DualCameraRecordingService.class)))
                || (p.isScreenRecordingInProgress() && inForeground(c, com.fadcam.fadrec.services.ScreenRecordingService.class));
    }

    private static boolean inForeground(Context c, Class<?> service) {
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        List<android.app.ActivityManager.RunningServiceInfo> all = am == null ? null : am.getRunningServices(Integer.MAX_VALUE);
        if (all != null) for (android.app.ActivityManager.RunningServiceInfo i : all) {
            if (i.foreground && service.getName().equals(i.service.getClassName())) return true;
        }
        return false;
    }

    // ── starting and stopping ───────────────────────────────────────────────

    /** The person asked: copy what fits now, and go on with the rest on later starts. */
    static void move(@NonNull Context c, @NonNull Runnable done) {
        prefs(c).edit().putBoolean(ASKED, true).apply();
        go(c, true, false, done);
    }

    static void putBack(@NonNull Context c, @NonNull Runnable done) {
        prefs(c).edit().putBoolean(ASKED, false).apply();
        go(c, false, true, done);
    }

    /** Stops after what is safe to stop after; what is done stays done, and the rest is not started again by itself. */
    static void stop(@NonNull Context c) {
        stopAsked = true;
        prefs(c).edit().putBoolean(ASKED, false).apply();
    }

    /** Once per run, a while after the app opens: goes on with what was begun. Most phones: one look for a small file. */
    public static void runOnce(@NonNull Context c) {
        synchronized (RecordingsMoveRun.class) {
            if (ranThisProcess) return;
            ranThisProcess = true;
        }
        final Context app = c.getApplicationContext();
        if (!file(app).exists() && !new File(file(app).getPath() + ".new").exists() && !prefs(app).getBoolean(ASKED, false)) return;
        MAIN.postDelayed(() -> go(app, false, false, () -> { }), 15_000);
    }

    private static void go(Context c, boolean again, boolean back, Runnable done) {
        final Context app = c.getApplicationContext();
        Thread t = new Thread(() -> {
            synchronized (ONE_AT_A_TIME) {
                stopAsked = false;
                try {
                    now = "";
                    work(app, again, back);
                } catch (Exception e) {
                    FLog.w(TAG, "stopped; every film is where it was or in both places", e);
                } finally {
                    now = null;
                }
            }
            MAIN.post(done);
        }, "recordings-move");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** One go. Returns what it did, for the log and the debug door; null when there is no folder. */
    @WorkerThread
    @Nullable
    public static RecordingsMove.Result work(@NonNull Context app, boolean again, boolean back) throws Exception {
        JoyFolder jf = JoyFolderHome.io().submit(() -> JoyFolderHome.open(app)).get();
        if (jf == null || JoyFolderHome.fsOf(jf) == null) return null;
        RecordingsMove m = new RecordingsMove(jf, store(app), new OnPhone(app, jf));
        boolean go = again || prefs(app).getBoolean(ASKED, false);
        List<File> takes = go && !back ? allowed(app, InsideTakes.list(RecordingStoragePaths.getInternalBaseDirs(app))) : new ArrayList<>();
        long at = System.currentTimeMillis() + aheadForTest;
        RecordingsMove.Result r;
        try {
            r = back ? m.putBack(at) : m.run(takes, at, again);
        } finally {
            hidden = m.hidden();
            copies = m.copies();
            VideoIndexRepository.getInstance(app).invalidateIndex();
        }
        FLog.i(TAG, (back ? "put back " + r.back : "copied " + r.copied + ", to Trash " + r.trashed) + ", kept " + r.kept
                + ", no room for " + r.left + ", just made " + r.busy + ", waiting " + r.waiting + (r.stopped ? ", stopped" : ""));
        if (go && !r.stopped && r.left + r.busy == 0) prefs(app).edit().putBoolean(ASKED, false).apply();   // all that was asked for
        if (r.copied + r.trashed + r.kept + r.back > 0) words(app, jf, m);
        return r;
    }

    /** What a real run would do, one line per take, for the debug door. Touches nothing. */
    @WorkerThread
    @NonNull
    public static List<String> dryRun(@NonNull Context c) {
        List<String> out = new ArrayList<>();
        List<File> all = InsideTakes.list(RecordingStoragePaths.getInternalBaseDirs(c));
        List<File> may = allowed(c, all);
        for (File f : all) out.add((may.contains(f) ? "would move\t" : "held\t") + f.length() + "\t" + f.lastModified() + "\t" + f.getPath());
        return out;
    }

    private static List<File> allowed(Context c, List<File> takes) {
        List<File> out = new ArrayList<>(takes);
        if (!REAL_TAKES && !realForTest) out.removeIf(f -> !f.getName().startsWith("TEST fr2d"));
        int most = mostForTest;
        if (most > 0) {
            Set<String> done = hidden(c);
            out.removeIf(f -> done.contains(f.getPath()));
            out.sort((a, b) -> Long.compare(a.lastModified(), b.lastModified()));
            if (out.size() > most) out = new ArrayList<>(out.subList(0, most));
        }
        return out;
    }

    // ── the log ─────────────────────────────────────────────────────────────

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "recordings_move/log.txt");
    }

    /** Saved whole and flushed after every change; there is always the old one or the new one. */
    private static LegacyFolderMove.LogStore store(Context c) {
        final AtomicFile f = new AtomicFile(file(c));
        return new LegacyFolderMove.LogStore() {
            @Override public List<String> read() throws IOException {
                try {
                    return new ArrayList<>(Arrays.asList(new String(f.readFully(), StandardCharsets.UTF_8).split("\n")));
                } catch (java.io.FileNotFoundException e) {
                    if (f.getBaseFile().exists()) throw e;      // there is one, and it cannot be opened
                    return new ArrayList<>();
                }
            }

            @Override public void write(List<String> lines) throws IOException {
                File dir = f.getBaseFile().getParentFile();
                if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("no place for the log");
                FileOutputStream out = f.startWrite();
                try {
                    out.write((String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
                } catch (IOException e) {
                    f.failWrite(out);
                    throw e;
                }
                f.finishWrite(out);
                if (!f.getBaseFile().isFile()) throw new IOException("the log was not saved");
            }
        };
    }

    /** The same in plain words, in the folder, for a person looking with a file manager. */
    private static void words(Context app, JoyFolder jf, RecordingsMove m) {
        DateFormat day = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT);
        StringBuilder b = new StringBuilder("Recordings that were kept inside the Joy Creator app, and where they are now.\n\n");
        for (RecordingsMove.Line l : m.lines()) {
            String name = new File(l.from).getName();
            switch (l.state) {
                case "copied":
                    b.append(name).append("\n  is now ").append(l.rel).append(" in this folder. The one inside the app goes to the app's Trash after ")
                            .append(day.format(new Date(l.at + RecordingsMove.WAIT_MS)));
                    break;
                case "trashed":
                    b.append(name).append("\n  is now ").append(l.rel).append(" in this folder. The one inside the app went to the app's Trash on ")
                            .append(day.format(new Date(l.at)));
                    break;
                case "kept":
                    b.append(name).append("\n  stays inside the app: ").append(l.note);
                    break;
                case "back":
                    b.append(name).append("\n  was put back inside the app on ").append(day.format(new Date(l.at)));
                    if (!l.note.isEmpty()) b.append(" (").append(l.note).append(')');
                    break;
                default:
                    continue;
            }
            b.append(".\n  Inside the app: ").append(l.from).append("\n\n");
        }
        try {
            jf.writeAtomic(WORDS, b.toString().getBytes(StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "the plain-words list was not written", e);
        }
    }

    // ── the parts that need Android ─────────────────────────────────────────

    @Nullable
    private static TrashItem inTrash(Context c, File original) {
        String was = Uri.fromFile(original).toString();
        for (TrashItem it : TrashManager.loadTrashMetadata(c)) if (was.equals(it.getOriginalUriString())) return it;
        return null;
    }

    private static final class OnPhone implements RecordingsMove.Phone {
        private final Context app;
        private final JoyFolder jf;

        OnPhone(Context c, JoyFolder jf) {
            this.app = c.getApplicationContext();
            this.jf = jf;
        }

        /** Where a folder file is on the phone's storage, or null when the folder is not on it. */
        private File onDisk(Uri document) {
            String path = document == null ? "" : StudioMirror.usageKey(document.toString());
            return path.startsWith("/") ? new File(path) : null;
        }

        @Override public long free() {
            if (EditStackStore.freeOverride >= -1) return EditStackStore.freeOverride;
            long least = Long.MAX_VALUE;
            Uri tree = JoyFolderHome.treeUri(app);
            for (File f : new File[] { tree == null ? null : onDisk(tree), Environment.getExternalStorageDirectory() }) {
                try {
                    if (f != null) return Math.min(least, new StatFs(f.getPath()).getAvailableBytes());
                } catch (RuntimeException notThere) {
                    // the next one
                }
            }
            return 0;
        }

        @Override public boolean stop() {
            return stopAsked || recording(app) || ShareInbox.openProjectId() != null
                    || com.fadcam.ui.faditor.export.ExportService.isRunning(app) || !JoyFolderHome.isReachable(app);
        }

        private <T> T onFolderThread(Callable<T> job) throws IOException {
            try {
                return JoyFolderHome.io().submit(job).get();
            } catch (ExecutionException e) {
                if (e.getCause() instanceof IOException) throw (IOException) e.getCause();
                throw new IOException(e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException(e);
            }
        }

        private String linkOf(String rel) throws IOException {
            SafJoyFs saf = JoyFolderHome.fsOf(jf);
            Uri u = saf == null ? null : saf.documentUri(rel);
            if (u == null) throw new IOException("no address for " + rel);
            return u.toString();
        }

        @Override public void point(File original, String rel, String before) throws IOException {
            onFolderThread(() -> {
                String was = Uri.fromFile(original).toString(), is = linkOf(rel);
                // Its old name is gone from the folder, so FileRenamed finds no link for it and tells nobody (emulator run 51484749479)
                if (before != null) tell(linkOrPath(before), before, is, rel);
                tell(was, "uri:" + was, is, rel);
                return null;
            });
        }

        @Override public void pointBack(File original, String rel, Set<String> leave) throws IOException {
            onFolderThread(() -> {
                String was = Uri.fromFile(original).toString();
                tell(linkOrPath(rel), rel, was, "uri:" + was, leave);
                return null;
            });
        }

        @Override public List<String> usersOf(String rel) throws IOException {
            return onFolderThread(() -> StudioMirror.projectsNaming(app, linkOrPath(rel)));
        }

        /** The copy's address, also when it is gone: made from the folder's own, as the system does. */
        private String linkOrPath(String rel) throws IOException {
            try {
                return linkOf(rel);
            } catch (IOException gone) {
                File root = onDisk(JoyFolderHome.treeUri(app));
                if (root == null) throw gone;
                return new File(root, rel).getPath();
            }
        }

        /**
         * Everything that remembers {@code from} remembers {@code to}. The keys are the player's and the Library's own names for
         * the two (a folder path, or "uri:" and the link). Projects and edits must follow, or this throws; a remembered play
         * position is not worth stopping for.
         */
        private void tell(String from, String fromKey, String to, String toKey) throws IOException {
            tell(from, fromKey, to, toKey, Collections.emptySet());
        }

        private void tell(String from, String fromKey, String to, String toKey, Set<String> leave) throws IOException {
            StudioMirror.moveLinks(app, from, to, leave);
            if (!EditStackStore.renamedOnFolder(app, jf, fromKey, toKey)) throw new IOException("the edits made in the player did not follow");
            TrailStore.change(app, t -> t.renamed(fromKey, toKey));
            FileRenamed.looks(app, jf, "\0", "\0", from, to);
            if (app.getDatabasePath("digital_forensics.db").exists()) {
                com.fadcam.forensics.data.local.ForensicsDatabase.getInstance(app).mediaAssetDao().moved(from, to);
            }
            VideoIndexRepository.getInstance(app).moved(from, to);
            SharedPreferencesManager p = SharedPreferencesManager.getInstance(app);
            if (p.getOpenedVideoUris().contains(from)) p.addOpenedVideoUri(to);
            long at = p.getSavedPlaybackPositionMsWithFilenameFallback(from, null);
            if (at > 0) p.setSavedPlaybackPositionMs(to, at);
        }

        @Override public boolean named(File original) throws IOException {
            return StudioMirror.namedByAnyProject(app, Uri.fromFile(original).toString());
        }

        @Override public boolean toTrash(File original) {
            return TrashManager.moveToTrash(app, Uri.fromFile(original), original.getName(), false);
        }

        @Override public boolean fromTrash(File original) {
            TrashItem it = inTrash(app, original);
            return it != null && TrashManager.putBack(app, Collections.singletonList(it)).back == 1 && original.isFile();
        }

        @Override public void keepDate(String rel, long modified) {
            try {
                File f = onDisk(Uri.parse(linkOf(rel)));
                if (f == null || !f.setLastModified(modified)) FLog.i(TAG, "Android would not set the date of " + rel);
            } catch (IOException e) {
                FLog.i(TAG, "no date for " + rel);
            }
        }

        @Override public void progress(int done, int of, String name, long bytes, long ofBytes) {
            now = app.getString(com.fadcam.R.string.space_moving, done + 1, of, name, ofBytes <= 0 ? 0 : (int) (bytes * 100 / ofBytes));
        }
    }
}
