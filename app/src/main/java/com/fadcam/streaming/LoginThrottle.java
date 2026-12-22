package com.fadcam.streaming;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Slows down guessing of the Remote pairing code (B3, 11-15). A six-digit code is a million guesses; after five wrong
 * tries one address must wait, 30 seconds at first and doubling with every further miss, up to 15 minutes. A right
 * answer clears that address.
 *
 * <p>12-22: one device can take many addresses, so all strangers also share one count. After {@link #SHARED_TRIES}
 * misses between them, every address that never signed in waits as well. Someone who signed in before is not held up.
 * Plain Java, no Android, so the JVM harness can test it.
 */
public final class LoginThrottle {

    static final int FREE_TRIES = 5;
    static final int SHARED_TRIES = 20;
    static final long FIRST_WAIT_MS = 30_000L;
    static final long MAX_WAIT_MS = 15 * 60_000L;

    private static final class Entry {
        int misses;
        long lockedUntil;

        void miss(int free, long nowMs) {
            misses++;
            if (misses >= free) {
                long wait = FIRST_WAIT_MS << Math.min(misses - free, 10);
                lockedUntil = nowMs + Math.min(wait, MAX_WAIT_MS);
            }
        }
    }

    private final Map<String, Entry> byAddress = new HashMap<>();
    private final Set<String> known = new HashSet<>();
    private Entry strangers = new Entry();

    /** Milliseconds this address must still wait before it may try again; 0 when it may try now. */
    public synchronized long waitMs(String address, long nowMs) {
        Entry e = byAddress.get(key(address));
        long own = e == null ? 0L : e.lockedUntil - nowMs;
        long shared = known.contains(key(address)) ? 0L : strangers.lockedUntil - nowMs;
        return Math.max(0L, Math.max(own, shared));
    }

    /** A wrong code from this address. */
    public synchronized void failed(String address, long nowMs) {
        String k = key(address);
        Entry e = byAddress.get(k);
        if (e == null) {
            e = new Entry();
            byAddress.put(k, e);
        }
        e.miss(FREE_TRIES, nowMs);
        if (!known.contains(k)) strangers.miss(SHARED_TRIES, nowMs);
    }

    /** The right code from this address: forget its misses. */
    public synchronized void succeeded(String address) {
        byAddress.remove(key(address));
        known.add(key(address));
    }

    /** A new code was made on the phone: earlier guesses are worth nothing, and nobody is known any more. */
    public synchronized void reset() {
        byAddress.clear();
        known.clear();
        strangers = new Entry();
    }

    private static String key(String address) {
        return address == null ? "?" : address;
    }
}
