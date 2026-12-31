package com.fadcam.looks;

import android.app.ActivityManager;
import android.content.Context;
import android.os.Process;
import android.os.SystemClock;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.FaditorProject;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * STATE walk, an export Android kills before it has begun. On a very slow device the export's own process can take more than ten
 * seconds to load; Android then ends it ("startForegroundService() did not then call startForeground()") before the service has
 * run a line, and Studio took its progress away without a word (cloud run 52926319382).
 *
 * <p>Here the new process is held still from outside, as soon as Android has made it, so Android ends it by its own rule. Studio
 * must say the export stopped and offer another go, and that go must finish the film.</p>
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkExportKilledTest {
    private static final int SIGSTOP = 19;

    @Test public void theDeathIsToldAndRetryMakesTheFilm() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-export-killed")) {
            FaditorProject p = StateWalkMaskHand.film("export killed", 1000);
            h.open(p);
            h.look.step("killed-and-told", () -> {
                endOldOne();
                long before = begun();
                h.letGo();
                h.look.tap(h.a.findViewById(R.id.btn_export));
                View now = h.look.want("Export now", 15_000);
                AtomicInteger held = holdTheNextOne();
                h.press(now);
                long end = SystemClock.uptimeMillis() + 60_000;
                while (held.get() == 0 && SystemClock.uptimeMillis() < end) Look.sleep(50);
                if (held.get() <= 0) throw new AssertionError("NOTHING PROVEN: the export's process was not held");
                h.look.info("held the export's process " + held.get());
                end = SystemClock.uptimeMillis() + 120_000;
                while (pid() == held.get() && SystemClock.uptimeMillis() < end) Look.sleep(250);
                if (pid() == held.get()) throw new AssertionError("NOTHING PROVEN: Android left the held process alone");
                if (begun() != before) throw new AssertionError("NOTHING PROVEN: the service had begun before it was held");
                h.look.info("Android ended it, and the service had not run a line");
                h.look.wantPart("The export stopped before it finished", 90_000);
                h.look.shot("told");
            });
            h.look.step("retry-makes-the-film", () -> {
                h.look.tap(h.look.want(Look.app().getString(R.string.studio_ui_retry), 5_000));
                h.look.waitFor("Export complete", v -> Look.says(v, "Export complete", false), 400_000);
                h.look.shot("complete");
            });
            h.end();
        }
    }

    /** When the service last wrote that it had begun: its first act after coming to the front. */
    @SuppressWarnings("deprecation")
    private static long begun() {
        return Look.app().getSharedPreferences("faditor_export", Context.MODE_MULTI_PROCESS).getLong("running_started_at", 0L);
    }

    /** The export's process, 0 when there is none. */
    private static int pid() {
        ActivityManager am = (ActivityManager) Look.app().getSystemService(Context.ACTIVITY_SERVICE);
        List<ActivityManager.RunningAppProcessInfo> all = am.getRunningAppProcesses();
        if (all != null) for (ActivityManager.RunningAppProcessInfo p : all) {
            if ((Look.app().getPackageName() + ":export").equals(p.processName)) return p.pid;
        }
        return 0;
    }

    /** One left from an earlier export is already loaded: it would answer at once. */
    private static void endOldOne() {
        for (int i = 0; i < 40 && pid() != 0; i++) {
            Process.killProcess(pid());
            Look.sleep(250);
        }
        if (pid() != 0) throw new AssertionError("NOTHING PROVEN: an old export process would not end");
    }

    /** Watches for the next export process and holds it still: its number once held, -1 when none came or it could not be held. */
    private static AtomicInteger holdTheNextOne() {
        AtomicInteger held = new AtomicInteger();
        new Thread(() -> {
            long end = SystemClock.uptimeMillis() + 55_000;
            while (SystemClock.uptimeMillis() < end) {
                int pid = pid();
                if (pid != 0) {
                    Process.sendSignal(pid, SIGSTOP);   // until it takes: a process just made is not ours for its first moment
                    if (still(pid)) { held.set(pid); return; }
                }
                SystemClock.sleep(3);
            }
            held.set(-1);
        }, "hold-the-export").start();
        return held;
    }

    private static boolean still(int pid) {
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/" + pid + "/stat"))) {
            String line = r.readLine();
            return line != null && line.substring(line.lastIndexOf(')') + 1).trim().startsWith("T");
        } catch (Exception gone) {
            return false;
        }
    }
}