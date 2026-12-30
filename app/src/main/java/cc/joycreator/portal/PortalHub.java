package cc.joycreator.portal;

import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.core.content.ContextCompat;

import com.fadcam.FLog;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * One per process. It knows who needs the engine (the room, Share, the service), keeps the multicast lock just that
 * long, follows the jobs, and moves what arrived into Downloads.
 */
final class PortalHub {

    /** Long enough to pick a file or hand a pairing code to another app without the engine going away. */
    private static final long IDLE_STOP_MS = 120_000;

    private static PortalHub hub;

    final PortalEngine engine;
    final PortalJobs jobs = new PortalJobs();
    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService files = Executors.newSingleThreadExecutor();
    private final List<Runnable> watchers = new CopyOnWriteArrayList<>();
    private final Runnable idle = this::stopIfIdle;
    /** Main thread only, like the next two. */
    private int users;
    private WifiManager.MulticastLock multicast;
    boolean serviceRunning;
    /** "Stay connected" is running. */
    private boolean staying;

    static synchronized PortalHub of(Context context) {
        if (hub == null) hub = new PortalHub(context.getApplicationContext());
        return hub;
    }

    private final PortalUnfinished unfinished;
    /** Joybot's AI for his computers; null without the real engine. */
    final PortalBrain brain;

    private PortalHub(Context app) {
        this.app = app;
        unfinished = new PortalUnfinished(new File(app.getNoBackupFilesDir(), "portal/unfinished"));
        engine = PortalEngines.get(app);
        brain = engine instanceof RustPortalEngine ? new PortalBrain(app, (RustPortalEngine) engine) : null;
        if (brain != null) ((RustPortalEngine) engine).whenStarted(brain::tell);
        engine.addListener(this::onEvent);
        watchNetwork();
    }

