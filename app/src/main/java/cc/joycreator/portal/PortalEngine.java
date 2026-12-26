package cc.joycreator.portal;

/**
 * The seam between the room and whatever does the work: the stub today, the Rust engine through JNI later.
 * Same JSON as the bridge table in portal/SPEC.md. Which one runs is decided only in {@link PortalEngines}.
 */
public interface PortalEngine {

    /** Told each event as {@code {"name":..,"data":..}}, on any thread. */
    interface Listener {
        void onEvent(String json);
    }

    /**
     * Do one command, {@code {"cmd":..,"args":{..}}}, and answer {@code {"ok":true,"data":..}} or
     * {@code {"ok":false,"error":"plain words"}}. May block: never call it on the UI thread.
     */
    String command(String json);

    void addListener(Listener listener);

    void removeListener(Listener listener);
}
