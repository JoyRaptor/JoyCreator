package cc.joycreator.fleet;

import java.security.GeneralSecurityException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * The camera phone's side of the door (REM-fleet): who may use this phone as a camera, and when.
 *
 * <p>The rules: nothing answers unless its owner has the "Join as a camera" screen open; a phone it has not met has to
 * ask, and only the owner's Yes on THIS phone lets it in; every request after that is signed and counts once. The Yes
 * holds for that one ask and its minute: the phone is kept once its first signed request comes, which it sends when its
 * own owner has said Yes too. Leaving the screen shuts the door again, for known phones too. Plain Java for the JVM harness.
 */
public final class FleetGuard {

    public enum Answer { OK, CLOSED, BUSY, BAD, WAITING, STRANGER, REPLAY }

    /** A phone that was let in. */
    public static final class Known {
        public final String id, name, secret;

        public Known(String id, String name, String secret) {
            this.id = id;
            this.name = name;
            this.secret = secret;
        }
    }

    /** A phone asking to be let in. */
    public static final class Ask {
        public final String id, name;
        final String commit;
        final FleetKey key;
        final long at;
        /** The four figures, once the asking phone has shown its half; null before. */
        public String number;
        String secret;

        Ask(String id, String name, String commit, FleetKey key, long at) {
            this.id = id;
            this.name = name;
            this.commit = commit;
            this.key = key;
            this.at = at;
        }
    }

    /** An ask nobody answered makes room for the next one after this long. */
    static final long ASK_MS = 60_000L;
    /** After a No, the same screen takes no new ask for this long, so a stranger cannot nag. */
    static final long REST_MS = 10_000L;
    /**
     * A Yes in this last part of the minute is not taken, on either phone: the other phone looks again only every so often,
     * and a Yes it can no longer look into would count on one phone and not on the other.
     */
    static final long LAST_MS = 2_000L;
    private static final int WINDOW = 256;

    private static final class Seen {
        long high;
        final TreeSet<Long> recent = new TreeSet<>();
    }

    /** This run's random word: part of every signature. */
    public final String run = FleetKey.randomId();
    private final Map<String, Known> known = new LinkedHashMap<>();
    private final Map<String, Seen> seen = new HashMap<>();
    private boolean open;
    private Ask ask;
    /** Its Yes was said here; it is kept once it comes back with the secret. */
    private Ask letIn;
    private boolean fresh;
    private long restUntil;

    public synchronized void setKnown(Iterable<Known> all) {
        known.clear();
        for (Known k : all) known.put(k.id, k);
    }

    public synchronized java.util.List<Known> known() {
        return new java.util.ArrayList<>(known.values());
    }

    /** The owner opened or left the "Join as a camera" screen. */
    public synchronized void setOpen(boolean open) {
        this.open = open;
        if (!open) ask = letIn = null;
    }

    public synchronized boolean isOpen() {
        return open;
    }

    /** Time moves on: a Yes whose phone did not come back within its minute is forgotten, and so is a question nobody answered. */
    public synchronized void tidy(long nowMs) {
        if (letIn != null && nowMs - letIn.at >= ASK_MS) letIn = null;
        if (ask != null && nowMs - ask.at >= ASK_MS) ask = null;
    }

    /** The owner said Yes here, and the other phone's Yes is still to come. */
    public synchronized boolean waitsForOther() {
        return letIn != null;
    }

    /** Whether a phone was kept since this was last asked: the caller stores {@link #known}. */
    public synchronized boolean takeFresh() {
        boolean was = fresh;
        fresh = false;
        return was;
    }

    /** A phone asks to be let in; {@link #pending} is then set. */
    public synchronized Answer ask(String id, String name, String commit, long nowMs) throws GeneralSecurityException {
        if (!open) return Answer.CLOSED;
        if (!isId(id) || commit == null || commit.length() != 64) return Answer.BAD;
        if (nowMs < restUntil || (ask != null && nowMs - ask.at < ASK_MS && !ask.id.equals(id))) return Answer.BUSY;
        tidy(nowMs);
        if (letIn != null && !letIn.id.equals(id)) return Answer.BUSY;
        letIn = null;
        ask = new Ask(id, cleanName(name), commit, new FleetKey(), nowMs);
        return Answer.OK;
    }

    /** The camera phone's half for the ask that is waiting. */
    public synchronized String half() {
        return ask == null ? null : ask.key.half;
    }

    /** The asking phone shows its half; now both phones can show the number. */
    public synchronized Answer show(String id, String half, String nonce) {
        if (!open) return Answer.CLOSED;
        if (ask == null || !ask.id.equals(id) || ask.number != null) return Answer.BAD;
        if (!FleetKey.commitHolds(ask.commit, half, nonce)) {
            ask = null;
            return Answer.BAD;
        }
        try {
            ask.secret = ask.key.secret(half, half, ask.key.half);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            ask = null;
            return Answer.BAD;
        }
        ask.number = FleetKey.number(half, nonce, ask.key.half);
        return Answer.OK;
    }

