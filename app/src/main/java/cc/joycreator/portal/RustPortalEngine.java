package cc.joycreator.portal;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.Settings;

import com.fadcam.FLog;

import org.json.JSONObject;

import java.io.File;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** The real engine, through {@link PortalNative}. It starts with the first command and stops when told. */
final class RustPortalEngine implements PortalEngine {

    private final Context app;
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();
    /** One object for the life of the process: the engine holds on to it. */
    private final PortalNative.Events events = json -> {
        if (PortalLobby.matters(json)) lobby(l -> l.heard(json));
        for (Listener l : listeners) {
            try {
                l.onEvent(json);
            } catch (RuntimeException e) {
                FLog.e("Portal", "a listener failed", e);
            }
        }
    };
    private boolean running;
    private volatile boolean lost;
    /** Told each time the engine has started; it may not call back on this thread. */
    private volatile Runnable started = () -> {};

    RustPortalEngine(Context context) {
        app = context.getApplicationContext();
        if (PortalNative.LOADED) PortalNative.video(PortalVideo.INSTANCE);
        try {
            if (PortalNative.LOADED) PortalNative.show(PortalShow.of(app));
        } catch (UnsatisfiedLinkError e) {
            FLog.w("Portal", "this engine cannot show the phone yet");
        }
        try {
            if (PortalNative.LOADED) PortalNative.files(new PortalOwnFiles(app));
        } catch (UnsatisfiedLinkError e) {
            FLog.w("Portal", "this engine has no file pages yet");
        }
    }

    /** The lobby's Portal panel: made and asked on a thread of its own, which goes when there is nothing to write. */
    private final java.util.concurrent.ThreadPoolExecutor lobbyWork = new java.util.concurrent.ThreadPoolExecutor(1, 1, 5,
            java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>(), r -> new Thread(r, "portal-lobby"));
    { lobbyWork.allowCoreThreadTimeOut(true); }
    private PortalLobby lobby;

    private void lobby(java.util.function.Consumer<PortalLobby> what) {
        lobbyWork.execute(() -> {
            if (lobby == null) {
                lobby = new PortalLobby(new File(base(), "lobby"), new PortalLobby.Out() {
                    @Override public void seen(String name, String jpeg) {
                        byte[] picture = null;
                        try {
                            picture = android.util.Base64.decode(jpeg, android.util.Base64.DEFAULT);
                        } catch (IllegalArgumentException e) {
                            FLog.w("Portal", "a computer's picture could not be read");
                        }
                        com.fadcam.ui.lobby.comic.ComicPortal.seen(app, name, picture);
                    }

                    @Override public void forget() {
                        com.fadcam.ui.lobby.comic.ComicPortal.forget(app);
                    }
                });
            }
            what.accept(lobby);
        });
    }

    /** He opened this computer's room, screen or typing: the lobby shows it from now on. Any thread. */
    void used(String id, String name) {
        lobby(l -> l.used(id, name, commandIfRunning("{\"cmd\":\"wallpaper\",\"args\":{\"to\":" + JSONObject.quote(id) + "}}")));
    }

    /** The computer used last from this phone, known before the engine runs. */
    static String last(Context c) { return PortalLobby.last(new File(c.getNoBackupFilesDir(), "portal/lobby")); }

    /** Engine data and vault: neither is ever backed up. */
    private File base() {
        return new File(app.getNoBackupFilesDir(), "portal");
    }

    /** Where files arrive before they are moved to Downloads. */
    static File inbox(Context app) {
        File outside = app.getExternalFilesDir("portal-inbox");
        return outside != null ? outside : new File(app.getNoBackupFilesDir(), "portal/inbox");
    }

    /** A small picture the file pages asked for (files_preview), by the short name they got. Null for anything else. */
    static File preview(Context app, String name) {
        if (name == null || !name.matches("[0-9a-f]{32}\\.(jpg|png|webp)")) return null;
        File f = new File(new File(app.getNoBackupFilesDir(), "portal/data/previews"), name);
        return f.isFile() ? f : null;
    }

    /** The key that guards the paired devices is gone; only {@link #startOver} helps. */
    boolean lost() {
        return lost;
    }

