package com.fadcam.vislab.packs;

import androidx.annotation.NonNull;

import java.util.HashSet;
import java.util.Set;

/**
 * Which pack elements the person turned on (W1-P038). Every element starts OFF. A switch is kept under the pack id, the
 * element id and the element's fingerprint, so a changed shader is a different key and is off again. Pure Java over a
 * small {@link Store} (the app keeps it in SharedPreferences; tests keep it in memory).
 */
public final class ElementSwitches {

    /** Where the keys live. */
    public interface Store {
        @NonNull Set<String> load();

        void save(@NonNull Set<String> keys);
    }

    private final Store store;
    private final Set<String> on;

    public ElementSwitches(@NonNull Store store) {
        this.store = store;
        this.on = new HashSet<>(store.load());
    }

    /** "packId|elementId|fingerprint". The bar never appears in a fingerprint (hex). */
    @NonNull
    public static String key(@NonNull String packId, @NonNull String localId, @NonNull String hash) {
        return packId + "|" + localId + "|" + hash;
    }

    public synchronized boolean isOn(@NonNull PackElement e) {
        return on.contains(e.switchKey());
    }

    /** Turn on (only after its test passed). Any earlier switch of the same element, for an older shader, is dropped. */
    public synchronized void turnOn(@NonNull PackElement e) {
        dropOlder(e);
        on.add(e.switchKey());
        store.save(new HashSet<>(on));
    }

    public synchronized void turnOff(@NonNull PackElement e) {
        dropOlder(e);
        on.remove(e.switchKey());
        store.save(new HashSet<>(on));
    }

    private void dropOlder(@NonNull PackElement e) {
        String head = e.packId + "|" + e.localId + "|";
        on.removeIf(k -> k.startsWith(head));
    }
}
