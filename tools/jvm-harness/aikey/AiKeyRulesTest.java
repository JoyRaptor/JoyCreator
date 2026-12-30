package com.fadcam.ui.faditor.ai;

/**
 * The person's AI key is never kept unlocked (the REAL AiKeyRules, with a lock that works and one that fails): not when
 * it is saved, not when an earlier build left one behind, not when the app is stopped half way. Every key here is made up.
 */
public class AiKeyRulesTest {
    static int pass, fail;
    static void check(String what, boolean ok) { if (ok) { pass++; System.out.println("PASS  " + what); } else { fail++; System.out.println("FAIL  " + what); } }

    static final String KEY = "made-up-key-for-the-test", OLDER = "made-up-older-key";

    /** A lock that turns words round, or cannot lock at all. */
    static final class Lock implements AiKeyRules.Lock {
        boolean works = true;
        @Override public String seal(String key) { return works ? "locked:" + new StringBuilder(key).reverse() : null; }
        @Override public String open(String blob) {
            return works && blob.startsWith("locked:") ? new StringBuilder(blob.substring(7)).reverse().toString() : "";
        }
    }

    /** The two shelves, in memory; it can be stopped before the next thing it is asked to drop. */
    static final class Shelf implements AiKeyRules.Shelf {
        String sealed, plain;
        boolean owed, stopBeforeDrop;
        @Override public String sealed() { return sealed; }
        @Override public void keepSealed(String blob) { sealed = blob; }
        @Override public String plain() { return plain; }
        @Override public void keepPlain(String key) { plain = key; }
        @Override public void dropPlain() {
            if (stopBeforeDrop) { stopBeforeDrop = false; throw new IllegalStateException("the app was stopped here"); }
            plain = null;
        }
        @Override public boolean owesTelling() { return owed; }
        @Override public void oweTelling(boolean o) { owed = o; }
        boolean anywhere(String key) { return key.equals(plain) || (sealed != null && sealed.contains(key)); }
    }

    public static void main(String[] a) {
        Lock lock = new Lock();
        Shelf s = new Shelf();

        // a phone that can lock
        check("a key is kept locked", AiKeyRules.set(s, lock, KEY) && s.sealed != null && !s.sealed.contains(KEY));
        check("and never unlocked beside it", s.plain == null);
        check("it is read back", KEY.equals(AiKeyRules.get(s, lock)));
        check("nobody is owed a message", !AiKeyRules.takeOwed(s));
        check("empty clears it", AiKeyRules.set(s, lock, "") && s.sealed == null && s.plain == null && AiKeyRules.get(s, lock).isEmpty());

        // a phone that cannot lock: the key is not kept, and the person is told
        s = new Shelf(); lock.works = true; AiKeyRules.set(s, lock, OLDER); lock.works = false;
        check("a key that cannot be locked is reported as not kept", !AiKeyRules.set(s, lock, KEY));
        check("it is not kept unlocked", s.plain == null);
        check("it is nowhere on the shelves", !s.anywhere(KEY));
        check("the key it replaced does not stay in use", s.sealed == null);
        check("reading gives no key", AiKeyRules.get(s, lock).isEmpty());
        check("the person is told, once", AiKeyRules.takeOwed(s) && !AiKeyRules.takeOwed(s));

        // a key an earlier build left unlocked, on a phone that can lock
        s = new Shelf(); lock.works = true; s.plain = KEY;
        AiKeyRules.tidy(s, lock);
        check("at start a key left unlocked is locked away", s.sealed != null && !s.sealed.contains(KEY));
        check("and the unlocked one is gone", s.plain == null);
        check("it still works", KEY.equals(AiKeyRules.get(s, lock)));
        check("nobody is told anything", !AiKeyRules.takeOwed(s));

        // the same on a phone that cannot lock
        s = new Shelf(); lock.works = false; s.plain = KEY;
        AiKeyRules.tidy(s, lock);
        check("at start a key that cannot be locked is removed", s.plain == null && !s.anywhere(KEY));
        check("reading gives no key, so the person is asked again", AiKeyRules.get(s, lock).isEmpty());
        check("with the same message, once", AiKeyRules.takeOwed(s) && !AiKeyRules.takeOwed(s));

        // read before the start's tidying ran (another thread): the same rule
        s = new Shelf(); lock.works = false; s.plain = KEY;
        check("a read that finds one it cannot lock gives no key", AiKeyRules.get(s, lock).isEmpty());
        check("and removes it", s.plain == null && !s.anywhere(KEY));
        check("and the person is told", AiKeyRules.takeOwed(s));
        s = new Shelf(); lock.works = true; s.plain = KEY;
        check("a read that finds one it can lock gives it", KEY.equals(AiKeyRules.get(s, lock)) && s.plain == null && s.sealed != null);

        // the newer of two wins: an unlocked leftover was saved after whatever is locked
        s = new Shelf(); lock.works = true; AiKeyRules.set(s, lock, OLDER); s.plain = KEY;
        AiKeyRules.tidy(s, lock);
        check("a leftover replaces an older locked key", KEY.equals(AiKeyRules.get(s, lock)));

        // stopped half way: locked already, the unlocked one not yet dropped
        s = new Shelf(); lock.works = true; s.plain = KEY; s.stopBeforeDrop = true;
        try { AiKeyRules.tidy(s, lock); } catch (IllegalStateException stopped) { /* the app was stopped */ }
        check("stopped half way, the key is not lost", s.sealed != null || s.plain != null);
        AiKeyRules.tidy(s, lock);
        check("the next start finishes: locked, nothing unlocked, the key works", s.plain == null && KEY.equals(AiKeyRules.get(s, lock)));
        check("and nobody is told anything", !AiKeyRules.takeOwed(s));

        // nothing to do
        s = new Shelf(); lock.works = false;
        AiKeyRules.tidy(s, lock);
        check("no key at all: nothing happens and nobody is told", s.sealed == null && s.plain == null && !AiKeyRules.takeOwed(s));

        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
