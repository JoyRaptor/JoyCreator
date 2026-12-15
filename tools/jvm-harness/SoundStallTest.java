import com.fadcam.ui.faditor.player.SoundStall;

import java.util.Random;

/**
 * STU-8d (B-1, the buffering blip): when the picture's player stalls for a moment while it still means to play, the sound
 * lanes wait with it and go on from where they stopped. Before, every stall was taken for a pause: the lanes were parked
 * at the playhead's last tick (up to a tick behind the sound) and seeked again on the restart, heard as a skip each time
 * (the owner, 12-12: "the sound clip skips when the main clip is 1.5x").
 *
 * The editor's play/pause listener is walked here as a model: a film with one sound lane, random stalls, a user pause, a
 * scrub inside a stall and a seam. The lane's own position is followed millisecond by millisecond, and every place it
 * jumps (a park or a seek that moves it) is a skip. The old rule is the control. Source pins tie the model to the editor.
 *
 *   bash tools/jvm-harness/run-soundstall.sh
 */
public class SoundStallTest {
    static int pass = 0, fail = 0;

    static void check(String name, boolean ok) {
        if (ok) { pass++; System.out.println("ok   " + name); }
        else { fail++; System.out.println("FAIL " + name); }
    }

    /** The editor's listener and one sound lane covering the whole film, under the new rule or the old one. */
    static final class Film {
        final boolean newRule;
        long wall;             // ms
        long film;             // where the picture really is (ms)
        long head;             // the editor's playhead: follows the picture at each 50 ms tick while it plays
        boolean playing;       // the picture's player rolls
        boolean wantsToPlay;   // play-when-ready, and the user's last word was not a pause
        long lane;             // the lane's position (ms; in-point 0, lane starts at 0 on the timeline)
        boolean laneSounding;
        boolean stalled; long stallHead; boolean laneHeld;
        int skips; long worstSkip; long worstOffset;

        Film(boolean newRule) { this.newRule = newRule; }

        void moveLane(long to) {
            long jump = Math.abs(to - lane);
            if (jump > 0) { skips++; worstSkip = Math.max(worstSkip, jump); }
            lane = to;
        }

        void play() { wantsToPlay = true; roll(true); }

        /** Time passes: the picture and a sounding lane move on together; the tick moves the playhead every 50 ms. */
        void run(long ms) {
            for (long i = 0; i < ms; i++) {
                wall++;
                if (playing) { film++; if (laneSounding) lane++; }
                if (playing && wall % 50 == 0) head = film;
                if (laneSounding) worstOffset = Math.max(worstOffset, Math.abs(lane - film));
            }
        }

        /** The player reports isPlaying (the editor's onIsPlayingChanged). */
        void roll(boolean isPlaying) {
            playing = isPlaying;
            if (isPlaying) {
                boolean inPlace = newRule ? SoundStall.resumeInPlace(stalled, stallHead, head)
                        : SoundStall.oldResumeInPlace(stalled, stallHead, head);
                if (inPlace) {
                    SoundStall.Lane l = SoundStall.lane(laneHeld, true, laneSounding);
                    if (l == SoundStall.Lane.GO_ON) laneSounding = true;
                    else if (l == SoundStall.Lane.SEEK_AND_START) { moveLane(head); laneSounding = true; }
                } else {
                    moveLane(head);   // syncAndPlayAudioPlayer: seek every lane to the playhead and start it
                    laneSounding = true;
                }
                stalled = false;
                head = film;          // the first tick after the restart
            } else {
                boolean stall = newRule ? SoundStall.isStall(wantsToPlay, false) : SoundStall.oldIsStall(wantsToPlay, false);
                if (stall) {
                    if (!stalled) laneHeld = false;
                    stalled = true; stallHead = head;
                    if (laneSounding) { laneSounding = false; laneHeld = true; }
                } else {
                    stalled = false; laneHeld = false;
                    laneSounding = false;
                    moveLane(head);   // pauseAudioPlayer: park every lane at the playhead
                }
            }
        }

        void stall(long ms) { roll(false); run(ms); roll(true); }

        /** The pause button: the lanes are parked, then the playhead goes to the frame on screen (restOnPicture). */
        void userPause() { wantsToPlay = false; roll(false); head = film; }

        void scrubTo(long ms) { film = ms; head = ms; }
    }

    static Film walk(boolean newRule, long seed) {
        Film f = new Film(newRule);
        Random r = new Random(seed);
        f.play();
        for (int i = 0; i < 20; i++) {
            f.run(500 + r.nextInt(2500));
            f.stall(60 + r.nextInt(400));
        }
        f.run(1000);
        return f;
    }

