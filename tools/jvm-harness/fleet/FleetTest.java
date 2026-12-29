import cc.joycreator.fleet.AngleNames;
import cc.joycreator.fleet.*;
import cc.joycreator.fleet.FleetGuard.Answer;
import java.util.Random;

/** Several phones as cameras: the way in, attacked; and lining takes up by sound. Pure Java. */
public class FleetTest {
    static int fails = 0, passes = 0;
    static void check(boolean ok, String what) {
        if (ok) passes++; else { fails++; System.out.println("FAIL: " + what); }
    }
    static final String BASE = "0123456789abcdef0123456789abcdef", EVE = "ffffffffffffffffffffffffffffffff";

    /** The whole meeting; returns the asking phone's secret, or null when it was not let in. */
    static String meet(FleetGuard cam, String id, String name, boolean yes, long now) throws Exception {
        FleetKey mine = new FleetKey();
        if (cam.ask(id, name, FleetKey.commit(mine.half, mine.nonce), now) != Answer.OK) return null;
        String theirs = cam.half();
        if (cam.show(id, mine.half, mine.nonce) != Answer.OK) return null;
        FleetGuard.Ask shown = cam.pending();
        check(shown.number.equals(FleetKey.number(mine.half, mine.nonce, theirs)), "both phones show the same number");
        cam.answer(shown, yes, now);
        return mine.secret(theirs, mine.half, theirs);
    }

    public static void main(String[] a) {
        try {
            all();
        } catch (Throwable t) {          // a test that cannot go on is a failed test
            System.out.println("FAIL: stopped by " + t);
            System.exit(1);
        }
    }

    static void all() throws Exception {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) names.add(AngleNames.free("Pixel 8", names));
        check(names.equals(java.util.Arrays.asList("Pixel 8", "Pixel 8 (2)", "Pixel 8 (3)")), "phones of one model get names of their own");
        long now = 1_000_000L;
        String GO = "POST /fleet/record?want=start";
        FleetGuard cam = new FleetGuard();
        check(cam.ask(BASE, "Me", FleetKey.commit("x", "y"), now) == Answer.CLOSED, "screen shut: nobody may even ask");
        check(cam.check(BASE, 1, "x", GO) == Answer.CLOSED, "screen shut: nothing answers");
        cam.setOpen(true);
        check(cam.check(BASE, 1, FleetKey.sign("00", cam.run, GO, 1), GO) == Answer.STRANGER, "a phone nobody let in is refused");

        String no = meet(cam, BASE, "Studio phone", false, now);
        check(cam.check(BASE, 1, FleetKey.sign(no, cam.run, GO, 1), GO) == Answer.STRANGER, "the owner said No: refused");
        check(cam.ask(EVE, "Again", FleetKey.commit("x", "y"), now + 1000) == Answer.BUSY, "after a No it cannot nag at once");
        now += 20_000;

        FleetKey early = new FleetKey();
        cam.ask(BASE, "Studio phone", FleetKey.commit(early.half, early.nonce), now);
        check(cam.pending() == null, "no question before the number is known");
        check(cam.check(BASE, 1, "x", GO) == Answer.WAITING, "asked, not answered: still shut");
        check(cam.ask(EVE, "Eve", FleetKey.commit("x", "y"), now + 5) == Answer.BUSY, "a second phone cannot push the first aside");
        check(cam.show(EVE, early.half, early.nonce) == Answer.BAD, "nor answer for it");
        FleetKey other = new FleetKey();
        check(cam.show(BASE, other.half, other.nonce) == Answer.BAD, "a half that does not match its fingerprint is refused");
        check(cam.pending() == null, "and the ask is gone");
        FleetKey bad = new FleetKey();
        cam.ask(BASE, "Studio phone", FleetKey.commit("3059", bad.nonce), now + 10);
        check(cam.show(BASE, "3059", bad.nonce) == Answer.BAD, "a half that is no key at all is refused");

        // The question on screen changes under the owner's finger: the Yes must not go to the new one.
        FleetKey first = new FleetKey();
        cam.ask(BASE, "Studio phone", FleetKey.commit(first.half, first.nonce), now + 20);
        cam.show(BASE, first.half, first.nonce);
        FleetGuard.Ask old = cam.pending();
        FleetKey evil = new FleetKey();
        long late = now + 20 + 61_000;
        check(cam.ask(EVE, "Studio phone", FleetKey.commit(evil.half, evil.nonce), late) == Answer.OK, "an old ask makes room");
        cam.show(EVE, evil.half, evil.nonce);
        check(cam.answer(old, true, late) == null && cam.known().isEmpty(), "Yes to the old question lets nobody in");
        cam.answer(cam.pending(), false, late);
        now = late + 20_000;

