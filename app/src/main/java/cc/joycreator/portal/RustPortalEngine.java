package cc.joycreator.portal;

import android.content.Context;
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

    RustPortalEngine(Context context) {
        app = context.getApplicationContext();
        if (PortalNative.LOADED) PortalNative.video(PortalVideo.INSTANCE);
    }

    /** Engine data and vault: neither is ever backed up. */
    private File base() {
        return new File(app.getNoBackupFilesDir(), "portal");
    }

    /** Where files arrive before they are moved to Downloads. */
    static File inbox(Context app) {
        File outside = app.getExternalFilesDir("portal-inbox");
        return outside != null ? outside : new File(app.getNoBackupFilesDir(), "portal/inbox");
    }

    /** The key that guards the paired devices is gone; only {@link #startOver} helps. */
    boolean lost() {
        return lost;
    }

    /** Empty when it runs, else why not, in plain words. */
    synchronized String start() {
        if (running) return "";
        String name = Settings.Global.getString(app.getContentResolver(), "device_name");
        String said = PortalNative.start(app, new File(base(), "data").getAbsolutePath(),
                inbox(app).getAbsolutePath(), name == null || name.trim().isEmpty() ? Build.MODEL : name,
                new PortalVault(new File(base(), "vault"), new PortalVault.AndroidKeys()), events);
        lost = "LOST".equals(said);
        running = said != null && said.isEmpty();
        if (running) {
            picture();
            return "";
        }
        FLog.e("Portal", "engine did not start: " + said);
        if (lost) return app.getString(com.fadcam.R.string.portal_key_lost);
        return said == null ? app.getString(com.fadcam.R.string.portal_share_failed) : said;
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

    /** For what must never start a stopped engine. */
    synchronized void commandIfRunning(String json) {
        if (running) PortalNative.command(json);
    }

    synchronized void stop() {
        if (!running) return;
        running = false;
        pictureMark = "";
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