    public static void main(String[] args) throws Exception {
        // ── the rules ───────────────────────────────────────────────────────────────────────────────────────────
        check("a stop while the player still means to play is a stall", SoundStall.isStall(true, false));
        check("a stop the player no longer means to play is a pause", !SoundStall.isStall(false, false));
        check("the end of the film is not a stall", !SoundStall.isStall(true, true));
        check("after a stall with the playhead where it was, the lanes go on in place",
                SoundStall.resumeInPlace(true, 12_000, 12_000));
        check("a move within the drift lock's reach still goes on in place",
                SoundStall.resumeInPlace(true, 12_000, 12_000 + SoundStall.JUMP_MS));
        check("a jump past it seeks the lanes", !SoundStall.resumeInPlace(true, 12_000, 12_000 + SoundStall.JUMP_MS + 1));
        check("a jump back seeks the lanes too", !SoundStall.resumeInPlace(true, 12_000, 11_000));
        check("a restart after a pause seeks the lanes, as before", !SoundStall.resumeInPlace(false, 12_000, 12_000));
        check("a lane the stall held goes on", SoundStall.lane(true, true, false) == SoundStall.Lane.GO_ON);
        check("a lane that should sound and was not held is seeked and started",
                SoundStall.lane(false, true, false) == SoundStall.Lane.SEEK_AND_START);
        check("a lane already sounding is left", SoundStall.lane(false, true, true) == SoundStall.Lane.LEAVE);
        check("a lane sounding outside its place stops", SoundStall.lane(true, false, true) == SoundStall.Lane.STOP);
        check("a quiet lane outside its place is left", SoundStall.lane(true, false, false) == SoundStall.Lane.LEAVE);

        // ── twenty stalls on one film ───────────────────────────────────────────────────────────────────────────
        Film now = walk(true, 7), old = walk(false, 7);
        System.out.println("twenty stalls: new rule " + now.skips + " skips (worst " + now.worstSkip + " ms, lane off by "
                + now.worstOffset + " ms); old rule " + old.skips + " skips (worst " + old.worstSkip + " ms, lane off by "
                + old.worstOffset + " ms)");
        check("twenty stalls: the sound never skips", now.skips == 0);
        check("twenty stalls: the sound stays with the picture (" + now.worstOffset + " ms)", now.worstOffset == 0);
        check("the old rule is the control: the sound skips at the stalls (" + old.skips + " skips)", old.skips >= 20);
        check("the old rule parks the lane up to a tick behind the sound (worst " + old.worstSkip + " ms)",
                old.worstSkip > 0 && old.worstSkip <= 50);

        // ── 300 random films ────────────────────────────────────────────────────────────────────────────────────
        int bad = 0, oldBad = 0;
        for (long seed = 100; seed < 400; seed++) {
            if (walk(true, seed).skips != 0 || walk(true, seed).worstOffset != 0) bad++;
            if (walk(false, seed).skips == 0) oldBad++;
        }
        check("300 random films: no skip and no offset under the new rule (" + bad + " bad)", bad == 0);
        check("300 random films: every one skips under the old rule (" + oldBad + " without)", oldBad == 0);

        // ── a pause is still a pause; a scrub inside a stall still seeks ─────────────────────────────────────────
        Film p = new Film(true);
        p.play(); p.run(3_020); p.userPause(); p.run(2_000);
        check("a user's pause parks the lane, as before (it moved " + p.worstSkip + " ms back to the playhead's last tick)",
                !p.laneSounding && p.skips == 1);
        p.wantsToPlay = true; p.roll(true); p.run(1_000);
        check("play after the pause goes on in step", p.laneSounding && Math.abs(p.lane - p.film) == 0);

        Film s = new Film(true);
        s.play(); s.run(4_000); s.roll(false); s.run(100); s.scrubTo(9_000); s.run(100); s.roll(true); s.run(500);
        check("a scrub inside a stall seeks the lane to the new place (lane " + s.lane + ", film " + s.film + ")",
                s.lane == s.film && s.skips == 1);

        Film e = new Film(true);
        e.play(); e.run(2_000); e.roll(false);
        check("a stall holds the lane, not parks it", e.laneHeld && !e.laneSounding && e.skips == 0);

        // ── source pins: the editor runs these rules ────────────────────────────────────────────────────────────
        String act = read("app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java");
        check("the editor's restart asks SoundStall.resumeInPlace",
                act.contains("SoundStall.resumeInPlace(soundStalled, soundStallHeadMs, headNow)"));
        check("the editor's stop asks SoundStall.isStall with the player's intent and the user's last word",
                act.contains("playerManager.getPlayWhenReady() && playIntent.mayStartByItself(), playerManager.isEnded())"));
        check("a stall holds the lanes", act.contains("holdAudioForStall();"));
        check("the restart goes lane by lane",
                act.contains("SoundStall.lane(soundStallLanes.contains(i), inRange, mp.isPlaying())"));
        check("a real pause ends a held stall", act.contains("soundStalled = false;   // a real pause"));
        int pauseTap = act.indexOf("playIntent.pauseTapped();\r\n                    playerManager.pause();");
        if (pauseTap < 0) pauseTap = act.indexOf("playIntent.pauseTapped();\n                    playerManager.pause();");
        check("the pause button marks the user's pause before the player stops (so its stop is a pause, not a stall)",
                pauseTap > 0);

        System.out.println("SoundStallTest: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }

    static String read(String path) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(path)), "UTF-8");
    }
}
