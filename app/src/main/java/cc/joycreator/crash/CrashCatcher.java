package cc.joycreator.crash;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.fadcam.BuildConfig;
import com.fadcam.FLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Keeps the last crash or freeze as a scrubbed report in the app's own files ({@code files/crash/pending.txt}), for
 * {@link CrashOffer} to offer on the next launch (CRASH-1). Nothing is sent from here: the report only leaves the
 * phone if the user taps Send and picks where it goes.
 *
 * <ul>
 *   <li><b>Crash</b>: the app's uncaught-exception handler writes the report, then hands the crash on to the one
 *   that was there before (Android's), so the app still closes as it always did.</li>
 *   <li><b>Freeze or native crash</b> (API 30+): Android's own record of how the app last ended
 *   ({@code getHistoricalProcessExitReasons}, the same record {@code ExitDiagnostics} reads); a freeze keeps the main
 *   thread's stack. Before Android 11 there is no such record, so a freeze is not reported there.</li>
 * </ul>
 */
public final class CrashCatcher implements Thread.UncaughtExceptionHandler {

    private static final String TAG = "CrashCatcher";
    private static final String DIR = "crash", PENDING = "pending.txt";
    private static final String PREFS = "crash_offer", KEY_EXITS_SEEN = "exits_seen_at";
    private static final int MAX_TRACE_BYTES = 512 * 1024;

    private final Context app;
    @Nullable private Thread.UncaughtExceptionHandler next;

    private CrashCatcher(@NonNull Context app, @Nullable Thread.UncaughtExceptionHandler next) {
        this.app = app;
        this.next = next;
    }

    /** Once per process, first thing in {@code Application.onCreate}. */
    public static void install(@NonNull Context context) {
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        if (prev instanceof CrashCatcher) return;
        Thread.setDefaultUncaughtExceptionHandler(new CrashCatcher(context.getApplicationContext(), prev));
    }

    @Override
    public void uncaughtException(@NonNull Thread t, @NonNull Throwable e) {
        try {
            record(t, e);
        } catch (Throwable ignored) {
            // the report must never be what stops the crash from closing the app as usual
        }
        if (next != null) {
            next.uncaughtException(t, e);
        } else {
            android.os.Process.killProcess(android.os.Process.myPid());
            System.exit(10);
        }
    }

    private void record(@NonNull Thread t, @NonNull Throwable e) {
        StringWriter w = new StringWriter();
        e.printStackTrace(new PrintWriter(w));
        write(app, CrashReport.compose(CrashReport.CRASH, System.currentTimeMillis(), appLine(), phoneLine(),
                androidLine(), t.getName(), w.toString()));
    }

    /** Test seam: what runs after the report is written (in the app: Android's own handler, which closes the app). */
    @VisibleForTesting
    @Nullable
    public Thread.UncaughtExceptionHandler swapNext(@Nullable Thread.UncaughtExceptionHandler n) {
        Thread.UncaughtExceptionHandler was = next;
        next = n;
        return was;
    }

    /**
     * Android's record of how the app last ended: a freeze (ANR) or a native crash newer than the last one looked at
     * becomes the pending report. The first launch only notes the time, so old history is never offered.
     */
    public static void lookForFreeze(@NonNull Context context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;
        try {
            SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            long seen = p.getLong(KEY_EXITS_SEEN, 0L);
            if (seen == 0L) {
                p.edit().putLong(KEY_EXITS_SEEN, System.currentTimeMillis()).apply();
                return;
            }
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return;
            List<ApplicationExitInfo> infos = am.getHistoricalProcessExitReasons(context.getPackageName(), 0, 5);
            if (infos == null) return;
            long newest = seen;
            ApplicationExitInfo pick = null;
            for (ApplicationExitInfo info : infos) {
                if (info.getTimestamp() <= seen) continue;
                newest = Math.max(newest, info.getTimestamp());
                int r = info.getReason();
                if ((r == ApplicationExitInfo.REASON_ANR || r == ApplicationExitInfo.REASON_CRASH_NATIVE)
                        && (pick == null || info.getTimestamp() > pick.getTimestamp())) pick = info;
            }
            if (newest > seen) p.edit().putLong(KEY_EXITS_SEEN, newest).apply();
            if (pick == null) return;
            boolean freeze = pick.getReason() == ApplicationExitInfo.REASON_ANR;
            String stack;
            if (freeze) {
                String main = CrashReport.mainThreadOf(readTrace(pick));
                stack = (main.isEmpty() ? "(Android kept no stack for this freeze)" : main);
            } else {
                // a native crash's record is a binary tombstone on newer Android: keep Android's one-line description
                stack = "Android said: " + pick.getDescription();
            }
            write(context, CrashReport.compose(freeze ? CrashReport.FREEZE : CrashReport.NATIVE, pick.getTimestamp(),
                    appLine(), phoneLine(), androidLine(), "main", stack));
        } catch (Throwable t) {
            FLog.w(TAG, "exit history unavailable: " + t);
        }
    }

    @NonNull
    private static String readTrace(@NonNull ApplicationExitInfo info) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return "";
        try (InputStream in = info.getTraceInputStream()) {
            if (in == null) return "";
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) > 0 && out.size() < MAX_TRACE_BYTES) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "";
        }
    }

    @NonNull static String appLine() {
        return BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ") " + BuildConfig.FLAVOR + " " + BuildConfig.BUILD_TYPE;
    }

    @NonNull static String phoneLine() { return Build.MANUFACTURER + " " + Build.MODEL; }

    @NonNull static String androidLine() { return Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"; }

    private static File file(@NonNull Context c) { return new File(new File(c.getFilesDir(), DIR), PENDING); }

    /** The newest report replaces an older one not yet answered (one offer at a time). */
    static void write(@NonNull Context c, @NonNull String report) {
        File f = file(c);
        File dir = f.getParentFile();
        if (dir != null && !dir.exists() && !dir.mkdirs()) return;
        File tmp = new File(dir, PENDING + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(report.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        } catch (Throwable t) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(f);
    }

    /** The report waiting for the user's answer, or null. */
    @Nullable
    public static String pending(@NonNull Context c) {
        File f = file(c);
        if (!f.isFile()) return null;
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            String s = new String(out.toByteArray(), StandardCharsets.UTF_8);
            return s.trim().isEmpty() ? null : s;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Answered (sent or not): the report is gone from the phone. */
    public static void clear(@NonNull Context c) {
        //noinspection ResultOfMethodCallIgnored
        file(c).delete();
    }
}
