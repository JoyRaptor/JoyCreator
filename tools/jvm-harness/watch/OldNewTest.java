import cc.joycreator.watch.Movement;
import cc.joycreator.watch.OldGlue;
import cc.joycreator.watch.StartStop;
import cc.joycreator.watch.Thing;
import cc.joycreator.watch.Watcher;
import cc.joycreator.watch.WatchScenes;
import com.fadcam.motion.domain.detector.FrameDiffMotionDetector;
import com.fadcam.motion.domain.model.MotionSettings;
import com.fadcam.motion.domain.model.MotionSignal;
import com.fadcam.motion.domain.model.MotionTriggerMode;
import com.fadcam.motion.domain.policy.MotionPolicy;
import com.fadcam.motion.domain.state.MotionStateMachine;
import com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.stream.IntStream;

/**
 * The old watching and deciding (FadCam's) and ours, on the same pictures, against what is really in them (FR1-d3).
 * The pictures are drawn by {@link WatchScenes}, so the right answer is known. Every place where the two decide differently is
 * written down in {@link #KNOWN} with its reason; a difference that is not written down, or one that is gone, fails the test.
 * The words are in tasks/specs/DETECT_MOTION_OLD_NEW.md.
 *
 * <p>Off a phone only the old frame-difference detector runs. The old OpenCV one and both person finders need a phone:
 * {@code app/src/androidTest/java/cc/joycreator/watch/OldNewPhoneTest.java}.</p>
 *
 * <p>{@code java OldNewTest <folder>} also runs both over real films kept outside the repository, turned into looks by
 * {@code tools/watch/film_to_looks.py}; of those only numbers are printed.</p>
 */
public final class OldNewTest {
    /** As the settings come out of the box: how easily, how long it has to last, how long a take goes on. */
    private static final int EASILY = 80, LAST_MS = 220, TAIL_MS = 10000;
    private static final int SEEDS = 3, SECONDS = 45;
    private static int bad;

    private static synchronized void check(String what, boolean ok) {
        System.out.println((ok ? "ok   " : "FAIL ") + what);
        if (!ok) bad++;
    }

