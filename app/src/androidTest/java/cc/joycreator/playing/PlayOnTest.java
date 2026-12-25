package cc.joycreator.playing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.playback.PlayerHolder;
import com.fadcam.ui.player.PlayerActivity;
import com.fadcam.ui.player.PlayerHands;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/** A sound of our own making plays on when its player is left. Knows nothing of the class that does it, so the one before it can be asked too. */
@RunWith(AndroidJUnit4.class)
public class PlayOnTest {

    private static final int SECONDS = 60;

    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();
    private final Context c = in.getTargetContext();
    private SharedPreferencesManager prefs;
    private boolean behindBefore;
    private int timerBefore;
    private File sound;
    private Uri link;

    @Before public void make() throws Exception {
        if (Build.VERSION.SDK_INT >= 33) in.getUiAutomation().grantRuntimePermission(c.getPackageName(), "android.permission.POST_NOTIFICATIONS");
        prefs = SharedPreferencesManager.getInstance(c);
        behindBefore = prefs.isBackgroundPlaybackEnabled();
        timerBefore = prefs.getBackgroundPlaybackTimerSeconds();
        prefs.setBackgroundPlaybackEnabled(true);
        prefs.setBackgroundPlaybackTimerSeconds(0);
        sound = new File(c.getCacheDir(), "TEST play on " + SystemClock.elapsedRealtime() + ".wav");
        int rate = 8000, bytes = rate * SECONDS * 2;
        ByteBuffer head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        head.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(bytes);
        try (FileOutputStream out = new FileOutputStream(sound)) {
            out.write(head.array());
            out.write(new byte[bytes]);
        }
        link = Uri.fromFile(sound);
    }

    @After public void putBack() throws Exception {
        prefs.setBackgroundPlaybackEnabled(behindBefore);
        prefs.setBackgroundPlaybackTimerSeconds(timerBefore);
        Activity a = front();
        if (a != null) in.runOnMainSync(a::finish);
        ui(() -> {
            if (PlayerHolder.getInstance().getCurrentUri() != null) PlayerHolder.getInstance().getOrCreate(c).pause();
            return null;
        });
        assertTrue(sound.delete());
    }

    @Test public void goesOnBehindAndTheNoticeBringsItBack() throws Exception {
        open();
        home();
        Notification n = until("a notice", this::notice);
        long left = at();
        SystemClock.sleep(3000);
        assertTrue("it plays on: " + left + " to " + at(), at() >= left + 2000);

        n.contentIntent.send();
        Activity a = until("a screen after a tap on the notice", this::front);
        assertEquals("the screen it came from", PlayerActivity.class, a.getClass());
        assertEquals("with its film", link, a.getIntent().getData());
        SystemClock.sleep(1500);
        assertTrue("still playing", playing());
        assertTrue("where it was: " + at(), at() >= left + 3000);
    }

    @Test public void theTimerStopsItAndKeepsThePlace() throws Exception {
        prefs.setBackgroundPlaybackTimerSeconds(6);
        open();
        home();
        until("a notice", this::notice);
        long left = at();
        SystemClock.sleep(9000);
        assertFalse("stopped", playing());
        long kept = prefs.getSavedPlaybackPositionMsWithFilenameFallback(link.toString(), sound.getName());
        assertTrue("opens where it stopped, not where the screen was left: " + left + ", kept " + kept, kept >= left + 3500);
        assertEquals("the notice is gone", null, notice());
    }

    @Test public void aTimerForTonightIsNotTheSettingForEver() throws Exception {
        open();
        ui(() -> PlayerHands.open().sleepTimer(5));
        home();
        until("a notice", this::notice);
        assertEquals("the setting stays as the person left it", 0, prefs.getBackgroundPlaybackTimerSeconds());
    }

    // ---- doing and asking

    private void open() throws Exception {
        c.startActivity(new Intent(c, PlayerActivity.class).setDataAndType(link, "audio/wav").putExtra("item_display_name", sound.getName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        until("it plays", () -> playing() && at() > 1000 ? true : null);
    }

    private void home() {
        c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private Notification notice() {
        for (StatusBarNotification s : c.getSystemService(NotificationManager.class).getActiveNotifications())
            if (s.getId() == 6001) return s.getNotification();
        return null;
    }

    private Activity front() throws Exception {
        return ui(() -> {
            for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) return a;
            return null;
        });
    }

    private boolean playing() throws Exception {
        return ui(() -> link.equals(PlayerHolder.getInstance().getCurrentUri()) && PlayerHolder.getInstance().getOrCreate(c).isPlaying());
    }

    private long at() throws Exception {
        return ui(() -> PlayerHolder.getInstance().getOrCreate(c).getCurrentPosition());
    }

    private <T> T until(String what, Callable<T> ask) throws Exception {
        long end = SystemClock.elapsedRealtime() + 15000;
        T got = null;
        while (got == null && SystemClock.elapsedRealtime() < end) {
            got = ask.call();
            if (got == null) SystemClock.sleep(200);
        }
        assertNotNull(what, got);
        return got;
    }

    private <T> T ui(Callable<T> ask) throws Exception {
        AtomicReference<T> got = new AtomicReference<>();
        AtomicReference<Exception> bad = new AtomicReference<>();
        in.runOnMainSync(() -> {
            try {
                got.set(ask.call());
            } catch (Exception e) {
                bad.set(e);
            }
        });
        if (bad.get() != null) throw bad.get();
        return got.get();
    }
}
