package com.fadcam.fadrec.ui;

import static com.fadcam.fadrec.ui.HoverRig.main;
import static com.fadcam.fadrec.ui.HoverRig.shell;
import static com.fadcam.fadrec.ui.HoverRig.sleep;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Notification;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** CAP-leaveclose: a take asked for from outside waits until the last film is closed. It can be taken back, and a phone gone dark since films nobody. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public final class PressWaitsTest extends LeftAndBackCase {
    /** While a press from outside waits, the notification has a Stop: it takes the press back, and the film before it is whole. */
    @Test public void j_stopOnTheNotificationWhileAPressWaits() throws Exception {
        waits("Stop on the notification", false, null, () -> { }, () -> {
            shade("press_waits_stop");
            Notification.Action stop = stopButton();
            if (stop == null) return "the notification has no Stop while a press waits";
            try {
                stop.actionIntent.send();
            } catch (android.app.PendingIntent.CanceledException e) {
                return "Stop did nothing: " + e;
            }
            sleep(700);
            return stopButton() != null ? "the notification still has a Stop after it" : !notice().equals(saving()) ? "the film before it is no longer called being saved: " + notice() : null;
        });
    }

    /** The phone was open at the press and is locked when the film is closed: nobody is filmed by surprise, and it is told. */
    @Test public void k_lockedWhileAPressWaits() throws Exception {
        waits("locked while it waits", false, "record_next_dark", () -> { }, () -> {
            shell("input keyevent 223");
            return null;
        });
    }

    /** A phone that lies there dark when Remote asks for a take films all the same. */
    @Test public void l_darkBeforeThePress() throws Exception {
        waits("dark before the press", true, null, () -> shell("input keyevent 223"), () -> null);
    }

    /** Locked and opened again before the film is closed: the press counts. */
    @Test public void m_lockedAndBackWhileAPressWaits() throws Exception {
        waits("locked and back", true, null, () -> { }, () -> {
            shell("input keyevent 223");
            sleep(1000);
            wakeUp();
            return null;
        });
    }

    /** The screen goes dark by itself while it waits: nobody can tell that from a phone that was locked. */
    @Test public void n_darkByItselfWhileAPressWaits() throws Exception {
        String was = shell("settings get system screen_off_timeout").trim(), plugged = shell("settings get global stay_on_while_plugged_in").trim();
        android.os.PowerManager power = rig.app.getSystemService(android.os.PowerManager.class);
        try {
            waits("dark by itself", false, "record_next_dark", 4500, 13_500, () -> {
                shell("settings put global stay_on_while_plugged_in 0");
                shell("settings put system screen_off_timeout 5000");
            }, () -> {
                long end = SystemClock.elapsedRealtime() + 7500;
                while (power.isInteractive()) {
                    if (SystemClock.elapsedRealtime() > end) return "the screen did not go dark by itself in time";
                    sleep(50);
                }
                return null;
            });
        } finally {
            shell("settings put system screen_off_timeout " + (was.matches("\\d+") ? was : "60000"));
            if (plugged.matches("\\d+")) shell("settings put global stay_on_while_plugged_in " + plugged);
        }
    }

    /** Asked for and stopped by another phone, through its own door. */
    @Test public void o_theOtherPhonesStop() throws Exception {
        cc.joycreator.fleet.PhoneCamera[] it = new cc.joycreator.fleet.PhoneCamera[1];
        press = () -> main(() -> {
            it[0] = new cc.joycreator.fleet.PhoneCamera(rig.app, new android.view.TextureView(rig.app), (cc.joycreator.fleet.PhoneCamera.Listener) java.lang.reflect.Proxy.newProxyInstance(
                    getClass().getClassLoader(), new Class<?>[]{cc.joycreator.fleet.PhoneCamera.Listener.class}, (p, m, a) -> null));
            return it[0].start();
        });
        waits("the other phone's Stop", false, null, () -> { }, () -> {
            main(() -> {
                it[0].stop();
                return null;
            });
            return null;
        });
    }

    /** Asked for and stopped by Remote's page. */
    @Test public void p_remotesStop() throws Exception {
        java.lang.reflect.Constructor<?> make = Class.forName("cc.joycreator.remote.RemoteControls").getDeclaredConstructor(android.content.Context.class);
        make.setAccessible(true);
        Object remote = make.newInstance(rig.app);
        java.lang.reflect.Method record = remote.getClass().getDeclaredMethod("record", String.class);
        record.setAccessible(true);
        press = () -> record(record, remote, "start");
        waits("Remote's Stop", false, null, () -> { }, () -> {
            String said = record(record, remote, "stop");
            return "stop".equals(said) ? null : "Remote answered a Stop with: " + said;
        });
    }

    /** A film in a folder of the person's still closes, and Stop comes again from every side: its file and the wake lock stay as they are until it is closed. */
    @Test public void q_moreStopsWhileAFilmInAChosenFolderCloses() throws Exception {
        shell("mkdir -p /sdcard/JoyTest");
        java.lang.reflect.Method choose = Class.forName("cc.joycreator.avatar.emu.AvatarSendToStudioTest")
                .getDeclaredMethod("chooseFolder", android.content.Context.class, java.io.File.class, StringBuilder.class);
        choose.setAccessible(true);
        java.io.File out = new java.io.File(rig.app.getFilesDir(), "avatar-emu/folder");
        out.mkdirs();
        picker(true);           // the walk switches it off
        choose.invoke(null, rig.app, out, new StringBuilder());
        picker(false);
        android.net.Uri tree = com.fadcam.joyfolder.android.JoyFolderHome.treeUri(rig.app);
        prefs.setCustomStorageUri(String.valueOf(tree));
        androidx.documentfile.provider.DocumentFile root = androidx.documentfile.provider.DocumentFile.fromTreeUri(rig.app, tree);
        java.util.List<android.net.Uri> there = films(root);
        java.lang.reflect.Constructor<?> make = Class.forName("cc.joycreator.remote.RemoteControls").getDeclaredConstructor(android.content.Context.class);
        make.setAccessible(true);
        Object remote = make.newInstance(rig.app);
        java.lang.reflect.Method record = remote.getClass().getDeclaredMethod("record", String.class);
        record.setAccessible(true);
        try {
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
            begin();
            Object work = work();
            android.os.PowerManager.WakeLock awake = (android.os.PowerManager.WakeLock) field(work, "recordingWakeLock");
            android.os.ParcelFileDescriptor file = (android.os.ParcelFileDescriptor) field(work, "safRecordingPfd");
            org.junit.Assert.assertNotNull("the film is not in the chosen folder", file);
            boolean held = awake != null && awake.isHeld();
            int clock = end(12_000);
            long stopped = SystemClock.elapsedRealtime();
            String wrong = null;
            int stops = 0;
            while (SystemClock.elapsedRealtime() - stopped < 40_000) {
                // On the recorder's own thread, where it lets go of both in one step once the film is closed.
                String now = main(() -> !(Boolean) field(work, "puttingAway") ? "closed" : !file.getFileDescriptor().valid() ? "its file was closed"
                        : held && !awake.isHeld() ? "the wake lock was let go" : "");
                if (now.equals("closed")) break;
                long at = SystemClock.elapsedRealtime() - stopped;
                if (wrong == null && !now.isEmpty()) wrong = now + " " + at + " ms after Stop, after " + stops + " more, and the film was not closed yet";
                if (stops == 0 && at > 2000) {
                    rig.app.startService(new android.content.Intent(rig.app, com.fadcam.services.RecordingService.class).setAction(com.fadcam.Constants.INTENT_ACTION_STOP_RECORDING));
                    stops++;
                } else if (stops == 1 && at > 3000) {
                    rig.app.startActivity(new android.content.Intent(rig.app, com.fadcam.RecordingStopActivity.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                    stops++;
                } else if (stops == 2 && at > 4000) {
                    record(record, remote, "stop");
                    stops++;
                }
                sleep(20);
            }
            long closed = SystemClock.elapsedRealtime() - stopped;
            android.util.Log.i(TAG, "SECOND STOP | " + stops + " more | wake lock held in the take " + held + " | closed " + closed + " ms after the first | wrong: " + wrong);
            sleep(2000);
            java.util.List<android.net.Uri> made = films(root);
            made.removeAll(there);
            assertEquals("one new film in the folder: " + made, 1, made.size());
            try (android.os.ParcelFileDescriptor in = rig.app.getContentResolver().openFileDescriptor(made.get(0), "r")) {
                whole("chosen folder, more Stops", null, in.getFileDescriptor(), clock);
            }
            assertEquals("three more Stops while it closed", 3, stops);
            assertTrue("it was closed before the storage let it: " + closed, closed > 10_000);
            assertEquals("nothing went wrong on the way", null, wrong);
        } finally {
            prefs.setCustomStorageUri(null);
        }
    }

    /** No picture came and the recorder is starting the take again by itself; a press from outside waits too. One Stop means both. */
    @Test public void r_stopWhileTheRecorderStartsAgainByItself() throws Exception {
        begin();
        Object work = work();
        com.fadcam.media.FileLine line = (com.fadcam.media.FileLine) field(field(field(work, "glRecordingPipeline"), "mediaMuxer"), "line");
        line.then(() -> SystemClock.sleep(10_000));
        long stopped = SystemClock.elapsedRealtime();
        java.lang.reflect.Method again = work.getClass().getDeclaredMethod("beginAgain", boolean.class);
        again.setAccessible(true);
        main(() -> again.invoke(work, true));
        until("the take is over", 10_000, () -> !prefs.isRecordingInProgress());
        java.io.File first = only();
        before.add(first);
        mine.add(first);
        shell("input keyevent 3");
        while (SystemClock.elapsedRealtime() - stopped < 2500) sleep(10);
        ask(false);
        sleep(800);
        boolean waited = com.fadcam.services.RecordingService.takeWaits();
        rig.app.startService(new android.content.Intent(rig.app, com.fadcam.services.RecordingService.class).setAction(com.fadcam.Constants.INTENT_ACTION_STOP_RECORDING));
        while (SystemClock.elapsedRealtime() - stopped < 26_000 && fresh().isEmpty()) sleep(50);
        long after = SystemClock.elapsedRealtime() - stopped;
        boolean films = !fresh().isEmpty();
        android.util.Log.i(TAG, "WAITS | the recorder starts again by itself | the press waited " + waited + " | " + (films ? "films " + after + " ms after the first take" : "does not film"));
        icon();
        until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
        if (films) {
            sleep(3000);
            end(0);
            sleep(15_000);
            mine.addAll(fresh());
        }
        assertTrue("no press waited", waited);
        org.junit.Assert.assertFalse("it films after the Stop", films);
        notFilming("after the Stop");
    }

    /** Somebody opens Capture while it waits, and Capture asks for its picture: nobody pressed Stop, so it still films. */
    @Test public void s_captureOpenedWhileAPressWaits() throws Exception {
        waits("Capture opened", true, null, () -> { }, () -> {
            boolean waited = com.fadcam.services.RecordingService.takeWaits();
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
            return waited ? null : "no press waited";
        });
    }

    /** The same, and Stop right after the press went on to the next service. */
    @Test public void t_stopRightAfterCaptureWasOpened() throws Exception {
        waits("Capture opened, then Stop", false, null, () -> { }, () -> {
            boolean waited = com.fadcam.services.RecordingService.takeWaits();
            icon();
            until("the press went on", 15_000, () -> !com.fadcam.services.RecordingService.takeWaits());
            rig.app.startService(new android.content.Intent(rig.app, com.fadcam.services.RecordingService.class).setAction(com.fadcam.Constants.INTENT_ACTION_STOP_RECORDING));
            return waited ? null : "no press waited";
        });
        assertEquals("it films later", 0, fresh().size());
    }

    /** Pressed twice before Capture is opened: one take. */
    @Test public void u_pressedTwiceThenCaptureOpened() throws Exception {
        waits("pressed twice, Capture opened", true, null, () -> { }, () -> {
            ask(false);
            sleep(500);
            boolean waited = com.fadcam.services.RecordingService.takeWaits();
            icon();
            until("the app is back", 15_000, () -> main(() -> activity().hasWindowFocus()));
            return waited ? null : "no press waited";
        });
        assertEquals("takes made by two presses", 1, fresh().size());
    }

    private static java.util.List<android.net.Uri> films(androidx.documentfile.provider.DocumentFile in) {
        java.util.List<android.net.Uri> out = new java.util.ArrayList<>();
        for (androidx.documentfile.provider.DocumentFile f : in.listFiles()) {
            if (f.isDirectory()) out.addAll(films(f));
            else if (String.valueOf(f.getName()).endsWith(".mp4")) out.add(f.getUri());
        }
        return out;
    }
}