    /**
     * What each does with each scene, of {@value #SEEDS} drawings: how often a take begins in time ("3"), late ("L"), too early
     * ("E"), not at all. Old first, then ours, then why they differ. A scene that is not here is decided alike and rightly.
     */
    private static final String[][] KNOWN = {
            {"somebody walks by", "- 3/10 3/11 3/11",
                    "The old frame difference multiplies what it sees by the share of the picture that changed, so a person who fills a"
                            + " twentieth of it reaches 0.21 at most, and a take begins at 0.22: alone it never films them. It needs the person"
                            + " finder to lower the bar. Ours measures how far a patch stands out from its own usual, and films without a finder."
                            + " Ours goes on two looks longer: its level is higher and takes that long to come down"},
            {"somebody far away", "- - 3/10 3/10",
                    "A small far figure changes two thousandths of the picture; the old one calls less than twelve ten-thousandths, or"
                            + " anything this faint, nothing at all, and its finder rule only helps when the movement itself reaches the lower bar"
                            + " within a second. Ours takes three patches together that stand out and change as movement"},
            {"somebody at night", "- 3/13 3/10 3/10",
                    "As in daylight; and in the dark the old one films three seconds longer, because the sensor's noise alone keeps its"
                            + " number near the bar. Ours learns how much each patch wavers and takes that off"},
            {"a hand at the edge", "- - 3/6 3/6",
                    "Too small for the old one, and no person for its finder to see. Ours films it, but after about six seconds of the same"
                            + " waving it has learned that this patch always sways and stops counting it, so the take ends that much earlier."
                            + " That is wanted for a curtain, and is the price of it for a hand"},
            {"somebody in dark clothes", "- 3/10 3/11 3/11", "As for somebody walking by"},
            {"a cat runs through", "- - 3/2 3/2", "Small and low: too little of the picture for the old one, and a cat is no person, so its finder does not help. Ours films it"},
            {"somebody comes and stays, still", "- 3/10 3/3 3/10",
                    "DECIDED BY THE OWNER (29 December): a seen person keeps a take that runs going, and never begins one. The old one"
                            + " never learns a thing that came and stayed (a patch that differs much from what it remembers is frozen), so with"
                            + " the finder it films for as long as the person stands there, and would for a chair that was moved too, as soon"
                            + " as a person is seen. Ours alone films the coming, goes on for the set time after the person stands still, then"
                            + " stops. Ours with the finder now films on while the person is there, as the old one does, but only a person"
                            + " near whom something moved in this take, and for two minutes at most after they last stirred"
                            + " (Watcher.PERSON_STILL_MS): a photo on the wall begins nothing and holds nothing. It is a setting, on as it"
                            + " comes (detect_watch_person_keeps); off, ours with the finder does what ours alone does"},
            {"the camera is knocked", "- - - -",
                    "Alike since 29 December. Both know that the whole picture moving is not a thing in it. Ours used to take the very"
                            + " first moment of the jolt for a thing in one drawing of three and film ten seconds of nothing; what was seen"
                            + " just before the whole picture moved, and had not begun a take yet, now counts as that jolt"},
            {"somebody walks by a swaying curtain", "L1/10 3/10 3/11 3/11",
                    "The curtain adds to the share of the picture that changes, and once in three that lifts the old one over the bar, seven"
                            + " and a half seconds late. Ours has learned the curtain and sees only the person"},
            {"somebody sits and talks", "- 3/10 3/10 3/10", "As for somebody walking by: the old one needs its finder, ours does not"},
    };
    /** Scenes decided rightly of 16: old, old + finder, ours, ours + finder; at easily 80, 50 and 95. */
    private static final String SUMS = "7 13 16 16 | 7 13 13 14 | 9 12 15 15";
    private static final String[][] PEOPLE = {
            {"nothing moves, a person surely seen (a photo on the wall)", "0 0", "Alike: neither films a person where nothing moves"},
            {"hardly anything moves, a person surely seen", "0 3",
                    "Ours: a person surely seen (0.6 and more) needs only the least movement. The old one lowers the bar for a second when"
                            + " a person is seen, but the movement still has to reach the lower bar, or cover eight thousandths of the picture"},
            {"hardly anything moves, perhaps a person", "0 0", "Alike: half sure is not enough for either"},
            {"hardly anything moves, nobody", "0 0", "Alike"},
            {"the camera is knocked, a person surely seen", "3 0",
                    "The old one films when a person is seen while much of the picture changes, knocked or not. Ours does not let a seen"
                            + " person outweigh a moved camera: while the whole picture moves nothing counts, whoever is seen"}};

