package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.shell;
import static org.junit.Assume.assumeTrue;

import android.content.Intent;
import android.os.Build;
import android.os.Environment;

import com.fadcam.fadrec.services.ScreenRecordingService;
import com.fadcam.vislab.overlay.VisOverlayService;

import org.junit.Before;
import org.junit.Rule;
import org.junit.rules.TestWatcher;
import org.junit.runner.Description;

import java.io.File;

/** One contract test: a clean, freshly started widget over a plain grey "other app", and a picture when something is lost. */
abstract class HoverCase {
    HoverRig rig;

    @Rule public final TestWatcher picture = new TestWatcher() {
        @Override protected void failed(Throwable e, Description d) {
            try { if (rig != null) rig.shot("LOST_" + d.getMethodName()); } catch (Throwable ignored) { }
        }

        @Override protected void finished(Description d) { if (rig != null) putAway(); }
    };

    @Before public void fresh() {
        // It deletes the screen drawings to start clean: a cloud emulator only, never somebody's phone.
        assumeTrue("SKIPPED: emulators only", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
        rig = new HoverRig();
        String pkg = rig.app.getPackageName();
        shell("appops set " + pkg + " SYSTEM_ALERT_WINDOW allow");
        shell("appops set " + pkg + " PROJECT_MEDIA allow");
        shell("appops set " + pkg + " MANAGE_EXTERNAL_STORAGE allow");
        for (String p : new String[]{"CAMERA", "RECORD_AUDIO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"}) {
            shell("pm grant " + pkg + " android.permission." + p);
        }
        // The bare emulator's launcher can stop answering while it boots; its error box then covers everything and eats every touch.
        shell("settings put global hide_error_dialogs 1");
        shell("am force-stop com.google.android.apps.nexuslauncher");
        shell("cmd statusbar collapse");
        shell("input keyevent 3");
        HoverRig.until("overlay windows are allowed on this emulator", 8000, () -> OverlayLauncher.canDraw(rig.app));
        putAway();
        wipe();
        rig.fan = fan();
        com.fadcam.fadrec.ui.fan.FanLook.prefs(rig.app).edit().putBoolean(com.fadcam.fadrec.ui.fan.FanLook.FAN, rig.fan).commit();
        rig.layFloor();
        before();
        rig.start();
    }

    /** Settings a test needs before the widget starts. */
    void before() { }

    /** The classic menu, or the fan: both answer the whole contract. */
    boolean fan() { return false; }

    private void putAway() {
        rig.app.stopService(new Intent(rig.app, VisOverlayService.class));
        rig.app.stopService(new Intent(rig.app, FloatingWebcamService.class));
        rig.app.stopService(new Intent(rig.app, ScreenRecordingService.class));
        OverlayLauncher.stop(rig.app);
        rig.liftFloor();
        HoverRig.sleep(700);
    }

    static File drawings() {
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "Joy Creator/Screen drawings");
    }

    private void wipe() {
        for (String p : new String[]{"fadrec_prefs", "fadrec_ui", "FadRecProjects", "floating_webcam_prefs", "vislab_overlay"}) {
            rig.app.getSharedPreferences(p, 0).edit().clear().commit();
        }
        // A light look in a low box: the emulator has no graphics chip, and the heavy city look at full size once ended it.
        rig.app.getSharedPreferences("vislab_overlay", 0).edit().putString("look", "neon-bars")
                .putInt("w", Math.round(rig.w * 0.9f)).putInt("h", Math.round(rig.h * 0.16f)).commit();
        delete(drawings());
        delete(new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "FadRec"));
    }

    static void delete(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File x : in) delete(x);
        f.delete();
    }
}
