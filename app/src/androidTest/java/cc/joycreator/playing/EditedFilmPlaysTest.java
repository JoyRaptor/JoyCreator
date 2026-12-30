package cc.joycreator.playing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import androidx.annotation.NonNull;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.player.PlayerActivity;
import com.fadcam.ui.player.edit.EditStack;
import com.fadcam.ui.player.edit.EditStackStore;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A recording whose voice was cleaned (its echo taken off) is heard cleaned and never as it was: not in the first moment
 * after it opens, not with the screen left, not when its screen is made anew while it plays on.
 */
@RunWith(AndroidJUnit4.class)
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public class EditedFilmPlaysTest {

    private final Instrumentation in = InstrumentationRegistry.getInstrumentation();
    private final Context c = in.getTargetContext();
    private SharedPreferencesManager prefs;
    private boolean behindBefore;
    private File original, cleaned;
    private Uri link;
    private String key;
    /** Everything that really played, by its link. */
    private final Set<String> heard = Collections.synchronizedSet(new LinkedHashSet<>());

    private final Player.Listener ear = new Player.Listener() {
        @Override public void onEvents(@NonNull Player p, @NonNull Player.Events e) {
            MediaItem m = p.getCurrentMediaItem();
            if (p.isPlaying() && m != null && m.localConfiguration != null) heard.add(m.localConfiguration.uri.toString());
        }
    };

    @Before public void make() throws Exception {
        if (Build.VERSION.SDK_INT >= 33) in.getUiAutomation().grantRuntimePermission(c.getPackageName(), "android.permission.POST_NOTIFICATIONS");
        prefs = SharedPreferencesManager.getInstance(c);
        behindBefore = prefs.isBackgroundPlaybackEnabled();
        prefs.setBackgroundPlaybackEnabled(true);
        original = silence("TEST echo ", 60);
        link = Uri.fromFile(original);
        key = "uri:" + link;
        EditStack.Step step = new EditStack.Step("clean_voice", Collections.emptyMap(), 0);
        EditStackStore.change(c, s -> s.add(key, step, System.currentTimeMillis()));
        String made = EditStack.fingerprintOf(EditStackStore.read(c).steps(key));
        synchronized (EditStackStore.class) {
            cleaned = EditStackStore.cache(c).put(key, made, silence("TEST cleaned ", 40), System.currentTimeMillis(), EditStackStore.budget(c));
        }
        ui(() -> { SharedPlayer.of(c).addListener(ear); return null; });
    }

    @After public void putBack() throws Exception {
        prefs.setBackgroundPlaybackEnabled(behindBefore);
        ui(() -> {
            SharedPlayer.of(c).removeListener(ear);
            for (Stage s : new Stage[]{Stage.RESUMED, Stage.PAUSED, Stage.STOPPED})
                for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(s)) if (a instanceof PlayerActivity) a.finish();
            SharedPlayer.of(c).pause();
            return null;
        });
        EditStackStore.change(c, s -> s.forget(key));
        synchronized (EditStackStore.class) { EditStackStore.cache(c).forget(key); }
        assertTrue(original.delete());
    }

    @Test public void itIsHeardCleanedFromTheFirstMoment() throws Exception {
        open();
        onlyCleaned("as it opens");
    }

    /** Looking a film's edits up waits for the folder's one thread, which may be copying a big recording just then. */
    @Test public void norWhileTheFolderIsBusy() throws Exception {
        busyFolder(2500);
        open();
        onlyCleaned("as it opens, the folder busy");
    }

    @Test public void itStaysCleanedWithTheScreenLeft() throws Exception {
        open();
        heard.clear();
        home();
        until("a notice", () -> notice() ? true : null);
        long left = at();
        SystemClock.sleep(3000);
        assertTrue("it plays on: " + left + " to " + at(), at() >= left + 2000);
        ui(() -> { SharedPlayer.of(c).seekTo(20_000); return null; });      // as the notice's buttons do
        until("it goes on from there", () -> playsCleaned() && at() > 20_500 ? true : null);
        onlyCleaned("behind");
    }

    @Test public void itStaysCleanedWhenItsScreenIsMadeAnew() throws Exception {
        open();
        home();
        until("a notice", () -> notice() ? true : null);
        SystemClock.sleep(1500);
        Activity old = ui(() -> {
            for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.STOPPED)) if (a instanceof PlayerActivity) return a;
            return null;
        });
        assertNotNull("the screen that was left", old);
        heard.clear();
        busyFolder(2500);
        start(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);            // a new screen of the same film, as after Android closed the old one
        until("its new screen", () -> front() instanceof PlayerActivity && front() != old ? true : null);
        SystemClock.sleep(6000);
        assertTrue("it plays, cleaned", playsCleaned());
        onlyCleaned("on the new screen");
    }

    // ---- doing and asking

    private void onlyCleaned(String when) {
        assertEquals(when + ", only the cleaned one was heard", Collections.singleton(Uri.fromFile(cleaned).toString()), new LinkedHashSet<>(heard));
    }

    private File silence(String name, int seconds) throws Exception {
        File f = new File(c.getCacheDir(), name + SystemClock.elapsedRealtime() + ".wav");
        int rate = 8000, bytes = rate * seconds * 2;
        ByteBuffer head = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN);
        head.put("RIFF".getBytes()).putInt(36 + bytes).put("WAVEfmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1)
                .putInt(rate).putInt(rate * 2).putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(bytes);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(head.array());
            out.write(new byte[bytes]);
        }
        return f;
    }

    private void busyFolder(long ms) throws Exception {
        java.util.concurrent.CountDownLatch busy = new java.util.concurrent.CountDownLatch(1);
        new Thread(() -> {
            synchronized (EditStackStore.class) {
                busy.countDown();
                SystemClock.sleep(ms);
            }
        }, "test-busy").start();
        busy.await();
    }

    private void start(int more) {
        c.startActivity(new Intent(c, PlayerActivity.class).setDataAndType(link, "audio/wav").putExtra("item_display_name", original.getName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | more));
    }

    private void open() throws Exception {
        start(0);
        until("it plays, cleaned", () -> playsCleaned() && at() > 1000 ? true : null);
    }

    private void home() {
        c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private boolean notice() {
        for (StatusBarNotification s : c.getSystemService(NotificationManager.class).getActiveNotifications()) if (s.getId() == 6001) return true;
        return false;
    }

    private Activity front() throws Exception {
        return ui(() -> {
            for (Activity a : ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)) return a;
            return null;
        });
    }

    private boolean playsCleaned() throws Exception {
        return ui(() -> {
            MediaItem m = SharedPlayer.of(c).getCurrentMediaItem();
            return SharedPlayer.of(c).isPlaying() && m != null && m.localConfiguration != null && Uri.fromFile(cleaned).equals(m.localConfiguration.uri);
        });
    }

    private long at() throws Exception { return ui(() -> SharedPlayer.of(c).getCurrentPosition()); }

    private <T> T until(String what, Callable<T> ask) throws Exception {
        long end = SystemClock.elapsedRealtime() + 20_000;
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
            try { got.set(ask.call()); } catch (Exception e) { bad.set(e); }
        });
        if (bad.get() != null) throw bad.get();
        return got.get();
    }
}
