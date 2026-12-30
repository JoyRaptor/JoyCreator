package com.fadcam.ui.faditor.ai;

/**
 * What happens to the person's AI key when it is saved, read and found left over, apart from Android: {@link AiKey} hands
 * in the phone's lock and its two shelves, a test hands in ones that fail (tools/jvm-harness/aikey).
 */
final class AiKeyRules {

    /** The phone's lock for a key. */
    interface Lock {
        /** The key locked away, or null when this phone cannot lock it. */
        String seal(String key);

        /** A locked key opened, or "" when it cannot be read here. */
        String open(String blob);
    }

    /** Where things lie between openings of the app. */
    interface Shelf {
        /** The locked key, or null when there is none. */
        String sealed();

        /** Keeps the locked key; null takes it away. */
        void keepSealed(String blob);

        /** A key an earlier build left unlocked, or null. */
        String plain();

        void dropPlain();

        /** Whether the person is still to be told that a key was not kept. */
        boolean owesTelling();

        void oweTelling(boolean owed);
    }

    private AiKeyRules() { }

    /** Saves {@code key}; empty clears it. False when it could not be locked away: it is then not kept at all. */
    static boolean set(Shelf shelf, Lock lock, String key) {
        shelf.dropPlain();
        if (key.isEmpty()) {
            shelf.keepSealed(null);
            return true;
        }
        String blob = lock.seal(key);
        shelf.keepSealed(blob);                 // null when it cannot be locked: then no key is kept, not even the one before
        shelf.oweTelling(blob == null);
        return blob != null;
    }

    /**
     * When the app starts, and before every read: a key an earlier build left unlocked is locked away, and the unlocked
     * one removed whether that worked or not. It was saved after whatever is locked, so it takes that one's place. Locked
     * first, removed second: stopped in between, the next start does it again and nothing is lost.
     */
    static void tidy(Shelf shelf, Lock lock) {
        String plain = shelf.plain();
        if (plain == null) return;
        if (!plain.isEmpty()) {
            String blob = lock.seal(plain);
            shelf.keepSealed(blob);
            if (blob == null) shelf.oweTelling(true);
        }
        shelf.dropPlain();
    }

    /** True once after a key was not kept: the person is told then. */
    static boolean takeOwed(Shelf shelf) {
        boolean owed = shelf.owesTelling();
        if (owed) shelf.oweTelling(false);
        return owed;
    }

    /** The saved key, or "" when none. */
    static String get(Shelf shelf, Lock lock) {
        tidy(shelf, lock);
        String blob = shelf.sealed();
        if (blob == null) return "";
        String key = lock.open(blob);
        if (key.isEmpty()) shelf.keepSealed(null);      // locked on another install: asked for again
        return key;
    }
}
