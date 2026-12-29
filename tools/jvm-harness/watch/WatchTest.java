import cc.joycreator.watch.Movement;
import cc.joycreator.watch.StartStop;
import cc.joycreator.watch.Thing;
import cc.joycreator.watch.Watcher;
import cc.joycreator.watch.WatchScenes;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

/** The take that waits for movement: what makes it begin and what does not, and how long it goes on. */
public final class WatchTest {
    private static final List<Thing> NOBODY = Collections.emptyList();
    /** "The camera is knocked" among the sixteen scenes, and how often each knock is drawn. */
    private static final int KNOCKED = 11, DRAWINGS = 12;
    private static int bad;

    private static synchronized void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    public static void main(String[] a) {
        scenes();
        people();
        staying();
        waiting();
        pictures();
        things();
        System.out.println(bad == 0 ? "watch: ok" : "watch: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    /** Every scene three times, as the settings come out of the box and at the most easily; then the camera moved, in every way. */
    private static void scenes() {
        IntStream.range(0, WatchScenes.ALL.length).parallel().forEach(k -> {
            String name = WatchScenes.ALL[k][0];
            boolean want = WatchScenes.ALL[k][1].equals("1");
            int begun = 0, easily = 0, late = 0;
            for (int seed = 1; seed <= 3; seed++) {
                int[] at = begins(new WatchScenes(k, seed));
                if (at[0] >= 0) begun++;
                if (at[1] >= 0) easily++;
                if (at[0] > (WatchScenes.FROM + 1.5) * WatchScenes.FPS || at[0] >= 0 && at[0] < WatchScenes.FROM * WatchScenes.FPS) late++;
            }
            if (want) check(name + ": a take begins, within a second and a half (" + begun + " of 3)", begun == 3 && late == 0);
            else check(name + ": no take begins (" + begun + ", at 95 " + easily + ")", begun + easily == 0);
        });
        knocks();
    }

    /** The look at which a take begins in this scene, or -1: as the settings come out of the box, and at the most easily. */
    private static int[] begins(WatchScenes scene) {
        Movement movement = new Movement();
        Watcher usual = new Watcher(), easy = new Watcher();
        int[] at = {-1, -1};
        for (int i = 0; i < 24 * WatchScenes.FPS; i++) {
            long now = 5000 + i * 1000L / WatchScenes.FPS;
            Movement.Look look = movement.look(ByteBuffer.wrap(scene.look(i)), WatchScenes.W, WatchScenes.H, WatchScenes.W, 1, now);
            if (usual.look(look, NOBODY, now, 80, 220, 10000) == StartStop.Say.START && at[0] < 0) at[0] = i;
            if (easy.look(look, NOBODY, now, 95, 220, 10000) == StartStop.Say.START && at[1] < 0) at[1] = i;
        }
        return at;
    }

    /**
     * The camera itself is moved, in every way drawn, twelve drawings each: no take, not even at the most easily. And somebody
     * who walks by while it is knocked is filmed all the same, two seconds after the knocking is over at the latest.
     */
    private static void knocks() {
        int more = WatchScenes.KNOCKS.length;
        IntStream.range(0, more + 1).parallel().forEach(k -> {
            String name = k == more ? WatchScenes.ALL[KNOCKED][0] : WatchScenes.KNOCKS[k][0];
            boolean want = k < more && WatchScenes.KNOCKS[k][1].equals("1");
            int begun = 0, easily = 0, early = 0, latest = -1;
            for (int seed = 1; seed <= DRAWINGS; seed++) {
                int[] at = begins(k == more ? new WatchScenes(KNOCKED, seed) : WatchScenes.knock(k, seed));
                if (at[0] >= 0) begun++;
                if (at[1] >= 0) easily++;
                if (at[0] >= 0 && at[0] < WatchScenes.FROM * WatchScenes.FPS) early++;
                latest = Math.max(latest, at[0]);
            }
            String when = latest < 0 ? "" : ", the latest " + Math.round((latest / (float) WatchScenes.FPS - WatchScenes.FROM) * 10) / 10f + " s in";
            if (want) check(name + ": a take begins by second 4.5 of it (" + begun + " of " + DRAWINGS + when + ")", begun == DRAWINGS && early == 0 && latest <= (WatchScenes.FROM + 4.5) * WatchScenes.FPS);
            else check(name + ", " + DRAWINGS + " drawings: no take begins (" + begun + ", at 95 " + easily + ")", begun + easily == 0);
        });
    }

    private static void people() {
        Movement.Look still = new Movement.Look(), little = new Movement.Look(), knocked = new Movement.Look();
        little.level = 0.05f;
        knocked.all = true;
        List<Thing> person = Collections.singletonList(new Thing("person", 0.7f, 0.5f, 0.5f, 0.2f, 0.6f));
        List<Thing> perhaps = Collections.singletonList(new Thing("person", 0.4f, 0.5f, 0.5f, 0.2f, 0.6f));
        List<Thing> dog = Collections.singletonList(new Thing("dog", 0.9f, 0.5f, 0.5f, 0.2f, 0.3f));
        check("a person who hardly moves is filmed", begins(little, person));
        check("a hardly moving nothing is not", !begins(little, NOBODY));
        check("nor something that is perhaps a person", !begins(little, perhaps));
        check("nor a dog asleep", !begins(little, dog));
        check("a photo of a person on the wall is not filmed", !begins(still, person));
        check("nor when the camera is knocked", !begins(knocked, person));
        Movement.Look thing = new Movement.Look();
        thing.level = 0.6f;
        Watcher w = new Watcher();
        boolean begun = false;
        for (int i = 0; i < 12; i++) begun |= w.look(i == 0 ? thing : knocked, NOBODY, 1000 + i * 166, 80, 220, 10000) == StartStop.Say.START;
        check("what looked like a thing the moment before the whole picture moved begins no take", !begun);
        w = new Watcher();
        int said = 0;
        for (int i = 0; i < 12; i++) if (w.look(i < 4 ? thing : knocked, NOBODY, 1000 + i * 166, 80, 220, 10000) != StartStop.Say.NOTHING) said++;
        check("a take that runs is not ended by a knock", said == 1 && w.stage() != StartStop.Stage.WAITING);
        for (int e = 0; e <= 100; e++) if (Watcher.hold(e) > Watcher.start(e)) check("at " + e + " a take could begin and not go on", false);
        check("more easily means less is needed", Watcher.start(95) < Watcher.start(50) && Watcher.hold(95) < Watcher.hold(50));
    }

    /**
     * A visit, six looks a second. Each stretch is seconds and what is seen: {@code m} a person who moves, {@code p} a person who
     * does not, {@code e} a person who does not while something else moves in a corner, {@code x} only that, {@code -} nothing.
     * Back come the seconds of start (+) and stop (-). The take goes on 10 s after the last movement.
     */
    private static String visit(boolean keep, String stretches) {
        Movement.Look still = new Movement.Look(), moves = new Movement.Look(), corner = new Movement.Look();
        moves.level = corner.level = 0.6f;
        moves.where[22 * Movement.ACROSS + 40] = (byte) 200;
        corner.x = corner.y = 0.05f;
        corner.where[2 * Movement.ACROSS + 2] = (byte) 200;
        List<Thing> person = Collections.singletonList(new Thing("person", 0.75f, 0.5f, 0.5f, 0.2f, 0.6f));
        Watcher w = new Watcher();
        w.keepWhilePerson(keep);
        StringBuilder out = new StringBuilder();
        int i = 0;
        for (String stretch : stretches.split(" ")) {
            char c = stretch.charAt(stretch.length() - 1);
            for (int end = i + 6 * Integer.parseInt(stretch.substring(0, stretch.length() - 1)); i < end; i++) {
                StartStop.Say say = w.look(c == 'm' ? moves : c == 'e' || c == 'x' ? corner : still, c == '-' || c == 'x' ? NOBODY : person, 100000 + i * 1000L / 6, 80, 220, 10000);
                if (say != StartStop.Say.NOTHING) out.append(say == StartStop.Say.START ? "+" : "-").append(Math.round(i / 0.6f) / 10f).append(' ');
            }
        }
        return out.toString().trim();
    }

    /** A person in view keeps a running take going; never begins one; and not for ever. */
    private static void staying() {
        String sits = "2m 60p 2m 30-";
        check("somebody comes in, sits still for a minute and leaves: one take, to 10 s after they left (" + visit(true, sits) + ")", visit(true, sits).equals("+0.3 -74.5"));
        check("with that switched off, it is as it was: two takes (" + visit(false, sits) + ")", visit(false, sits).equals("+0.3 -12.5 +62.3 -74.5"));
        check("a portrait on the wall begins no take, in ten minutes (" + visit(true, "600p") + ")", visit(true, "600p").isEmpty());
        check("a portrait does not hold a take that something else began (" + visit(true, "2e 60p") + ")", visit(true, "2e 60p").equals(visit(false, "2e 60p")) && !visit(true, "2e 60p").isEmpty());
        check("the person is no longer seen, nothing moved: the take ends 10 s later (" + visit(true, "2m 20p 30-") + ")", visit(true, "2m 20p 30-").equals("+0.3 -32.0"));
        float[] on = stands(true), off = stands(false);
        check("drawn: somebody comes in and stands still till second 20, the finder sees them: the take goes on till 10 s after they are gone (stops at " + Math.round(on[0] * 10) / 10f + " s; switched off at " + Math.round(off[0] * 10) / 10f + " s, 10 s after they stood still)",
                on[1] == 3 && on[0] >= WatchScenes.TO + 9.5f && on[0] <= WatchScenes.TO + 11 && off[1] == 3 && off[0] > 22.5f && off[0] < 24);
        String stays = "2m 600p";
        long limit = Watcher.PERSON_STILL_MS / 1000;
        check("a figure carried in that never moves again holds the take " + limit + " s, not for ever (" + visit(true, stays) + ")", visit(true, stays).equals("+0.3 -" + (limit + 11.8f)));
        check("and movement elsewhere does not make that longer (" + visit(true, "2m 100p 2x 400p") + ")", visit(true, "2m 100p 2x 400p").equals("+0.3 -" + (limit + 11.8f)));
        check("a person who stirs now and then is filmed on (" + visit(true, "2m 100p 1m 100p 1m 100p 2m 30-") + ")", visit(true, "2m 100p 1m 100p 1m 100p 2m 30-").equals("+0.3 -316.5"));
    }

    /**
     * The drawn scene where somebody comes in, stands still from second 13 and is gone at second 20, with a finder that is
     * right: when the take stops, in seconds, the earliest of three drawings; and how many takes there were in all.
     */
    private static float[] stands(boolean keep) {
        float earliest = 99, takes = 0;
        for (int seed = 1; seed <= 3; seed++) {
            WatchScenes scene = new WatchScenes(8, seed);
            Movement movement = new Movement();
            Watcher w = new Watcher();
            w.keepWhilePerson(keep);
            for (int i = 0; i < 40 * WatchScenes.FPS; i++) {
                long now = 5000 + i * 1000L / WatchScenes.FPS;
                float t = i / (float) WatchScenes.FPS, e = t - WatchScenes.FROM;
                List<Thing> seen = t >= WatchScenes.FROM && t < WatchScenes.TO
                        ? Collections.singletonList(new Thing("person", 0.75f, Math.min(150, 20 + e * 50) / WatchScenes.W, 100f / WatchScenes.H, 34f / WatchScenes.W, 110f / WatchScenes.H)) : NOBODY;
                StartStop.Say say = w.look(movement.look(ByteBuffer.wrap(scene.look(i)), WatchScenes.W, WatchScenes.H, WatchScenes.W, 1, now), seen, now, 80, 220, 10000);
                if (say == StartStop.Say.START) takes++;
                if (say == StartStop.Say.STOP) earliest = Math.min(earliest, t);
            }
        }
        return new float[]{earliest, takes};
    }

    private static boolean begins(Movement.Look look, List<Thing> things) {
        Watcher w = new Watcher();
        for (int i = 0; i < 60; i++) if (w.look(look, things, 1000 + i * 166, 80, 220, 10000) == StartStop.Say.START) return true;
        return false;
    }

    /** {@code levels}: one look every 200 ms, 1 something moves, 0 nothing; back come the times of start and stop. */
    private static String run(String levels, int lastMs, int tailMs) {
        StartStop s = new StartStop();
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < levels.length(); i++) {
            StartStop.Say say = s.look(levels.charAt(i) == '1' ? 1 : 0, 10000 + i * 200L, 0.5f, 0.4f, lastMs, tailMs);
            if (say != StartStop.Say.NOTHING) out.append(say == StartStop.Say.START ? "+" : "-").append(i * 200).append(' ');
        }
        return out.toString().trim();
    }

    private static String s(char c, int n) {
        char[] all = new char[n];
        Arrays.fill(all, c);
        return new String(all);
    }

    private static void waiting() {
        check("one look is not enough", run("1" + s('0', 40), 220, 2000).isEmpty());
        check("what lasts begins a take", run("0111", 220, 2000).equals("+600"));
        check("with no wait set, the second look does", run("011", 0, 2000).equals("+400"));
        check("a gap under a second is no gap", run("1" + s('0', 4) + "1", 900, 2000).equals("+1000"));
        check("a longer one is", run("1" + s('0', 7) + "111", 500, 2000).isEmpty());
        check("it goes on for as long as set after the last movement", run("111" + s('1', 20) + s('0', 40), 220, 4000).equals("+400 -8600"));
        check("movement in that time keeps it going", run("111" + s('1', 20) + s('0', 15) + "1" + s('0', 30), 220, 4000).equals("+400 -11800"));
        check("no take is shorter than two and a half seconds", run("111" + s('0', 40), 220, 0).equals("+400 -3000"));
        check("then it rests a moment", run("111" + s('0', 13) + s('1', 20), 220, 0).startsWith("+400 -3000 +5"));
        StartStop s = new StartStop();
        for (int i = 0; i < 5; i++) s.look(1, 1000 + i * 200, 0.5f, 0.4f, 220, 4000);
        check("it says that it films", s.stage() == StartStop.Stage.FILMING);
        s.look(0, 2200, 0.5f, 0.4f, 220, 4000);
        check("and that it films on", s.stage() == StartStop.Stage.TAIL);
        s.forget();
        check("and waits again when told to forget", s.stage() == StartStop.Stage.WAITING);
    }

    /** A picture as cameras give it: lines longer than the picture, every second byte another thing's, the last line cut short. */
    private static void pictures() {
        WatchScenes plain = new WatchScenes(2, 1);
        Movement one = new Movement(), other = new Movement();
        boolean same = true, where = false;
        for (int i = 0; i < 80; i++) {
            byte[] p = plain.look(i);
            int row = WatchScenes.W * 2 + 64, w = WatchScenes.W, h = WatchScenes.H;
            byte[] wide = new byte[row * (h - 1) + (w - 1) * 2 + 1];
            Arrays.fill(wide, (byte) 77);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) wide[y * row + x * 2] = p[y * w + x];
            Movement.Look a = one.look(ByteBuffer.wrap(p), w, h, w, 1, 1000 + i * 166), b = other.look(ByteBuffer.wrap(wide), w, h, row, 2, 1000 + i * 166);
            same &= a.level == b.level && a.x == b.x;
            if (i == 75) where = Math.abs(a.x - (20 + 2.5 * 24) / 320) < 0.05 && a.share > 0.02 && a.share < 0.15;
        }
        check("how the camera lays out its lines makes no difference", same);
        check("it knows where it moves and how large it is", where);
        Movement tiny = new Movement();
        for (int i = 0; i < 5; i++) tiny.look(ByteBuffer.wrap(new byte[96 * 54]), 96, 54, 96, 1, i * 200);
        check("a tiny picture is looked at too", tiny.look(ByteBuffer.wrap(new byte[96 * 54]), 96, 54, 96, 1, 2000).level == 0);
    }

    private static void things() {
        Thing person = new Thing("person", 0.5f, 0, 0, 0.1f, 0.1f), car = new Thing("car", 0.8f, 0, 0, 0.1f, 0.1f);
        Thing larger = new Thing("cat", 0.8f, 0, 0, 0.3f, 0.3f), sign = new Thing("stop sign", 0.3f, 0, 0, 0.1f, 0.1f);
        check("kinds", person.kind.equals("PERSON") && car.kind.equals("VEHICLE") && larger.kind.equals("PET") && sign.kind.equals("OBJECT"));
        check("the surest comes first, of two alike the larger", Thing.first(Arrays.asList(person, car, larger, sign)) == larger);
        check("nothing has no first", Thing.first(NOBODY) == null && Thing.person(NOBODY) == 0);
        check("how sure of a person", Thing.person(Arrays.asList(car, person)) == 0.5f);
    }
}
