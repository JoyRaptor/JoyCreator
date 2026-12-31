package com.fadcam.looks;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;

import androidx.fragment.app.FragmentActivity;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.Constants;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.library.LibraryFragment;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * STATE walk, the Library's small export sign when Android kills an export before it has begun (held still from outside, as in
 * {@link StateWalkExportKilledTest}). The person has left Studio for the Library: the sign must say that the export did not finish,
 * and its tap must lead to where Retry is. A death Studio itself has already told is not told again there.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkExportKilledPillTest {
    private final Look look = new Look("walk-export-killed-pill");
    private FragmentActivity home;
    private Activity studio;

    @Test public void theLibraryTellsIt() throws Exception {
        // FFmpeg's ARM code ends the app on this emulator; Studio measures the film with it as it opens.
        if (!"arm64-v8a".equals(android.os.Build.SUPPORTED_ABIS[0])) com.fadcam.ui.faditor.audio.LoudnessAnalyzer.disabledForTests = true;
        SharedPreferences app = SharedPreferencesManager.getInstance(Look.app()).sharedPreferences;
        SharedPreferences ui = Look.app().getSharedPreferences("faditor_ui", Context.MODE_PRIVATE);
        boolean first = app.getBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, false), done = app.getBoolean(Constants.COMPLETED_ONBOARDING_KEY, false);
        boolean coached = ui.getBoolean("coachmark_item_gestures_shown", false);
        ProjectStorage storage = new ProjectStorage(Look.app());
        FaditorProject p = StateWalkMaskHand.film("export killed, Library", 1000);
        try {
            app.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, true).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, true).commit();
            ui.edit().putBoolean("coachmark_item_gestures_shown", true).commit();
            picker(false);   // the folder question would open Android's own page
            if (!storage.save(p)) throw new AssertionError("the TEST project did not save");
            look.step("told-in-the-library", () -> {
                openHome();
                openStudio(p.getId());
                int held = exportHeld();
                Look.back();   // the export's own screen goes, the export stays
                leaveStudio();
                look.shot("library-while-it-loads");
                untilKilled(held);
                View sign = look.want(words(R.string.livestrip_died_export), 90_000);
                look.shot("library-told");
                look.tap(sign);
                look.wantPart("The export stopped before it finished", 40_000);
                look.want(words(R.string.studio_ui_retry), 5_000);
                look.shot("tapped-retry-is-there");
            });
            look.step("told-in-studio-is-not-told-again", () -> {
                openHome();
                openStudio(p.getId());
                untilKilled(exportHeld());
                look.wantPart("The export stopped before it finished", 90_000);
                look.tap(look.want(words(R.string.studio_ui_close), 5_000));
                Look.sleep(1500);
                leaveStudio();
                Look.sleep(4000);
                look.shot("library-says-nothing");
                View[] sign = {null};
                Look.main(() -> sign[0] = Look.first(v -> Look.says(v, words(R.string.livestrip_died_export), true)
                        || Look.says(v, words(R.string.livestrip_export), true)));
                if (sign[0] != null) throw new AssertionError("the Library tells again what Studio has told");
            });
        } finally {
            Look.main(() -> { if (home != null) home.finishAffinity(); });
            Look.sleep(1500);
            storage.delete(p.getId());
            app.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, first).putBoolean(Constants.COMPLETED_ONBOARDING_KEY, done).commit();
            ui.edit().putBoolean("coachmark_item_gestures_shown", coached).commit();
            picker(true);
        }
        if (look.failures() > 0) throw new AssertionError(look.failures() + " step(s) failed:\n" + look.failedLines());
    }

    private static String words(int id) { return Look.app().getString(id); }

    private void openHome() {
        Look.app().startActivity(new Intent(Look.app(), MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        home = (FragmentActivity) resumed(MainActivity.class, 60_000);
        Look.sleep(4000);
    }

    private void openStudio(String project) {
        Look.main(() -> home.startActivity(new Intent(home, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, project)));
        studio = resumed(FaditorEditorActivity.class, 60_000);
        Look.sleep(6000);
        View[] later = {null};
        Look.main(() -> later[0] = Look.first(v -> Look.says(v, "Not now", true)));
        if (later[0] != null) look.tap(later[0]);
    }

    /** By Studio's own button at the top, then the Library. */
    private void leaveStudio() {
        Look.sleep(800);
        look.tap(studio.findViewById(R.id.btn_close));
        resumed(MainActivity.class, 20_000);
        Look.main(() -> LibraryFragment.open(home, false));
        Look.sleep(2500);
    }

    private static Activity resumed(Class<?> what, long ms) {
        long end = SystemClock.uptimeMillis() + ms;
        while (SystemClock.uptimeMillis() < end) {
            Activity a = Look.resumed();
            if (what.isInstance(a)) return a;
            Look.sleep(250);
        }
        throw new AssertionError(what.getSimpleName() + " did not come to the front");
    }

    private long before;

    /** Export, Export now; the new process is held still as soon as Android has made it. */
    private int exportHeld() {
        StateWalkExportKilledTest.endOldOne();
        before = StateWalkExportKilledTest.begun();
        look.tap(studio.findViewById(R.id.btn_export));
        View now = look.want("Export now", 15_000);
        Look.main(() -> now.requestRectangleOnScreen(new Rect(0, 0, now.getWidth(), now.getHeight()), true));
        Look.sleep(500);
        AtomicInteger held = StateWalkExportKilledTest.holdTheNextOne();
        look.tap(now);
        long end = SystemClock.uptimeMillis() + 60_000;
        while (held.get() == 0 && SystemClock.uptimeMillis() < end) Look.sleep(50);
        if (held.get() <= 0) throw new AssertionError("NOTHING PROVEN: the export's process was not held");
        return held.get();
    }

    private void untilKilled(int held) {
        long end = SystemClock.uptimeMillis() + 120_000;
        while (StateWalkExportKilledTest.pid() == held && SystemClock.uptimeMillis() < end) Look.sleep(250);
        if (StateWalkExportKilledTest.pid() == held) throw new AssertionError("NOTHING PROVEN: Android left the held process alone");
        if (StateWalkExportKilledTest.begun() != before) throw new AssertionError("NOTHING PROVEN: the service had begun before it was held");
        look.info("Android ended it, and the service had not run a line");
    }

    private static void picker(boolean on) {
        for (String p : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) {
            try (ParcelFileDescriptor out = Look.ins().getUiAutomation().executeShellCommand("pm " + (on ? "enable" : "disable-user") + " --user 0 " + p);
                 FileInputStream in = new FileInputStream(out.getFileDescriptor())) {
                byte[] b = new byte[512];
                while (in.read(b) > 0) { /* until the command is done */ }
            } catch (Exception ignored) { }
        }
    }
}
