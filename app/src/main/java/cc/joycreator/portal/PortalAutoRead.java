package cc.joycreator.portal;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;

import androidx.annotation.Nullable;

import com.fadcam.FLog;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The reader "Send my copies by themselves" opens: a see-through dot that takes focus, reads and leaves. It says
 * nothing. Touches pass through it, it leaves the keyboard alone, and it does not tell the app under it that the
 * owner is leaving (which would send a video into its small window).
 */
public final class PortalAutoRead extends Activity {

    private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
    /** Without focus by then, it gives up. */
    private static final long GIVE_UP_MS = 1500;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = this::leave;
    private boolean read;

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                | WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING);
        w.setGravity(Gravity.TOP | Gravity.START);
        w.setLayout(1, 1);
        overridePendingTransition(0, 0);
        main.postDelayed(giveUp, GIVE_UP_MS);
    }

    @Override
    public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused || read) return;
        read = true;
        main.removeCallbacks(giveUp);
        if (PortalAutoCopy.locked(this)) {
            leave();
            return;
        }
        PortalCopy.Found found = PortalCopy.read(this, true);
        if (!found.sendable() || !PortalAutoCopy.RULES.take(found.stamp)) {
            leave();
            return;
        }
        Context app = getApplicationContext();
        PortalHub hub = PortalHub.of(app);
        hub.acquire();
        if (found.kind == PortalCopyRules.Kind.PICTURE) {
            // The right to the picture's address is surest while this is in front: copy it first, then leave.
            WORK.execute(() -> {
                File file = PortalCopy.picture(app, found);
                main.post(this::leave);
                if (file != null) send(app, hub, found, file);
                else main.post(hub::release);
            });
        } else {
            leave();
            WORK.execute(() -> send(app, hub, found, null));
        }
    }

    private void send(Context app, PortalHub hub, PortalCopy.Found found, @Nullable File file) {
        try {
            PortalCopy.give(app, hub.engine, found, file);
        } catch (RuntimeException e) {
            FLog.w("Portal", "a copy was not sent: " + e.getClass().getSimpleName());
        } finally {
            main.post(hub::release);
        }
    }

    private void leave() {
        main.removeCallbacks(giveUp);
        finish();
        overridePendingTransition(0, 0);
    }
}