    /** The engine cannot see on Android that the phone went from Wi-Fi to mobile or back: it is told. */
    private void watchNetwork() {
        if (!(engine instanceof RustPortalEngine)) return;
        android.net.ConnectivityManager net =
                (android.net.ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (net == null) return;
        Runnable tell = () -> files.execute(((RustPortalEngine) engine)::networkChanged);
        try {
            net.registerDefaultNetworkCallback(new android.net.ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(android.net.Network n) {
                    tell.run();
                }

                @Override public void onLost(android.net.Network n) {
                    tell.run();
                }

                @Override public void onCapabilitiesChanged(android.net.Network n,
                                                            android.net.NetworkCapabilities can) {
                    boolean free = can.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_NOT_METERED);
                    files.execute(() -> ((RustPortalEngine) engine).metered(!free));
                }
            });
        } catch (RuntimeException e) {
            FLog.w("Portal", "the network is not watched: " + e);
        }
    }

    /** Transfers not finished, on disk: what {@link PortalReturnJob} comes back for. */
    PortalUnfinished unfinished() {
        return unfinished;
    }

    /** Files to send are copied here first: not the cache, which Android may empty while they still wait. */
    File outgoing() {
        return new File(app.getNoBackupFilesDir(), "portal/outgoing");
    }

    void watch(Runnable r) {
        watchers.add(r);
    }

    void unwatch(Runnable r) {
        watchers.remove(r);
    }

    /** Main thread. Every acquire needs one release. */
    void acquire() {
        users++;
        main.removeCallbacks(idle);
        if (multicast == null) {
            WifiManager wifi = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                multicast = wifi.createMulticastLock("joyportal:find");
                multicast.setReferenceCounted(false);
                multicast.acquire();
            }
        }
        sweep();
        rest();
        files.execute(() -> PortalFiles.clearOld(outgoing(), System.currentTimeMillis()));
    }

    /** Main thread. */
    void release() {
        if (--users > 0) return;
        rest();
        main.removeCallbacks(idle);
        main.postDelayed(idle, IDLE_STOP_MS);
    }

    /** Main thread. While on, the engine outlives everyone who looked. No lock is taken for it. */
    void stay(boolean on) {
        staying = on;
        rest();
        main.removeCallbacks(idle);
        if (users <= 0) main.postDelayed(idle, IDLE_STOP_MS);
    }

    /** Main thread. */
    private void rest() {
        if (!(engine instanceof RustPortalEngine)) return;
        boolean on = PortalStayRules.rest(users, staying);
        files.execute(() -> ((RustPortalEngine) engine).rest(on));
    }

    private void stopIfIdle() {
        if (users > 0) return;
        if (jobs.busy(now()) || jobs.fetchWaiting(now())) {   // a cut fetch goes on only while the engine lives
            main.postDelayed(idle, IDLE_STOP_MS);
            return;
        }
        if (multicast != null) multicast.release();
        multicast = null;
        if (PortalStayRules.stopEngine(users, false, staying) && engine instanceof RustPortalEngine) files.execute(((RustPortalEngine) engine)::stop);
    }

    static long now() {
        return SystemClock.elapsedRealtime();
    }

    /** The engine's clipboard: what another device copied, or the clip the owner picked. Never logged. */
    private void clipboard(String text) {
        main.post(() -> {
            try {
                android.content.ClipboardManager board =
                        (android.content.ClipboardManager) app.getSystemService(Context.CLIPBOARD_SERVICE);
                board.setPrimaryClip(android.content.ClipData.newPlainText(PortalCopyRules.OWN_LABEL, text));
            } catch (RuntimeException e) {
                FLog.w("Portal", "the clipboard was not set");
            }
        });
    }

    /**
     * A picture onto the clipboard, as a content address other apps may read. It is our own copy: the engine deletes
     * its file when the clip leaves the list, and the clipboard may hold it longer.
     */
    private void clipboardPicture(String path) {
        files.execute(() -> {
            try {
                File folder = new File(app.getCacheDir(), "portal-paste");
                if (!folder.isDirectory() && !folder.mkdirs()) throw new java.io.IOException("no folder");
                File[] old = folder.listFiles();
                File out = new File(folder, "picture-" + System.currentTimeMillis() + ".png");
                try (java.io.InputStream in = new java.io.FileInputStream(path);
                     java.io.OutputStream to = new java.io.FileOutputStream(out)) {
                    PortalFiles.copy(in, to, n -> { });
                }
                if (old != null) for (File f : old) {
                    if (!f.delete()) FLog.w("Portal", "an old picture stayed");
                }
                android.net.Uri uri = androidx.core.content.FileProvider.getUriForFile(app,
                        app.getPackageName() + ".provider", out);
                main.post(() -> {
                    try {
                        android.content.ClipboardManager board = (android.content.ClipboardManager)
                                app.getSystemService(Context.CLIPBOARD_SERVICE);
                        board.setPrimaryClip(android.content.ClipData.newUri(app.getContentResolver(),
                                PortalCopyRules.OWN_LABEL, uri));
                    } catch (RuntimeException e) {
                        FLog.w("Portal", "the clipboard was not set");
                    }
                });
            } catch (java.io.IOException | RuntimeException e) {
                FLog.w("Portal", "the picture was not copied: " + e.getClass().getSimpleName());
            }
        });
    }

    private void onEvent(String json) {
        if (brain != null && brain.took(json)) return;
        if (PortalTexts.answered(app, engine, json)) return;
        if (PortalClip.isPicture(json)) {
            String path = PortalClip.picture(json);
            if (path != null) clipboardPicture(path);
            return;
        }
        if (PortalClip.isClipboard(json)) {
            String text = PortalClip.text(json);
            if (text != null) clipboard(text);
            return;
        }
        try {
            JSONObject in = new JSONObject(json);
            if (!"job".equals(in.optString("name"))) return;
            JSONObject d = in.getJSONObject("data");
            job(String.valueOf(d.opt("job")), d.optString("name"), d.optLong("done"), d.optLong("total"),
                    d.optString("state"), d.optString("dir", "out"));
        } catch (JSONException e) {
            FLog.w("Portal", "an event could not be read: " + e);
        }
    }

    /** Any thread. */
    void job(String id, String name, long done, long total, String state, String dir) {
        jobs.put(id, name, done, total, state, dir, now());
        if (unfinished.note(id, state, System.currentTimeMillis()) && !"done".equals(state) && !"failed".equals(state)) {
            // Asked for now, while the app is surely alive: it may be gone when the connection is cut.
            PortalReturnJob.ensure(app);
        }
        if ("done".equals(state) || "failed".equals(state)) {
            if ("out".equals(dir)) files.execute(() -> PortalFiles.clear(outgoing(), id));
            else sweep();
        }
        main.post(() -> {
            if (!serviceRunning && jobs.busy(now())) startService(PortalService.watch(app));
            for (Runnable r : watchers) r.run();
        });
    }

    /** Take a job off the list: the pretend one that shows the copying. Any thread. */
    void forgetJob(String id) {
        jobs.remove(id);
        main.post(() -> {
            for (Runnable r : watchers) r.run();
        });
    }

    /** Main thread. False when Android would not allow it (the app is in the background). */
    boolean startService(Intent intent) {
        try {
            ContextCompat.startForegroundService(app, intent);
            return true;
        } catch (RuntimeException e) {
            FLog.w("Portal", "the keep-alive could not start: " + e);
            return false;
        }
    }

    private void sweep() {
        files.execute(() -> {
            if (jobs.receiving()) return;
            PortalFiles.sweep(RustPortalEngine.inbox(app), new PortalDownloads(app), System.currentTimeMillis());
        });
    }

    /** Stop everything that moves. {@link PortalService} also stops its own copying. */
    void cancel(List<String> ids) {
        files.execute(() -> {
            for (String id : ids) {
                try {
                    engine.command(new JSONObject().put("cmd", "cancel")
                            .put("args", new JSONObject().put("job", id)).toString());
                } catch (JSONException e) {
                    FLog.w("Portal", "cancel: " + e);
                }
            }
        });
    }
}
