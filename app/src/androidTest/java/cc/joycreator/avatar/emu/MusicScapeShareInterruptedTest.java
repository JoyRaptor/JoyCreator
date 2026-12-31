package cc.joycreator.avatar.emu;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.vislab.room.VisLabActivity;

import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

/** MusicScape's "Share a video", interrupted: Android's notice tapped, the screen made again, the room left and opened again, stopped, begun again. */
// ("MusicScape" in this class's name is what has the cloud run wait for a slow picture: avatar-emulator.yml marks such a class as being debugged.)
@RunWith(AndroidJUnit4.class)
public class MusicScapeShareInterruptedTest extends EdgeChecks {

    private static void begin() throws Exception {
        Emu.clickText("=Share a video", 10_000);
        Emu.sleep(1500);
        if (Emu.find("Whole song", 3000) != null) Emu.clickText("Whole song", 5000);
        Emu.sleep(700);
        Emu.clickText("=Make the video", 10_000);
    }

    private static boolean making() { return Emu.find("=Making your video", 6000) != null; }

    @Test
    public void interrupted() throws Exception {
        out = Emu.dir("share-interrupted");
        AvatarSendToStudioTest.chooseFolder(app, out, log);
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);

        if (!emulator()) {                                  // (a film being made in software drawing stalls the whole emulator)
        step("notice", () -> {
            VisLabActivity a = open(VisLabActivity.class, new Intent());
            if (emulator()) RoomPicks.still(a);
            begin();
            check(making(), "notice: the card says the video is being made");
            notice(a);
            check(making(), "notice: and the card is still up");
        });
        step("made again", () -> {
            VisLabActivity a = Emu.resumed(VisLabActivity.class, 10_000);
            ui(() -> { a.recreate(); return null; });
            Emu.sleep(4000);
            VisLabActivity b = Emu.resumed(VisLabActivity.class, 20_000);
            if (emulator()) RoomPicks.still(b);
            check(b != a, "made again: Android made the screen again");
            Emu.clickText("=Share a video", 10_000);
            check(making(), "made again: Share a video shows the one being made");
            Emu.sleep(12_000);
            check(making(), "made again: and it stays when the old screen has gone");
            shot("made-again");
        });
        step("stop", () -> {
            Emu.clickText("=Stop", 10_000);
            check(until(40_000, () -> !busy()), "stop: it stops");
            check(Emu.find("=The video wasn't made", 1500) == null, "stop: and nobody calls it a failure");
            begin();
            check(making(), "stop: another can begin at once");
            Emu.sleep(3000);
            Emu.clickText("=Stop", 10_000);
            check(until(40_000, () -> !busy()), "stop: and stops too");
        });
        }
        step("song gone", () -> {
            VisLabActivity a = emulator() ? open(VisLabActivity.class, new Intent()) : Emu.resumed(VisLabActivity.class, 10_000);
            java.io.File song = new java.io.File(out, "Gone song.m4a");
            try (java.io.InputStream in = app.getAssets().open("vislab/demo/vislab_demo.m4a"); java.io.OutputStream o = new java.io.FileOutputStream(song)) {
                byte[] b = new byte[65536];
                for (int k; (k = in.read(b)) > 0; ) o.write(b, 0, k);
            }
            ui(() -> call(a, "useSource", 2, android.net.Uri.fromFile(song)));
            Emu.sleep(3000);
            RoomPicks.still(a);
            check(song.delete(), "song gone: deleted while it plays");
            begin();
            check(Emu.find("“Gone song” can't be read any more", 60_000) != null, "song gone: he says the song cannot be read");
            check(Emu.find("=Pick a song", 3000) != null, "song gone: and offers another");
            shot("song-gone");
            Emu.clickText("=Cancel", 5000);
            check(!busy(), "song gone: nothing is left running");
            ui(() -> { a.finish(); return null; });
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private static boolean busy() {
        try {
            java.lang.reflect.Method m = Class.forName("com.fadcam.vislab.room.ShareVideo").getDeclaredMethod("busy");
            m.setAccessible(true);
            return (boolean) m.invoke(null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** The notice in Android's shade, tapped while the film is made: back to the room (it opened Studio on a project saved nowhere, 12-23). */
    private void notice(VisLabActivity a) throws Exception {
        android.app.PendingIntent[] tap = {null};
        until(20_000, () -> {
            for (android.service.notification.StatusBarNotification n : app.getSystemService(android.app.NotificationManager.class).getActiveNotifications())
                if (n.getId() == 3001 && n.getNotification().contentIntent != null) tap[0] = n.getNotification().contentIntent;
            return tap[0] != null;
        });
        Emu.sleep(2500);                                    // (the first notice goes up before the film is read)
        tap[0] = null;
        until(5_000, () -> {
            for (android.service.notification.StatusBarNotification n : app.getSystemService(android.app.NotificationManager.class).getActiveNotifications())
                if (n.getId() == 3001) tap[0] = n.getNotification().contentIntent;
            return tap[0] != null;
        });
        check(tap[0] != null, "notice: the film being made has its notice");
        if (tap[0] == null) return;
        android.app.Instrumentation.ActivityMonitor studio = Emu.ins().addMonitor(com.fadcam.ui.faditor.FaditorEditorActivity.class.getName(), null, false);
        tap[0].send();
        Emu.sleep(5000);
        check(studio.getHits() == 0, "notice: a tap does not open Studio, which has nothing of it");
        Emu.ins().removeMonitor(studio);
        check(Emu.resumed(VisLabActivity.class, 10_000) == a, "notice: a tap comes back to the room as it was");
        shot("notice-tapped");
    }
}
