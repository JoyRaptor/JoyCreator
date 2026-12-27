package cc.joycreator.portal;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import androidx.annotation.Keep;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

/**
 * This phone's screen on the owner's computer. The engine calls it by name, on its own threads. Android is asked once;
 * the yes is kept while "Stay connected" runs, and otherwise for two minutes after the last look.
 */
@Keep
final class PortalShow {

    private static final long ANSWER_MS = 60_000;
    private static final long KEPT_MS = 120_000;

    private static PortalShow one;

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable forget = this::stop;
    /** Guarded by this. */
    @Nullable private PortalShowCam cam;
    @Nullable private MediaProjection projection;
    @Nullable private PowerManager.WakeLock awake;
    private int newest;
    private int watch;
    private int asks;
    private boolean refused;

    static synchronized PortalShow of(Context c) {
        if (one == null) one = new PortalShow(c.getApplicationContext());
        return one;
    }

    private PortalShow(Context app) {
        this.app = app;
    }

    private DisplayManager displays() {
        return (DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE);
    }

    /** Width in the upper half, height in the lower. */
    @Keep
    public long size() {
        int[] s = PortalShowCam.screen(displays());
        return ((long) s[0] << 32) | s[1];
    }

    @Keep
    public boolean begin(int watch, int maxWidth, int fps, int bitrate) {
        synchronized (this) {
            newest = watch;
            main.removeCallbacks(forget);
            notifyAll();
            if (cam == null) {
                refused = false;
                if (asks++ == 0) main.post(() -> PortalShowActivity.ask(app));
                long until = SystemClock.elapsedRealtime() + ANSWER_MS;
                try {
                    for (long left; cam == null && !refused && newest == watch
                            && (left = until - SystemClock.elapsedRealtime()) > 0; ) wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                if (--asks == 0) main.post(() -> PortalShowActivity.asked(app));
            }
            if (cam == null || newest != watch) return false;
            this.watch = watch;
            cam.start(watch, maxWidth, fps, bitrate);
            awake(true);
        }
        PortalShowService.look(app);
        return true;
    }

    @Keep
    public void want(int watch, boolean key) {
        PortalShowCam c = cam();
        if (c != null) c.want(watch, key);
    }

    @Keep
    public void bitrate(int watch, int bps) {
        PortalShowCam c = cam();
        if (c != null) c.bitrate(watch, bps);
    }

    @Keep
    public void end(int watch) {
        synchronized (this) {
            if (cam != null) cam.end(watch);
            if (this.watch != watch) return;
            this.watch = 0;
            awake(false);
            if (cam != null && !PortalStayService.on(app)) main.postDelayed(forget, KEPT_MS);
        }
        PortalHands h = PortalHands.live();
        if (h != null) h.hand(PortalHands.LET_GO, 0, 0, "");
        PortalShowService.look(app);
    }

    /** Touches and keys count only while the screen is being shown: nobody works here unseen. */
    @Keep
    public boolean hand(int kind, int a, int b, String text) {
        PortalHands h = PortalHands.live();
        if (h == null || kind != PortalHands.LET_GO && !watched()) return false;
        h.hand(kind, a, b, text);
        return true;
    }

    private synchronized PortalShowCam cam() {
        return cam;
    }

    synchronized boolean watched() {
        return watch != 0;
    }

    /** The owner said yes: from {@link PortalShowService}, on the main thread. */
    synchronized void yes(MediaProjection p) {
        if (cam != null) letGo();
        projection = p;
        p.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() {
                synchronized (PortalShow.this) {
                    if (projection != p) return;
                }
                stop();
            }
        }, main);
        cam = new PortalShowCam(app, p);
        notifyAll();
        // Nobody waits any more: it is kept as after a look.
        if (asks == 0 && !PortalStayService.on(app)) main.postDelayed(forget, KEPT_MS);
    }

    synchronized void no() {
        refused = true;
        notifyAll();
    }

    /** The owner's Stop, the system's, or two minutes without a look. Any thread. */
    void stop() {
        int was;
        synchronized (this) {
            was = watch;
            watch = 0;
            letGo();
        }
        if (was != 0) PortalNative.unshown(was);
        PortalShowService.end(app);
    }

    private void letGo() {
        main.removeCallbacks(forget);
        awake(false);
        if (cam != null) cam.close();
        cam = null;
        MediaProjection p = projection;
        projection = null;
        if (p != null) p.stop();
    }

    /** The screen stays on while somebody looks at it from afar. */
    private void awake(boolean on) {
        if (awake == null) {
            awake = ((PowerManager) app.getSystemService(Context.POWER_SERVICE)).newWakeLock(
                    PowerManager.SCREEN_DIM_WAKE_LOCK | PowerManager.ACQUIRE_CAUSES_WAKEUP, "joyportal:show");
            awake.setReferenceCounted(false);
        }
        try {
            if (on) awake.acquire(4 * 60 * 60 * 1000L);
            else if (awake.isHeld()) awake.release();
        } catch (RuntimeException e) {
            FLog.w("Portal", "the screen is not kept on");
        }
    }

    /** The accessibility settings, where the owner lets his computer tap here. */
    static Intent handsSettings() {
        return new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static NotificationManager notices(Context c) {
        return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    }
}
