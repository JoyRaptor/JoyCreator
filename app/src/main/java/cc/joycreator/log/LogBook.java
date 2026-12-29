package cc.joycreator.log;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import com.fadcam.BuildConfig;
import com.fadcam.SharedPreferencesManager;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * The debug log a person can switch on and send: a file, written only while the switch is on, cleaned of what is private
 * ({@link Scrub}) and never longer than {@link #MOST_LINES} lines.
 *
 * <p>No caller ever waits for it: a line is put in a queue, and one thread in the background cleans and writes, and goes away
 * when there is nothing to do. Whatever goes wrong there (a full phone, a folder that cannot be written) stops the log, not
 * the app.</p>
 */
public final class LogBook {

    static final int MOST_LINES = 5000, MOST_LETTERS = 2_000_000, MOST_BYTES = 4_000_000;
    private static final int SPARE = 1000, WAITING = 5000, UNSURE = 400, SOON_MS = 250, STARTS = 3;
    private static final String TAG = "LogBook", COPY = "log-clean-";

    private enum Now { OFF, UNSURE, ON }

    private static final class Entry {
        final LogLine.Kind kind;
        final String tag, message;
        final Throwable thrown;
        final long when = System.currentTimeMillis();

        Entry(LogLine.Kind kind, String tag, String message, Throwable thrown) {
            this.kind = kind;
            this.tag = tag;
            this.message = message;
            this.thrown = thrown;
        }
    }

    private static final ArrayDeque<Entry> waiting = new ArrayDeque<>();     // its lock guards the three below
    private static volatile Now now = Now.OFF;
    private static boolean coming;
    private static int dropped;

    static volatile Context app;      // these two also for LogBookTest
    static volatile boolean started;
    private static final ScheduledThreadPoolExecutor worker = worker();

    // the worker's own
    private static Uri place;
    private static int lines, letters;
    private static boolean opened, listRead, haveList;
    private static final Set<String> tried = new HashSet<>();         // since the app started

    private LogBook() { }

    private static ScheduledThreadPoolExecutor worker() {
        ScheduledThreadPoolExecutor w = new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(() -> {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                r.run();
            }, "JoyLog");
            t.setDaemon(true);
            return t;
        });
        w.setKeepAliveTime(5, TimeUnit.SECONDS);
        w.allowCoreThreadTimeOut(true);
        return w;
    }

    /** As the app starts, in its main process: whether the log is on is looked up in the background. */
    public static void start(Context c) {
        if (started) return;
        started = true;
        try {
            Context a = c.getApplicationContext() == null ? c : c.getApplicationContext();
            app = a;
            now = Now.UNSURE;                 // what is said until then is held, and kept or let go
            run(0, () -> {
                boolean main = mainProcess(a), on = main && SharedPreferencesManager.getInstance(a).isDebugLoggingEnabled();
                synchronized (waiting) {
                    if (now == Now.UNSURE) turn(on);
                }
                tried.clear();
                if (main) cleanOld(false);            // what is said meanwhile waits in the queue
            });
        } catch (Throwable t) {
            now = Now.OFF;
            Log.w(TAG, "the log did not start", t);
        }
    }

    /** The person's switch. */
    public static void on(boolean on) {
        synchronized (waiting) {
            turn(on);
        }
    }

    private static void turn(boolean on) {
        if (now == (on ? Now.ON : Now.OFF)) return;
        if (!on) {
            boolean was = now == Now.ON;
            now = Now.OFF;
            if (was) run(0, LogBook::write);        // what was said while it was on
            else waiting.clear();
            return;
        }
        now = Now.ON;
        waiting.addFirst(new Entry(LogLine.Kind.NOTE, "Debug", null, null));
        soon();
    }

    /** Something said, to be written soon if the log is on. */
    public static void add(LogLine.Kind kind, String tag, String message, Throwable thrown) {
        if (now == Now.OFF) return;
        synchronized (waiting) {
            if (now == Now.OFF) return;
            if (waiting.size() >= (now == Now.ON ? WAITING : UNSURE)) {
                waiting.pollFirst();
                dropped++;
            }
            waiting.add(new Entry(kind, tag, message, thrown));
            if (now == Now.ON) soon();
        }
    }

    private static void soon() {
        if (coming) return;
        coming = true;
        run(SOON_MS, LogBook::write);
    }

    private static void run(int delay, Runnable what) {
        try {
            worker.schedule(() -> {
                try {
                    what.run();
                } catch (Throwable t) {
                    stop(t);
                }
            }, delay, TimeUnit.MILLISECONDS);
        } catch (Throwable t) {
            stop(t);
        }
    }

    /** Until the app starts again, or the person turns the switch. */
    private static void stop(Throwable why) {
        synchronized (waiting) {
            now = Now.OFF;
            waiting.clear();
            coming = false;
        }
        place = null;
        opened = false;
        Log.w(TAG, "the log stopped", why);
    }

    private static void write() {
        List<Entry> all;
        int lost;
        synchronized (waiting) {
            if (now == Now.UNSURE) return;              // not known yet whether they may be written
            all = new ArrayList<>(waiting);
            waiting.clear();
            coming = false;
            lost = dropped;
            dropped = 0;
        }
        if (all.isEmpty()) return;
        readList();
        StringBuilder html = new StringBuilder();
        for (Entry e : all) html.append(html(e));
        if (lost > 0) html.append(LogLine.of(LogLine.Kind.WARN, System.currentTimeMillis(), "Debug", "Dropped " + lost + " lines: too many at once"));
        String some = html.toString();
        try {
            put(some);
        } catch (Exception gone) {               // taken away or no longer ours: once more, in a new one
            place = null;
            opened = false;
            try {
                put(some);
            } catch (Exception e) {
                stop(e);
            }
        }
    }

    private static String html(Entry e) {
        if (e.kind == LogLine.Kind.NOTE && e.message == null) {
            return LogLine.of(e.kind, e.when, e.tag, "Debug logging enabled. App=" + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE
                    + "), Device=" + Build.MANUFACTURER + " " + Build.MODEL + ", Android=" + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        }
        String words = Scrub.message(e.tag, e.message);
        if (e.thrown != null) words += "\n" + Scrub.trace(Log.getStackTraceString(e.thrown));
        return LogLine.of(e.kind, e.when, e.tag, words);
    }

    private static void put(String html) throws Exception {
        open(true);
        LogFile.write(app, place, html, true);
        lines += LogLine.count(html);
        letters += html.length();
        if (lines > MOST_LINES + SPARE || letters > MOST_LETTERS) shorten(LogFile.read(app, place));
    }

    private static void shorten(String html) throws Exception {
        String kept = LogLine.CLEAN + "\n" + LogLine.last(html, MOST_LINES, MOST_LETTERS * 3 / 4);
        LogFile.write(app, place, kept, false);
        lines = LogLine.count(kept);
        letters = kept.length();
    }

    /** Finds the log, or makes it. Only a file known to be clean is ever added to, shown or shared. */
    private static void open(boolean make) throws Exception {
        if (opened) return;
        cleanOld(!make);
        place = null;
        String had = "";
        for (Uri u : LogFile.own(app, LogFile.LOG)) {
            if (!done().contains(u.toString())) continue;
            try {
                had = LogFile.end(app, u, MOST_BYTES);
                if (!had.startsWith(LogLine.CLEAN) || OldLog.in(had)) {       // an older version was put back for a while, and wrote in it
                    done(u, false);
                    clean(u);
                    had = LogFile.read(app, u);
                }
                place = u;
                break;
            } catch (Exception e) {
                done(u, false);
            }
        }
        if (place == null) {
            if (!make) return;
            Uri made = LogFile.make(app);
            for (Uri u : LogFile.own(app, LogFile.LOG)) {
                if (LogFile.isFile(made) && u.toString().equals(made.toString())) throw new IOException("an old log that cannot be cleaned lies in its place");
            }
            had = LogLine.CLEAN + "\n";
            try {
                LogFile.write(app, made, had, false);
                done(made, true);
            } catch (Exception e) {
                LogFile.delete(app, made);           // the empty one just made
                throw e;
            }
            place = made;
        }
        lines = LogLine.count(had);
        letters = had.length();
        opened = true;
        if (lines > MOST_LINES + SPARE || letters > MOST_LETTERS) shorten(had);
    }

    // ---- logs older versions wrote, with places and names in them

    /**
     * Each of this app's own old logs, once. One that cannot be cleaned (a full phone) stays as it is and is not shown or shared. It has
     * its turn at the next starts, {@link #STARTS} in all, and after that only when the person opens the log's page.
     */
    private static void cleanOld(boolean asked) {
        for (Uri u : old()) {
            if (!asked && !tried.add(u.toString())) continue;
            SharedPreferences kept = kept();
            String times = "tried " + u;
            int n = kept.getInt(times, 0);
            if (!asked && n >= STARTS) continue;
            try {
                if (!asked) kept.edit().putInt(times, n + 1).commit();        // before it: a try that ends the app counts too
                clean(u);
                kept.edit().remove(times).commit();
            } catch (Throwable t) {
                Log.w(TAG, "an old log is not clean yet", t);
            }
        }
        if (!old().isEmpty()) return;
        File[] left = app.getNoBackupFilesDir().listFiles((dir, name) -> name.startsWith(COPY));       // of a log deleted by hand
        if (left != null) for (File f : left) f.delete();
    }

    private static List<Uri> old() {
        List<Uri> out = LogFile.own(app, LogFile.LOG);
        out.addAll(LogFile.own(app, LogFile.FIRST));
        Set<String> done = done();
        out.removeIf(u -> done.contains(u.toString()));
        return out;
    }

    /**
     * First the whole clean text is put down inside the app, then it takes the place of the old one, and only when it stands there to the
     * last letter is the file marked as clean. Whenever this is cut short, the next time begins from what is whole.
     */
    private static void clean(Uri u) throws Exception {
        File copy = copy(u);
        if (!copy.isFile()) {
            readList();
            if (!haveList) throw new IOException("without the list every word would be lost");
            String own = OldLog.cleaned(LogFile.end(app, u, MOST_BYTES), MOST_LINES);
            LogFile.keep(copy, LogLine.CLEAN + "\n" + LogLine.last(own, MOST_LINES, MOST_LETTERS * 3 / 4));
        }
        String whole = LogFile.read(app, Uri.fromFile(copy));
        LogFile.write(app, u, whole, false);
        if (!whole.equals(LogFile.read(app, u))) throw new IOException("it is not all there");
        done(u, true);
        copy.delete();
    }

    private static File copy(Uri u) { return new File(app.getNoBackupFilesDir(), COPY + Integer.toHexString(u.toString().hashCode()) + ".html"); }

    /** The files known to be clean from the first letter to the last. */
    private static Set<String> done() { return kept().getStringSet("clean", Collections.emptySet()); }

    private static SharedPreferences kept() { return app.getSharedPreferences("debug_log", Context.MODE_PRIVATE); }

    private static void done(Uri u, boolean clean) throws IOException {
        Set<String> all = new HashSet<>(done());
        if (clean ? all.add(u.toString()) : all.remove(u.toString())) {
            if (!kept().edit().putStringSet("clean", all).commit()) throw new IOException("the mark is not kept");
        }
    }

    private static void readList() {
        if (listRead) return;
        listRead = true;
        List<String> all = new ArrayList<>(16384);
        try (BufferedReader in = new BufferedReader(new InputStreamReader(app.getAssets().open("log/lines.txt"), StandardCharsets.UTF_8))) {
            for (String w; (w = in.readLine()) != null; ) all.add(w);
            haveList = true;
        } catch (Exception e) {
            Log.w(TAG, "no list of the lines the app can write: the log shows no words", e);
        }
        Scrub.lines(all);
    }

    // ---- for the page that shows it; these wait for the file, so never on the main thread

    /** All that is in the log, "" when there is none. Makes no file. */
    public static String read(Context c) {
        return ask(c, "", () -> {
            open(false);
            return place == null ? "" : LogFile.read(app, place);
        });
    }

    /** The log's address, or null when there is none. */
    public static Uri find(Context c) {
        return ask(c, null, () -> {
            open(false);
            return place;
        });
    }

    /** Whether a log of an older version is there that could not be cleaned, and so is not shared. */
    public static boolean oldLeft(Context c) { return ask(c, false, () -> !old().isEmpty()); }

    /** Every log of this app's own that is there, clean or not: its address, and where a person finds it. */
    public static Map<String, String> all(Context c) {
        return ask(c, Collections.<String, String>emptyMap(), () -> {
            Map<String, String> out = new LinkedHashMap<>();
            for (String name : new String[]{LogFile.LOG, LogFile.FIRST}) LogFile.places(app, name).forEach((u, at) -> out.put(u.toString(), at));
            return out;
        });
    }

    /** Deletes those of {@link #all} the person was shown and said yes to, and nothing else. False when one of them is still there. */
    public static boolean delete(Context c, Set<String> which) {
        return ask(c, false, () -> {
            synchronized (waiting) {
                waiting.clear();
            }
            place = null;
            opened = false;
            List<Uri> own = LogFile.own(app, LogFile.LOG);
            own.addAll(LogFile.own(app, LogFile.FIRST));
            boolean all = !which.isEmpty();
            for (Uri u : own) {
                if (which.contains(u.toString())) all &= delete(u);
            }
            return all;
        });
    }

    private static boolean delete(Uri u) {
        try {
            if (!LogFile.delete(app, u)) return false;
        } catch (RuntimeException refused) {
            return false;
        }
        copy(u).delete();
        try {
            done(u, false);
        } catch (IOException full) { /* the mark of a file that is gone does no harm: a new one is begun clean */ }
        return true;
    }

    private static <T> T ask(Context c, T none, java.util.concurrent.Callable<T> what) {
        if (app == null) app = c.getApplicationContext();
        try {
            return worker.submit(() -> {
                try {
                    return what.call();
                } catch (Exception gone) {
                    place = null;
                    opened = false;
                    return none;
                }
            }).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            Log.w(TAG, "the log did not answer", e);
            return none;
        }
    }

    /** Films are made in a process of their own, and two writers would spoil one file. */
    private static boolean mainProcess(Context c) {
        String name = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) name = Application.getProcessName();
        else {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            List<ActivityManager.RunningAppProcessInfo> all = am == null ? null : am.getRunningAppProcesses();
            if (all != null) for (ActivityManager.RunningAppProcessInfo p : all) if (p.pid == Process.myPid()) name = p.processName;
        }
        return name == null || name.equals(c.getPackageName());
    }
}