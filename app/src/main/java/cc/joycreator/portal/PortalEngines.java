package cc.joycreator.portal;

import android.content.Context;

import androidx.annotation.NonNull;

/** The one place the engine is picked: the real one when its library is in this build, else the pretend one. */
final class PortalEngines {

    private static PortalEngine engine;

    private PortalEngines() { }

    /** One engine for the whole process, so the room and Share see the same jobs. */
    @NonNull
    static synchronized PortalEngine get(@NonNull Context context) {
        if (engine == null) {
            engine = PortalNative.LOADED ? new RustPortalEngine(context) : new StubPortalEngine();
        }
        return engine;
    }
}
