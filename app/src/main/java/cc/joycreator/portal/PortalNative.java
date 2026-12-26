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

    /** This phone's small picture (a JPEG of at most 64 KB, empty takes it away): {@code Engine::set_wallpaper}. */
    static native void wallpaper(byte[] jpeg);

    /** Whether this phone is on a charger, and its charge from 0 to 100, or -1: {@code Engine::set_power}. */
    static native void power(boolean plugged, int charge);
}