    /** Empty when it runs, else why not, in plain words. */
    synchronized String start() {
        if (running) return "";
        tellMachine();
        String name = Settings.Global.getString(app.getContentResolver(), "device_name");
        String said = PortalNative.start(app, new File(base(), "data").getAbsolutePath(),
                inbox(app).getAbsolutePath(), name == null || name.trim().isEmpty() ? Build.MODEL : name,
                new PortalVault(new File(base(), "vault"), new PortalVault.AndroidKeys()), events);
        lost = "LOST".equals(said);
        running = said != null && said.isEmpty();
        if (running) {
            picture();
            watchPower();
            if (resting) tellRest();
            PortalNative.command(PortalFolders.pace(metered));
            PortalPlaying.again();
            started.run();
            return "";
        }
        FLog.e("Portal", "engine did not start: " + said);
        if (lost) return app.getString(com.fadcam.R.string.portal_key_lost);
        return said == null ? app.getString(com.fadcam.R.string.portal_share_failed) : said;
    }

    /**
     * What stays the same when the app is installed again. ANDROID_ID is this app's alone (its signing key, the user
     * and the phone); the engine tells only a hash of it, and only to the owner's own devices.
     */
    private void tellMachine() {
        String id = Settings.Secure.getString(app.getContentResolver(), Settings.Secure.ANDROID_ID);
        if (id == null || !PortalNative.LOADED) return;
        try {
            PortalNative.machine(id, app.getPackageName());
        } catch (UnsatisfiedLinkError e) {
            FLog.w("Portal", "this engine cannot be known again after a reinstall");
        }
    }

    /** Charger and charge, told to the engine while it runs. Needs no permission; the system says it at once. */
    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent now) {
            int level = now.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = now.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            boolean present = now.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true);
            try {
                PortalNative.power(now.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0,
                        present && level >= 0 && scale > 0 ? Math.round(level * 100f / scale) : -1);
            } catch (UnsatisfiedLinkError e) {
                FLog.w("Portal", "this engine takes no power state yet");
            }
        }
    };
    private boolean powerWatched;

    private void watchPower() {
        if (powerWatched) return;
        androidx.core.content.ContextCompat.registerReceiver(app, power,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
        powerWatched = true;
    }

    private String pictureMark = "";

    /** Tell the engine this phone's picture, if it changed since it was last told. Any thread. */
    void picture() {
        new Thread(() -> {
            synchronized (this) {
                if (!running) return;
                String mark = PortalWallpaper.mark(app);
                if (mark.equals(pictureMark)) return;
                try {
                    PortalNative.wallpaper(PortalWallpaper.jpeg(app));
                    pictureMark = mark;
                } catch (UnsatisfiedLinkError e) {
                    FLog.w("Portal", "this engine takes no picture yet");
                }
            }
        }, "portal-picture").start();
    }

    /** The default network is another one now. Never starts a stopped engine. */
    synchronized void networkChanged() {
        if (running) PortalNative.command("{\"cmd\":\"network_changed\",\"args\":{}}");
    }

    private boolean metered;

    /** On a network that costs by the megabyte. Never starts a stopped engine. */
    synchronized void metered(boolean on) {
        if (metered == on) return;
        metered = on;
        if (running) PortalNative.command(PortalFolders.pace(on));
    }

    private boolean resting;

    /** In a pocket with "Stay connected": the engine sleeps until something happens. Never starts a stopped engine. */
    synchronized void rest(boolean on) {
        if (resting == on) return;
        resting = on;
        if (running) tellRest();
    }

    private void tellRest() {
        PortalNative.command("{\"cmd\":\"background\",\"args\":{\"on\":" + resting + "}}");
    }

    /** For what must never start a stopped engine. Its answer, or null when stopped. */
    synchronized String commandIfRunning(String json) {
        return running ? PortalNative.command(json) : null;
    }

    void whenStarted(Runnable r) {
        started = r;
    }

    synchronized void stop() {
        if (!running) return;
        running = false;
        pictureMark = "";
        if (powerWatched) app.unregisterReceiver(power);
        powerWatched = false;
        PortalNative.stop();
    }

    /** After a lost key, once the owner said so: forget the old list and vault. Received files are elsewhere. */
    synchronized void startOver() {
        if (!lost) return;
        delete(new File(base(), "data"));
        delete(new File(base(), "vault"));
        lost = false;
    }

    private static void delete(File f) {
        File[] in = f.listFiles();
        if (in != null) for (File child : in) delete(child);
        if (!f.delete() && f.exists()) FLog.w("Portal", "could not clear " + f.getName());
    }

    @Override
    public String command(String json) {
        String why = start();
        if (!why.isEmpty()) return "{\"ok\":false,\"error\":" + JSONObject.quote(why) + "}";
        return PortalNative.command(json);
    }

    @Override public void addListener(Listener listener) {
        listeners.add(listener);
    }

    @Override public void removeListener(Listener listener) {
        listeners.remove(listener);
    }
}