    /** The asking phone's owner said No, or left. It names its ask by the commit, and undoes that one, nothing older or kept. */
    public synchronized Answer refuse(String id, String commit) {
        if (!open) return Answer.CLOSED;
        if (ask != null && ask.id.equals(id) && ask.commit.equals(commit)) ask = null;
        else if (letIn != null && letIn.id.equals(id) && letIn.commit.equals(commit)) letIn = null;
        else return Answer.BAD;
        return Answer.OK;
    }

    /** The ask to put to the owner, or null. Only once its number is known. */
    public synchronized Ask pending() {
        return ask != null && ask.number != null ? ask : null;
    }

    /** The owner answered, about exactly the ask they were shown. Returns the phone that may come in now, or null. */
    public synchronized Known answer(Ask shown, boolean yes, long nowMs) {
        if (shown == null || ask != shown || !open) return null;
        // Too late to count on both phones. The question stays until its minute ends: the asking phone reads silence, not an answer.
        if (yes && nowMs - shown.at >= ASK_MS - LAST_MS) return null;
        ask = null;
        if (!yes) {
            restUntil = nowMs + REST_MS;
            return null;
        }
        letIn = shown;
        return new Known(shown.id, shown.name, shown.secret);
    }

    public synchronized void forget(String id) {
        if (letIn != null && letIn.id.equals(id)) letIn = null;
        known.remove(id);
        seen.remove(id);
    }

    /** Whether a signed request may act. */
    public synchronized Answer check(String id, long count, String sign, String what) {
        if (!open) return Answer.CLOSED;
        if (ask != null && ask.id.equals(id)) {
            // A phone that was kept before goes on as it was, on what was kept, while its new question waits.
            Known was = known.get(id);
            if (was == null || !FleetKey.same(sign, FleetKey.sign(was.secret, run, what, count))) return Answer.WAITING;
        }
        if (letIn != null && letIn.id.equals(id) && FleetKey.same(sign, FleetKey.sign(letIn.secret, run, what, count))) {
            known.put(id, new Known(id, letIn.name, letIn.secret));
            seen.remove(id);
            letIn = null;
            fresh = true;
        }
        Known k = id == null ? null : known.get(id);
        if (k == null) return Answer.STRANGER;
        if (!FleetKey.same(sign, FleetKey.sign(k.secret, run, what, count))) return Answer.STRANGER;
        Seen s = seen.get(id);
        if (s == null) {
            s = new Seen();
            seen.put(id, s);
        }
        if (count <= s.high - WINDOW || s.recent.contains(count)) return Answer.REPLAY;
        s.recent.add(count);
        s.high = Math.max(s.high, count);
        while (!s.recent.isEmpty() && s.recent.first() <= s.high - WINDOW) s.recent.pollFirst();
        return Answer.OK;
    }

    /** The highest count seen from a phone, so one that restarted knows where to go on. */
    public synchronized long high(String id) {
        Seen s = seen.get(id);
        return s == null ? 0L : s.high;
    }

    static boolean isId(String id) {
        return id != null && id.matches("[0-9a-f]{32}");
    }

    /** What a phone is called on the Wi-Fi: "Samsung SM-N960U". */
    public static String modelName(String make, String model) {
        String m = make == null ? "" : make.trim(), n = model == null ? "" : model.trim();
        if (m.isEmpty() || n.toLowerCase(java.util.Locale.ROOT).startsWith(m.toLowerCase(java.util.Locale.ROOT))) return cleanName(n);
        return cleanName(m.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + m.substring(1) + " " + n);
    }

    /** A name from another phone is shown to a person: one short line, nothing that could pose as our own words. */
    public static String cleanName(String name) {
        // Every kind of space, wide and no-break ones too, and everything that is not printed, is one plain space.
        String n = name == null ? "" : name.replaceAll("[\\p{C}\\p{Z}]+", " ").trim();
        if (n.length() > 24) n = n.substring(0, whole(n, 24)).trim();
        return n.isEmpty() ? "Phone" : n;
    }

    /**
     * How much of {@code s} fits in {@code most} chars without cutting through a letter: a picture letter is two chars, and
     * a letter with its accents, a hand with its colour and the two halves of a flag each stay together.
     */
    static int whole(String s, int most) {
        int fits = 0;
        for (int i = 0; i < s.length(); ) {
            int c = s.codePointAt(i), end = i + Character.charCount(c);
            if (flag(c) && end < s.length() && flag(s.codePointAt(end))) end += 2;
            while (end < s.length()) {
                int next = s.codePointAt(end);
                if (!joined(next)) break;
                end += Character.charCount(next);
            }
            if (end > most) break;
            fits = i = end;
        }
        return fits;
    }

    private static boolean flag(int c) {
        return c >= 0x1F1E6 && c <= 0x1F1FF;
    }

    /** Whether this belongs to the letter before it: an accent or other mark, or the colour of a hand or a face. */
    private static boolean joined(int c) {
        int kind = Character.getType(c);
        return kind == Character.NON_SPACING_MARK || kind == Character.ENCLOSING_MARK || kind == Character.COMBINING_SPACING_MARK
                || (c >= 0x1F3FB && c <= 0x1F3FF);
    }
}
