package cc.joycreator.portal;

import android.content.Context;

/** The engine library (portal/crates/android). A build without it still runs, on the pretend engine. */
final class PortalNative {

    /** Called by the engine, on its own threads. */
    interface Events {
        void onEvent(String json);
    }

    static final boolean LOADED = load();

    private PortalNative() { }

    private static boolean load() {
        try {
            System.loadLibrary("joyportal");
            return true;
        } catch (UnsatisfiedLinkError | SecurityException e) {
            return false;
        }
    }

    /** Empty when it runs, "LOST" when the key that guards the paired devices is gone, else plain words. */
    static native String start(Context app, String dataDir, String receiveDir, String name, PortalVault vault,
                               Events events);

    static native String command(String json);

    static native void stop();

    /** Who gets the pictures of a watched screen ({@link PortalVideo}): its methods are called on engine threads. */
    static native void video(PortalVideo sink);

    /** Who shows this phone's screen to a computer that watches it: its methods are called on engine threads. */
    static native void show(PortalShow show);

    /** Who reaches this phone's own files for the file pages, before {@link #start}: its methods are called on engine threads. */
    static native void files(PortalOwnFiles files);

    /** Which app on which phone this is, before {@link #start}: own devices know it again after a reinstall by a hash. */
    static native void machine(String id, String install);

    /** One picture of this phone's screen, H.264 with start codes; a key picture carries its headers. */
    static native void shown(int watch, byte[] data, byte[] headers, long timeUs, boolean key, int width, int height);

    /** The owner or the system stopped it. */
    static native void unshown(int watch);

    /** This phone's small picture (a JPEG of at most 64 KB, empty takes it away): {@code Engine::set_wallpaper}. */
    static native void wallpaper(byte[] jpeg);

    /** Whether this phone is on a charger, and its charge from 0 to 100, or -1: {@code Engine::set_power}. */
    static native void power(boolean plugged, int charge);
}
