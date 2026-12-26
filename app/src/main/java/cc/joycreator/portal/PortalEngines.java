package cc.joycreator.portal;

import androidx.annotation.NonNull;

/** The one place the engine is picked. Put the JNI engine here when it arrives. */
final class PortalEngines {

    private static PortalEngine engine;

    private PortalEngines() { }

    /** One engine for the whole process, so the room and Share see the same jobs. */
    @NonNull
    static synchronized PortalEngine get() {
        if (engine == null) engine = new StubPortalEngine();
        return engine;
    }
}
