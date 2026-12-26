package cc.joycreator.portal;

import android.Manifest;
import android.app.KeyguardManager;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;

import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.R;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * "Send my copies by themselves": off until the owner turns it on, and working only while "Stay connected" runs. It
 * reads one tag of the log at error level, from now on, acts only on the line that names this app, and keeps, shows
 * and stores nothing of any line. All methods are for the main thread.
 */
final class PortalAutoCopy {

    private static final String PREFS = "portal_phone";
    private static final String KEY = "autoSend";

    static final PortalAutoRules RULES = new PortalAutoRules();

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean staying;
    @Nullable private static Watch watch;

    private PortalAutoCopy() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static boolean logs(Context c) {
        return c.checkSelfPermission(Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED;
    }

    private static boolean overlay(Context c) {
        return Build.VERSION.SDK_INT >= 23 && Settings.canDrawOverlays(c);
    }

    private static boolean wanted(Context c) {
        return prefs(c).getBoolean(KEY, false) && PortalAutoRules.supported(Build.VERSION.SDK_INT)
                && logs(c) && overlay(c);
    }

    /** The owner's switch. It does not go on without both permissions. */
    static void set(Context c, boolean on) {
        if (on && !(PortalAutoRules.supported(Build.VERSION.SDK_INT) && logs(c) && overlay(c))) return;
        prefs(c).edit().putBoolean(KEY, on).apply();
        refresh(c);
    }

    /** For the page: {on, logs, overlay, connected, supported, say}. */
    static JSONObject state(Context c) throws JSONException {
        boolean supported = PortalAutoRules.supported(Build.VERSION.SDK_INT);
        boolean logs = logs(c);
        boolean overlay = overlay(c);
        boolean connected = PortalStayService.on(c);
        int say = !supported ? (Build.VERSION.SDK_INT < 29 ? R.string.portal_auto_old : R.string.portal_auto_new)
                : !logs && !overlay ? R.string.portal_auto_neither
                : !logs ? R.string.portal_auto_no_logs
                : !overlay ? R.string.portal_auto_no_overlay
                : !connected ? R.string.portal_auto_not_connected
                : R.string.portal_auto_ready;
        return new JSONObject().put("on", wanted(c)).put("logs", logs).put("overlay", overlay)
                .put("connected", connected).put("supported", supported).put("say", c.getString(say));
    }

    static void stayed(Context c, boolean on) {
        staying = on;
        refresh(c);
    }

    static void refresh(Context c) {
        boolean run = staying && wanted(c);
        if (run && watch == null) {
            watch = new Watch(c.getApplicationContext());
            watch.start();
        } else if (!run && watch != null) {
            watch.end();
            watch = null;
        }
    }

    static boolean locked(Context c) {
        KeyguardManager keys = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        PowerManager power = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        return keys == null || keys.isKeyguardLocked() || power == null || !power.isInteractive();
    }

    private static final class Watch extends Thread {
        private final Context app;
        private final PortalEngine engine;
        /** Android tells a listener of a copy only after trying its right to read, which writes the line. */
        private final ClipboardManager.OnPrimaryClipChangedListener copied = () -> { };
        /** What the engine puts on the clipboard is not sent back. */
        private final PortalEngine.Listener incoming = json -> {
            if (PortalClip.isClipboard(json) || PortalClip.isPicture(json)) RULES.ours(SystemClock.elapsedRealtime());
        };
        private final Runnable open = this::open;
        private volatile boolean ended;
        @Nullable private volatile Process log;

        Watch(Context app) {
            super("portal-copies");
            this.app = app;
            engine = PortalHub.of(app).engine;
            engine.addListener(incoming);
            ((ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE)).addPrimaryClipChangedListener(copied);
        }

        void end() {
            ended = true;
            engine.removeListener(incoming);
            ((ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE))
                    .removePrimaryClipChangedListener(copied);
            MAIN.removeCallbacks(open);
            RULES.opened(SystemClock.elapsedRealtime());
            Process p = log;
            if (p != null) p.destroy();
        }

        @Override
        public void run() {
            while (!ended) {
                try {
                    String from = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
                    Process p = new ProcessBuilder("logcat", "-v", "brief", "-T", from, "ClipboardService:E", "*:S")
                            .redirectErrorStream(true).start();
                    log = p;
                    if (ended) p.destroy();
                    try (BufferedReader lines = new BufferedReader(
                            new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                        String line;
                        while (!ended && (line = lines.readLine()) != null) {
                            if (PortalAutoRules.refusal(line, app.getPackageName())) MAIN.post(this::seen);
                        }
                    } finally {
                        p.destroy();
                    }
                } catch (IOException | RuntimeException e) {
                    if (!ended) FLog.w("Portal", "copies are not watched: " + e.getClass().getSimpleName());
                }
                try {
                    if (!ended) sleep(5000);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }

        private void seen() {
            if (ended) return;
            long wait = RULES.signal(SystemClock.elapsedRealtime(), locked(app));
            if (wait >= 0) MAIN.postDelayed(open, wait);
        }

        private void open() {
            RULES.opened(SystemClock.elapsedRealtime());
            if (ended || locked(app) || !overlay(app)) return;
            try {
                app.startActivity(new Intent(app, PortalAutoRead.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_NO_USER_ACTION
                        | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS));
            } catch (RuntimeException e) {
                FLog.w("Portal", "a copy was not read: " + e.getClass().getSimpleName());
            }
        }
    }
}