    public static void main(String[] a) throws IOException {
        rules();
        scenes();
        people();
        if (a.length > 0) films(new File(a[0]));
        System.out.println(bad == 0 ? "watch old and new: ok" : "watch old and new: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }

    // ------------------------------------------------------------------ the start and stop rules alone

    /** The same row of levels to the old state machine and to ours: every start and stop at the same look. */
    private static void rules() {
        MotionPolicy policy = new MotionPolicy();
        int runs = 0, differ = 0, runsHigh = 0;
        String first = null;
        for (int seed = 0; seed < 4000; seed++) {
            Random r = new Random(seed);
            int easily = seed % 101, lastMs = new int[]{0, 220, 500, 900, 1500}[r.nextInt(5)], tailMs = new int[]{0, 2000, 4000, 10000}[r.nextInt(4)];
            MotionSettings settings = new MotionSettings(true, MotionTriggerMode.ANY_MOTION, easily, 6, lastMs, tailMs, 0, false);
            MotionStateMachine old = new MotionStateMachine(policy);
            StartStop ours = new StartStop();
            float start = Watcher.start(easily), hold = Watcher.hold(easily), level = 0;
            long now = 10000;
            StringBuilder o = new StringBuilder(), n = new StringBuilder();
            for (int i = 0; i < 400; i++) {
                now += 100 + r.nextInt(250);
                if (r.nextInt(6) == 0) level = r.nextInt(3) == 0 ? 0 : r.nextFloat();           // it stays a while, then changes
                float l = Math.max(0, Math.min(1, level + (r.nextFloat() - 0.5f) * 0.08f));
                // A level within a hair of a limit is left out: the two write the same limit with different sums.
                if (Math.abs(l - start) < 1e-4f || Math.abs(l - hold) < 1e-4f) continue;
                TransitionAction t = old.onSignal(settings, new MotionSignal(now, l, false));
                StartStop.Say s = ours.look(l, now, start, hold, lastMs, tailMs);
                if (t != TransitionAction.NONE) o.append(t == TransitionAction.START_RECORDING ? '+' : '-').append(i).append(' ');
                if (s != StartStop.Say.NOTHING) n.append(s == StartStop.Say.START ? '+' : '-').append(i).append(' ');
            }
            boolean same = o.toString().equals(n.toString());
            if (policy.stopThresholdFromSensitivity(easily) > policy.startThresholdFromSensitivity(easily)) {
                runsHigh++;
            } else {
                runs++;
                if (!same) {
                    differ++;
                    if (first == null) first = "easily " + easily + ", lasts " + lastMs + ", tail " + tailMs + ": old " + o + "| ours " + n;
                }
            }
        }
        check("start and stop rules: " + runs + " rows of levels, old and ours say the same at every look" + (first == null ? "" : " (" + differ + " differ, first: " + first + ")"), differ == 0);
        // CAP-motionmark: above 94 the old rule noticed movement at 0.08 (Capture's mark stood there, "Something moves" showed) and
        // then did not count it, because it went on only from 0.12: at 100 nothing was filmed. The mark and the filming are one number.
        check("nowhere does a take go on from a higher level than it begins at: " + runsHigh + " rows do", runsHigh == 0);
        for (int e = 0; e <= 100; e++) {
            float start = policy.startThresholdFromSensitivity(e), hold = policy.stopThresholdFromSensitivity(e);
            if (Math.abs(start - Watcher.start(e)) > 1e-5f) check("at " + e + " a take begins at another level", false);
            if (Math.abs(hold - Watcher.hold(e)) > 1e-5f) check("at " + e + " a take goes on from another level", false);
            if (hold > start) check("at " + e + " the mark stands at " + start + " and filming needs " + hold, false);
            if (e > 0 && start > policy.startThresholdFromSensitivity(e - 1)) check("at " + e + " a take begins less easily than at " + (e - 1), false);
        }
        check("a take begins from 0.08 at 100, as it always did", Math.abs(policy.startThresholdFromSensitivity(100) - 0.08f) < 1e-5f);
        for (int e = 0; e <= 94; e++) {         // where the start lay above 0.12 nothing has moved
            float was = Math.max(0.12f, 0.78f - e * 0.007f - 0.05f);
            if (Math.abs(policy.stopThresholdFromSensitivity(e) - was) > 1e-5f) check("at " + e + " a take goes on from " + was + " as before", false);
        }
        noise(policy);
    }

    /** What the emulator's little moving square scored in the walks' logs of 31 December while a take waited: little, and never nothing. */
    private static final float[] NOISE = {0f, 0.05f, 0.004f, 0.032f, 0.020f, 0.045f, 0.087f, 0.107f, 0.084f, 0.087f, 0.100f, 0.020f, 0.049f, 0.021f, 0.100f,
            0.030f, 0.102f, 0.088f, 0.078f, 0.109f, 0.100f, 0.091f, 0.085f};

    /** A take runs, and then the picture is still but slightly noisy: at 90 and below it ends, in the old rule and in ours. */
    private static void noise(MotionPolicy policy) {
        int ends = 0;
        StringBuilder on = new StringBuilder();
        for (int e = 0; e <= 100; e++) {
            MotionSettings settings = new MotionSettings(true, MotionTriggerMode.ANY_MOTION, e, 6, LAST_MS, TAIL_MS, 0, false);
            MotionStateMachine old = new MotionStateMachine(policy);
            StartStop ours = new StartStop();
            boolean oBegan = false, nBegan = false, oEnds = false, nEnds = false;
            for (int i = 0; i < 6 * 120; i++) {                     // five seconds of movement, then two minutes of noise, six looks a second
                long now = 10000 + i * 167L;
                float level = i < 30 ? 0.9f : NOISE[i % NOISE.length];
                TransitionAction t = old.onSignal(settings, new MotionSignal(now, level, false));
                StartStop.Say s = ours.look(level, now, Watcher.start(e), Watcher.hold(e), LAST_MS, TAIL_MS);
                oBegan |= t == TransitionAction.START_RECORDING;
                nBegan |= s == StartStop.Say.START;
                oEnds |= t == TransitionAction.STOP_RECORDING;
                nEnds |= s == StartStop.Say.STOP;
            }
            if (!oBegan || !nBegan) check("at " + e + " movement begins a take", false);
            if (e <= 90 && !(oEnds && nEnds)) check("at " + e + " a still, slightly noisy picture ends the take (old " + oEnds + ", ours " + nEnds + ")", false);
            else if (e <= 90) ends++;
            else if (!oEnds || !nEnds) on.append(' ').append(e);
        }
        check("a still, slightly noisy picture ends the take at every setting to 90", ends == 91);
        System.out.println("     with that noise a take runs on and on at:" + (on.length() == 0 ? " no setting" : on));
    }

    // ------------------------------------------------------------------ drawn scenes

    /** How easily a take begins: out of the box, harder, and nearly the most easily. */
    private static final int[] EASE = {EASILY, 50, 95};

    private static final class Run {
        /** In time, late, too early, and takes begun after the first; of all drawings. */
        int inTime, late, early, more;
        /** Seconds from the thing appearing to the take, added up; and from it leaving to the stop. */
        float wait, after;
        int stops;
        float peak;
        // one drawing
        float start = -1, stop = -1;
        int starts;

        void say(boolean begins, boolean ends, float t) {
            if (begins && starts++ == 0) start = t;
            if (ends && stop < 0) stop = t;
        }

        void drawingDone() {
            if (start >= 0) {
                if (start < WatchScenes.FROM) early++;
                else if (start > WatchScenes.FROM + 1.5f) late++;
                else inTime++;
                wait += start - WatchScenes.FROM;
            }
            if (starts > 1) more += starts - 1;
            if (stop >= 0) {
                stops++;
                after += stop - WatchScenes.TO;
            }
            start = stop = -1;
            starts = 0;
        }

        boolean any() {
            return inTime + late + early > 0;
        }

        boolean right(boolean want) {
            return want ? inTime == SEEDS : !any();
        }

        /** "3" three in time, "L2" two late, "E1" one too early, "-" none. */
        String word() {
            return (inTime > 0 ? String.valueOf(inTime) : "") + (late > 0 ? "L" + late : "") + (early > 0 ? "E" + early : "") + (any() ? "" : "-");
        }

        /** The same, and how many whole seconds the take went on after the thing was gone: "3/10". */
        String told() {
            return word() + (stops > 0 ? "/" + Math.round(after / stops) : "");
        }

        String line() {
            int begun = inTime + late + early;
            if (begun == 0) return String.format(Locale.US, "no take (peak %.2f)", peak);
            String s = String.format(Locale.US, "%s, after %.1f s", word(), wait / begun);
            if (stops > 0) s += String.format(Locale.US, ", on %.1f s", after / stops);
            return more > 0 ? s + ", +" + more : s;
        }
    }

    /**
     * Every scene, three drawings, through the old and through ours: alone, and with a person finder that is right (it is
     * sure, 0.75, of a person for as long as somebody is in the picture, and sees nobody otherwise).
     * Index: [scene][ease][0 old alone, 1 old with finder, 2 ours alone, 3 ours with finder].
     */
    private static Run[][][] runAll() {
        int n = WatchScenes.ALL.length;
        Run[][][] all = new Run[n][EASE.length][4];
        IntStream.range(0, n).parallel().forEach(k -> {
            for (Run[] byEase : all[k]) for (int v = 0; v < 4; v++) byEase[v] = new Run();
            boolean somebody = WatchScenes.ALL[k][0].startsWith("somebody");
            List<Thing> person = Collections.singletonList(new Thing("person", 0.75f, 0.5f, 0.5f, 0.1f, 0.3f)), nobody = Collections.emptyList();
            for (int seed = 1; seed <= SEEDS; seed++) {
                WatchScenes scene = new WatchScenes(k, seed);
                OldGlue[][] old = new OldGlue[EASE.length][2];
                Watcher[][] ours = new Watcher[EASE.length][2];
                for (int e = 0; e < EASE.length; e++) {
                    for (int v = 0; v < 2; v++) {
                        old[e][v] = new OldGlue(new FrameDiffMotionDetector(), false, EASE[e], LAST_MS, TAIL_MS);
                        ours[e][v] = new Watcher();
                    }
                }
                Movement movement = new Movement();
                for (int i = 0; i < SECONDS * WatchScenes.FPS; i++) {
                    byte[] p = scene.look(i);
                    long now = 5000 + i * 1000L / WatchScenes.FPS;
                    float t = i / (float) WatchScenes.FPS;
                    boolean there = somebody && t >= WatchScenes.FROM && t < WatchScenes.TO;
                    Movement.Look look = movement.look(ByteBuffer.wrap(p), WatchScenes.W, WatchScenes.H, WatchScenes.W, 1, now);
                    for (int e = 0; e < EASE.length; e++) {
                        for (int v = 0; v < 2; v++) {
                            boolean seen = v == 1 && there;
                            TransitionAction a = old[e][v].look(ByteBuffer.wrap(p), WatchScenes.W, WatchScenes.H, WatchScenes.W, 1, seen ? 0.75f : 0, now);
                            StartStop.Say s = ours[e][v].look(look, seen ? person : nobody, now, EASE[e], LAST_MS, TAIL_MS);
                            Run o = all[k][e][v], w = all[k][e][2 + v];
                            o.peak = Math.max(o.peak, old[e][v].score);
                            w.peak = Math.max(w.peak, ours[e][v].level());
                            o.say(a == TransitionAction.START_RECORDING, a == TransitionAction.STOP_RECORDING, t);
                            w.say(s == StartStop.Say.START, s == StartStop.Say.STOP, t);
                        }
                    }
                }
                for (Run[] byEase : all[k]) for (Run r : byEase) r.drawingDone();
            }
        });
        return all;
    }

    private static void scenes() {
        Run[][][] all = runAll();
        int n = WatchScenes.ALL.length;
        String f = "     %-36s %-6s %-26s %-26s %-26s %-26s";
        System.out.println(String.format(Locale.US, f, "scene, " + SEEDS + " drawings, easily " + EASILY, "right", "old alone", "old + person finder", "ours alone", "ours + person finder"));
        for (int k = 0; k < n; k++) {
            String name = WatchScenes.ALL[k][0];
            boolean want = WatchScenes.ALL[k][1].equals("1");
            Run[] r = all[k][0];
            System.out.println(String.format(Locale.US, f, name, want ? "film" : "leave", r[0].line(), r[1].line(), r[2].line(), r[3].line()));
        }
        for (int k = 0; k < n; k++) {
            String name = WatchScenes.ALL[k][0];
            boolean want = WatchScenes.ALL[k][1].equals("1");
            Run[] r = all[k][0];
            String got = r[0].told() + " " + r[1].told() + " " + r[2].told() + " " + r[3].told();
            String[] known = null;
            for (String[] row : KNOWN) if (row[0].equals(name)) known = row;
            boolean alike = r[0].told().equals(r[2].told()) && r[1].told().equals(r[3].told());
            if (known == null) check(name + ": old and ours decide alike, and rightly (" + got + ")", alike && r[0].right(want) && r[1].right(want));
            else check(name + " (old, old + finder, ours, ours + finder: " + got + "). " + known[2], got.equals(known[1]));
        }
        StringBuilder sum = new StringBuilder();
        for (int e = 0; e < EASE.length; e++) {
            int[] right = new int[4];
            for (int k = 0; k < n; k++) for (int v = 0; v < 4; v++) if (all[k][e][v].right(WatchScenes.ALL[k][1].equals("1"))) right[v]++;
            String line = "easily " + EASE[e] + ": old " + right[0] + ", old + finder " + right[1] + ", ours " + right[2] + ", ours + finder " + right[3];
            System.out.println("     scenes decided rightly, of " + n + ", " + line);
            sum.append(right[0]).append(' ').append(right[1]).append(' ').append(right[2]).append(' ').append(right[3]).append(e < EASE.length - 1 ? " | " : "");
            check("easily " + EASE[e] + ": ours is right at least as often as the old one, alone and with a finder", right[2] >= right[0] && right[3] >= right[1]);
        }
        check("the sums stand as written down (" + sum + ")", sum.toString().equals(SUMS));
    }

    // ------------------------------------------------------------------ a person seen

    /** What a seen person changes where little or nothing moves. Old first, then ours: in how many of three drawings a take begins. */
    private static void people() {
        for (int c = 0; c < PEOPLE.length; c++) {
            float sure = c == 2 ? 0.4f : c == 3 ? 0 : 0.75f;
            // A quiet room, the camera knocked, or somebody far away, who alone begins no take when takes begin this hard.
            int kind = c == 0 ? 0 : c == 4 ? 11 : 3, easily = c == 0 || c == 4 ? EASILY : 20;
            int oldBegins = 0, newBegins = 0;
            for (int seed = 1; seed <= SEEDS; seed++) {
                WatchScenes scene = new WatchScenes(kind, seed);
                OldGlue old = new OldGlue(new FrameDiffMotionDetector(), false, easily, LAST_MS, TAIL_MS);
                Movement movement = new Movement();
                Watcher ours = new Watcher();
                boolean o = false, w = false;
                for (int i = 0; i < 24 * WatchScenes.FPS; i++) {
                    byte[] p = scene.look(i);
                    long now = 5000 + i * 1000L / WatchScenes.FPS;
                    float t = i / (float) WatchScenes.FPS;
                    float seen = c == 0 || t >= WatchScenes.FROM && t < WatchScenes.TO ? sure : 0;
                    List<Thing> things = seen > 0 ? Collections.singletonList(new Thing("person", seen, 0.5f, 0.5f, 0.1f, 0.3f)) : Collections.<Thing>emptyList();
                    o |= old.look(ByteBuffer.wrap(p), WatchScenes.W, WatchScenes.H, WatchScenes.W, 1, seen, now) == TransitionAction.START_RECORDING;
                    w |= ours.look(movement.look(ByteBuffer.wrap(p), WatchScenes.W, WatchScenes.H, WatchScenes.W, 1, now), things, now, easily, LAST_MS, TAIL_MS) == StartStop.Say.START;
                }
                if (o) oldBegins++;
                if (w) newBegins++;
            }
            check(PEOPLE[c][0] + ": old begins " + oldBegins + " of " + SEEDS + ", ours " + newBegins + ". " + PEOPLE[c][2], (oldBegins + " " + newBegins).equals(PEOPLE[c][1]));
        }
    }
    // ------------------------------------------------------------------ real films, kept outside the repository

    /** Each *.looks file of the folder through both; numbers only. */
    private static void films(File folder) throws IOException {
        File[] all = folder.listFiles((d, name) -> name.endsWith(".looks"));
        if (all == null || all.length == 0) {
            System.out.println("     no *.looks in " + folder + " (make them with tools/watch/film_to_looks.py)");
            return;
        }
        Arrays.sort(all);
        for (File f : all) {
            try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
                StringBuilder head = new StringBuilder();
                for (int c; (c = in.read()) != '\n' && c >= 0; ) head.append((char) c);
                String[] h = head.toString().trim().split(" ");                  // LOOKS width height looks-a-second
                int w = Integer.parseInt(h[1]), ht = Integer.parseInt(h[2]), fps = Integer.parseInt(h[3]);
                OldGlue old = new OldGlue(new FrameDiffMotionDetector(), false, EASILY, LAST_MS, TAIL_MS);
                Movement movement = new Movement();
                Watcher ours = new Watcher();
                byte[] p = new byte[w * ht];
                int looks = 0, oFilms = 0, nFilms = 0, both = 0, alls = 0;
                StringBuilder o = new StringBuilder(), n = new StringBuilder();
                while (true) {
                    try {
                        in.readFully(p);
                    } catch (IOException end) {
                        break;
                    }
                    long now = 5000 + looks * 1000L / fps;
                    String t = String.format(Locale.US, "%.1f", looks / (float) fps);
                    TransitionAction a = old.look(ByteBuffer.wrap(p), w, ht, w, 1, 0, now);
                    Movement.Look l = movement.look(ByteBuffer.wrap(p), w, ht, w, 1, now);
                    StartStop.Say s = ours.look(l, Collections.<Thing>emptyList(), now, EASILY, LAST_MS, TAIL_MS);
                    if (a != TransitionAction.NONE) o.append(a == TransitionAction.START_RECORDING ? " +" : " -").append(t);
                    if (s != StartStop.Say.NOTHING) n.append(s == StartStop.Say.START ? " +" : " -").append(t);
                    boolean of = old.films(), nf = ours.stage() == StartStop.Stage.FILMING || ours.stage() == StartStop.Stage.TAIL;
                    if (of) oFilms++;
                    if (nf) nFilms++;
                    if (of == nf) both++;
                    if (l.all) alls++;
                    looks++;
                }
                System.out.println(String.format(Locale.US, "     film %s: %d looks (%.0f s). old films %d%% of it, takes%s | ours %d%%, takes%s | alike in %d%% of looks; ours saw the whole picture move %d times",
                        f.getName(), looks, looks / (float) fps, 100 * oFilms / Math.max(1, looks), o.length() == 0 ? " none" : o,
                        100 * nFilms / Math.max(1, looks), n.length() == 0 ? " none" : n, 100 * both / Math.max(1, looks), alls));
            }
        }
    }
}
