import com.fadcam.ui.faditor.motion.ShownClip;
import com.fadcam.ui.faditor.motion.ShownClip.Piece;

import java.util.ArrayList;
import java.util.List;

/**
 * STU-looklag: the look goes with the picture on the screen, not with the player's clock. A player is played here frame by frame: it hands
 * each over, the screen shows it {@code lag} ms later, and at every moment the clip named for the texture must be the one it came from.
 */
public final class ShownClipTest {
    private static int passed, failed;

    private static void check(boolean ok, String what) {
        if (ok) passed++; else { failed++; System.out.println("FAIL " + what); }
    }

    private record Shown(long releaseNs, int piece, long handedMs) {}

    /** What the decoder's times count on after a cut. */
    private enum Clock { OWN, RUNS_ON }

    private static final class Play {
        final List<Piece> film = new ArrayList<>();
        final ShownClip clip = new ShownClip();
        final List<Shown> handed = new ArrayList<>();
        Clock clock = Clock.OWN;
        double speed = 1, perFrameUs = 1_000_000 / 30.0;
        /** The player's piece is told this much after its first frame was handed over. */
        long toldLateMs = 20;
        /** Pieces whose frames the decoder loses: all (1), or all but the first half (0.5). */
        final java.util.Map<Integer, Double> lost = new java.util.HashMap<>();
        long now = 1000, release = 5_000_000;

        Play piece(String id, long fromMs, long toMs) { film.add(new Piece(id, fromMs * 1000, toMs * 1000)); return this; }

        void run(int from, int to) {
            long runUs = 0;
            for (int i = from; i <= to; i++) {
                Piece p = film.get(i);
                long told = now + toldLateMs;
                boolean said = i == from;
                long first = (long) (Math.ceil(p.startUs() / perFrameUs - 0.001) * perFrameUs);
                double lose = lost.getOrDefault(i, 0.0);
                for (int f = 0; first + (long) (f * perFrameUs) < p.endUs(); f++) {
                    long own = first + (long) (f * perFrameUs);
                    if (!said && now >= told) { clip.player(i, now); said = true; }
                    if (own < p.startUs() + (1 - lose) * (p.endUs() - p.startUs())) {
                        release += 33_000_000;
                        clip.frame(release, clock == Clock.OWN || i == from ? own : own - p.startUs() + runUs, now);
                        handed.add(new Shown(release, i, now));
                    }
                    now += Math.max(1, Math.round(perFrameUs / 1000 / speed));
                }
                if (!said) clip.player(i, now);
                runUs = (i == from || clock == Clock.OWN ? p.endUs() : runUs + p.endUs() - p.startUs());
            }
        }

        /** Each of the newest frames names its own clip, asked with the editor already at the film's last. */
        int wrong(int newest) {
            int n = 0;
            for (Shown s : handed.subList(Math.max(0, handed.size() - newest), handed.size())) {
                if (!film.get(s.piece).clipId().equals(clip.of(s.releaseNs))) n++;
            }
            return n;
        }
    }