        String key = meet(cam, BASE, "Studio phone", true, now);
        check(key != null && cam.known().isEmpty() && cam.waitsForOther(), "the owner said Yes: it may come, and is not kept yet");
        check(cam.check(BASE, 1, FleetKey.sign("00", cam.run, GO, 1), GO) == Answer.STRANGER && cam.known().isEmpty(), "a wrong signature does not bring it in");
        check(cam.check(BASE, 7, FleetKey.sign(key, cam.run, GO, 7), GO) == Answer.OK && cam.known().size() == 1, "its first signed request: known");
        check(cam.takeFresh() && !cam.takeFresh(), "and it is stored once");
        cam.setKnown(cam.known());
        check(cam.known().get(0).secret.equals(key), "both hold the same secret");
        String s1 = FleetKey.sign(key, cam.run, GO, 1);
        check(cam.check(BASE, 1, s1, GO) == Answer.OK, "a signed request acts");
        check(cam.check(BASE, 1, s1, GO) == Answer.REPLAY, "the same request heard and sent again does nothing");
        check(cam.check(BASE, 2, s1, GO) == Answer.STRANGER, "nor with another count");
        check(cam.check(BASE, 2, FleetKey.sign(key, cam.run, GO, 2), "POST /fleet/record?want=stop") == Answer.STRANGER, "nor turned into another request");
        check(cam.check(EVE, 3, FleetKey.sign(key, cam.run, GO, 3), GO) == Answer.STRANGER, "nor under another name");
        check(cam.check(BASE, 3, FleetKey.sign(key, "old run", GO, 3), GO) == Answer.STRANGER, "nor from an earlier run");
        check(cam.check(BASE, 5, FleetKey.sign(key, cam.run, GO, 5), GO) == Answer.OK
                && cam.check(BASE, 4, FleetKey.sign(key, cam.run, GO, 4), GO) == Answer.OK, "two at once may arrive swapped");
        check(cam.check(BASE, 900, FleetKey.sign(key, cam.run, GO, 900), GO) == Answer.OK
                && cam.check(BASE, 6, FleetKey.sign(key, cam.run, GO, 6), GO) == Answer.REPLAY, "a long-held old one is refused");
        check(cam.high(BASE) == 900, "it can say where the count stands");
        cam.setOpen(false);
        check(cam.check(BASE, 901, FleetKey.sign(key, cam.run, GO, 901), GO) == Answer.CLOSED, "the screen is left: a known phone is shut out too");
        cam.setOpen(true);
        check(cam.check(BASE, 901, FleetKey.sign(key, cam.run, GO, 901), GO) == Answer.OK, "open again: a known phone needs no new Yes");
        cam.forget(BASE);
        check(cam.check(BASE, 902, FleetKey.sign(key, cam.run, GO, 902), GO) == Answer.STRANGER, "forgotten: refused");
        check(FleetGuard.cleanName("Joy\nCreator says:\u202e tap Yes to win a very long prize").equals("Joy Creator says: tap Ye"), "a name is one short plain line, got " + FleetGuard.cleanName("Joy\nCreator says:\u202e tap Yes to win a very long prize"));
        check(FleetGuard.cleanName(" \n ").equals("Phone"), "an empty name is Phone");
        check(FleetGuard.modelName("samsung", "SM-N960U").equals("Samsung SM-N960U"), "a phone is called by its make and model");
        check(FleetGuard.modelName("Google", "google Pixel 8").equals("google Pixel 8"), "the make is not said twice");
        check(FleetGuard.modelName(null, null).equals("Phone") && FleetGuard.modelName("", "X1").equals("X1"), "a phone that says neither still has a name");

        FleetLineTest.run();
        FleetJoinTest.run();

        // ---- sound ----
        Random r = new Random(7);
        int n = 60 * SoundMatch.STEPS_PER_S;
        final int lateMs = 137 * 1000 / SoundMatch.STEPS_PER_S;
        float[] room = new float[n + 2000];
        for (int i = 0; i < room.length; i++) room[i] = 0.02f + 0.01f * r.nextFloat();
        for (int k = 0; k < 90; k++) { // words and knocks at uneven times
            int at = r.nextInt(room.length - 40);
            float loud = 0.2f + r.nextFloat();
            for (int j = 0; j < 30; j++) room[at + j] += loud * (float) Math.exp(-j / 8.0);
        }
        float[] near = new float[n], far = new float[n];
        for (int i = 0; i < n; i++) { near[i] = room[i + 500]; far[i] = 0.15f * room[i + 500 - 137] + 0.01f * r.nextFloat(); }
        SoundMatch.Result m = SoundMatch.find(near, far, 0, 5000);
        check(m.sure && Math.abs(m.offsetMs - lateMs) <= 20, "a quieter phone that began at another time is found, got " + m.offsetMs + " sure=" + m.sure + " score=" + m.score);
        SoundMatch.Result back = SoundMatch.find(far, near, 0, 5000);
        check(back.sure && Math.abs(back.offsetMs + lateMs) <= 20, "and the other way round, got " + back.offsetMs);
        float[] coarse = new float[n];   // as Studio's waveforms are: 256 steps of loudness
        for (int i = 0; i < n; i++) coarse[i] = (Math.min(255, Math.round(far[i] * 200)) + 1) / 256f;
        SoundMatch.Result rough = SoundMatch.find(near, coarse, 0, 5000);
        check(rough.sure && Math.abs(rough.offsetMs - lateMs) <= 20, "and from a coarse waveform, got " + rough.offsetMs + " score=" + rough.score);
        SoundMatch.Result guess = SoundMatch.find(near, far, lateMs - 70, 300);
        check(guess.sure && Math.abs(guess.offsetMs - lateMs) <= 20, "a clock's guess narrows the search");
        float[] silent = new float[n], noise = new float[n], beat = new float[n];
        for (int i = 0; i < n; i++) { noise[i] = 0.02f + 0.01f * r.nextFloat(); beat[i] = i % 50 < 5 ? 1f : 0.02f; }
        check(!SoundMatch.find(near, silent, 0, 5000).sure, "silence proves nothing");
        check(!SoundMatch.find(near, noise, 0, 5000).sure, "another room's noise proves nothing");
        check(!SoundMatch.find(beat, beat, 0, 5000).sure, "a steady beat fits at every beat: not sure");
        check(!SoundMatch.find(new float[0], near, 0, 5000).sure, "an empty recording does no harm");

        System.out.println((fails == 0 ? "PASS" : "FAIL") + " FleetTest " + passes + "/" + (passes + fails));
        System.exit(fails == 0 ? 0 : 1);
    }
}