    /** Played whole, asked after every piece, while the newest 30 frames (a second) can still be on their way to the screen. */
    private static void plays(String name, Play p) {
        for (Clock c : Clock.values()) for (int upTo = 0; upTo < p.film.size(); upTo++) {
            Play q = new Play();
            q.film.addAll(p.film);
            q.speed = p.speed;
            q.perFrameUs = p.perFrameUs;
            q.toldLateMs = p.toldLateMs;
            q.clock = c;
            q.clip.film(q.film);
            q.clip.seek(0, q.now);
            q.run(0, upTo);
            int wrong = q.wrong(30);
            check(wrong == 0, name + ", clock " + c + ", up to piece " + (upTo + 1) + ": " + wrong + " of 30 frames get another clip's look");
        }
    }
    public static void main(String[] args) {
        plays("two films", new Play().piece("a", 0, 2000).piece("b", 0, 2000));
        plays("two films, trimmed", new Play().piece("a", 700, 2000).piece("b", 1300, 2600));
        plays("one film split in two, no gap", new Play().piece("a", 0, 1500).piece("b", 1500, 3000));
        plays("one recording, half a second taken out", new Play().piece("a", 0, 1500).piece("b", 2000, 4000));
        plays("the second begins inside the first", new Play().piece("a", 0, 2000).piece("b", 900, 2500));
        plays("the second lies inside the first", new Play().piece("a", 0, 2000).piece("b", 900, 1500).piece("c", 0, 1000));
        plays("the same piece twice", new Play().piece("a", 500, 1500).piece("b", 500, 1500).piece("c", 500, 1500));
        plays("a cut between two frames", new Play().piece("a", 0, 1517).piece("b", 1517, 3011));
        plays("clips shorter than the lag", new Play().piece("a", 0, 2000).piece("b", 0, 200).piece("c", 400, 600).piece("d", 0, 1000));
        plays("a looped clip", new Play().piece("a", 0, 1000).piece("a", 0, 1000).piece("a", 0, 400).piece("b", 0, 1000));
        plays("there and back", new Play().piece("a", 0, 1000).piece("a", 3000, 4000).piece("a", 0, 1000).piece("b", 0, 1000));
        plays("backwards, a file of its own", new Play().piece("a", 0, 1000).piece("b", 2500, 3500).piece("c", 0, 1000));
        Play fast = new Play().piece("a", 0, 3000).piece("b", 500, 3500);
        fast.speed = 3;
        plays("sped up", fast);
        Play slow = new Play().piece("a", 0, 1000).piece("b", 300, 1300);
        slow.speed = 0.25;
        plays("slowed down", slow);
        Play sixty = new Play().piece("a", 0, 1000).piece("b", 1000, 2000);
        sixty.perFrameUs = 1_000_000 / 59.94;
        plays("59.94 pictures a second, split without a gap", sixty);
        Play early = new Play().piece("a", 0, 1500).piece("b", 1500, 3000);
        early.toldLateMs = 250;
        plays("the player's piece is told late", early);

        // a clip that lost every picture is passed over, and the one after it gets its own look
        Play none = new Play().piece("a", 0, 1000).piece("b", 4000, 5000).piece("c", 0, 1000);
        none.lost.put(1, 1.0);
        none.clip.film(none.film);
        none.clip.seek(0, none.now);
        none.run(0, 2);
        check(none.wrong(20) == 0, "a clip without pictures is passed over: " + none.wrong(20) + " of 20 wrong");

        // the first lost its end, the second lies inside it: the times alone cannot tell; the player's piece does, after a moment
        Play hidden = new Play().piece("a", 0, 2000).piece("b", 1500, 1950).piece("c", 0, 2000);
        hidden.lost.put(0, 0.5);
        hidden.clip.film(hidden.film);
        hidden.clip.seek(0, hidden.now);
        hidden.run(0, 1);
        check(hidden.wrong(2) == 0, "a cut the times do not show is known by the player's piece after 0.3 s");
        hidden.now += 1;
        hidden.run(2, 2);
        check(hidden.wrong(20) == 0, "and the piece after it is right again");

        // the look, with the screen behind
        Play lag = new Play().piece("a", 0, 2000).piece("b", 0, 2000);
        lag.clip.film(lag.film);
        lag.clip.seek(0, lag.now);
        lag.run(0, 0);
        long lastOfA = lag.release, then = lag.now;
        check(lag.clip.look("b", lastOfA, then + 100).equals("a"), "the editor is over the cut, the picture is not: the old look stays");
        check(lag.clip.look("b", lastOfA, then + 5000).equals("b"), "the next clip's first picture never comes: its look goes on");
        check(lag.clip.look("b", lastOfA, then + 1000).equals("b"), "and that within a second");
        check(lag.clip.look("a", lastOfA, then + 100).equals("a"), "within one clip: at once");
        check(lag.clip.look("b", 42, then + 100).equals("b"), "a picture nobody told of: at once, as today");
        lag.clip.player(1, lag.now);
        lag.clip.frame(lag.release + 33_000_000, 0, lag.now);
        check(lag.clip.look("b", lastOfA, lag.now + 2000).equals("a"), "the next picture is on its way and the screen two seconds behind: the old look stays");
        check(lag.clip.look("b", lag.release + 33_000_000, lag.now + 2000).equals("b"), "it stands: its look");
        check(lag.clip.look("b", lastOfA, lag.now + 9000).equals("b"), "handed over and never shown: not for ever");

        // back over the cut while it plays
        Play back = new Play().piece("a", 0, 2000).piece("b", 0, 2000);
        back.clip.film(back.film);
        back.clip.seek(0, back.now);
        back.run(0, 1);
        long old = back.release;
        back.clip.seek(0, back.now);
        check(back.clip.of(old) == null, "after a seek the pictures from before it are not known");
        check(back.clip.look("a", old, back.now).equals("a"), "so the look is the editor's at once");
        back.handed.clear();
        back.run(0, 1);
        check(back.wrong(30) == 0, "played over the cut again: " + back.wrong(30) + " wrong");

        // a seek into the middle of a piece, and one into a loop's second round
        Play mid = new Play().piece("a", 0, 1000).piece("a", 0, 1000).piece("b", 0, 1000);
        mid.clip.film(mid.film);
        mid.clip.seek(1, mid.now);
        mid.run(1, 2);
        check(mid.wrong(30) == 0, "from a loop's second round over the cut");

        // a frame from before the seek comes right after it
        Play stale = new Play().piece("a", 0, 2000).piece("b", 0, 2000);
        stale.clip.film(stale.film);
        stale.clip.seek(0, stale.now);
        stale.run(0, 0);
        stale.clip.seek(0, stale.now);
        stale.clip.frame(1, 1_900_000, stale.now + 5);
        stale.clip.frame(2, 1_933_000, stale.now + 20);
        stale.now += 60;
        stale.handed.clear();
        stale.run(0, 0);
        check(stale.wrong(60) == 0, "two old frames after a seek begin no new clip: " + stale.wrong(60) + " of 60 wrong");

        // a picture stands long after its frame is out of the list: many frames went where nobody sees them
        Play held = new Play().piece("a", 0, 2000).piece("b", 0, 4000);
        held.clip.film(held.film);
        held.clip.seek(0, held.now);
        held.run(0, 0);
        long stands = held.release;
        check("a".equals(held.clip.of(stands)), "the picture on the screen is known");
        held.clip.player(1, held.now);
        for (int f = 0; f < 100; f++) held.clip.frame(++held.release, f * 33_333L, held.now += 33);
        check(held.clip.look("b", stands, held.now).equals("a"), "and still is, a hundred frames on");

        // a still has no frames: played over, and begun on
        for (int from = 0; from < 2; from++) {
            Play photo = new Play().piece("a", 0, 1000);
            photo.film.add(new Piece("photo", 0, Long.MIN_VALUE));
            photo.piece("b", 0, 1000);
            photo.clip.film(photo.film);
            photo.clip.seek(from, photo.now);
            if (from == 0) photo.run(0, 0);
            photo.clip.player(1, photo.now);
            photo.now += 3000;
            photo.handed.clear();
            photo.run(2, 2);
            check(photo.wrong(30) == 0, "over a photo, begun at piece " + (from + 1) + ": " + photo.wrong(30) + " of 30 wrong");
        }

        // nothing to go by
        ShownClip empty = new ShownClip();
        empty.frame(1, 0, 1);
        check(empty.look("x", 1, 1).equals("x"), "no film laid: the editor's look");

        System.out.println("ShownClipTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}
