import com.fadcam.vislab.gl.TickPlan;

import java.util.ArrayList;
import java.util.List;

/**
 * STU-8m (D-5): a VisLab look's memory is a function of the timeline time, whatever route reaches it.
 *
 * <p>A toy look with what Lyric Flight has: particles born at a steady rate that live 4 s, and an echo trail that
 * keeps 74% per 1/60 s and gets one stamp of the particles per tick. It is driven by {@link TickPlan} exactly as
 * {@code VisRenderer.render} drives the GPU, along five routes to the same moment (2.5 s): playing at 60 fps, playing
 * at 30 fps, a film export at 30 fps from 0, a scrub that comes back from 4 s and rests (the paused preview redraws),
 * and a one-frame export there (a fresh renderer). All five must show the same sky (particles alive) and the same
 * trail (within 3%).</p>
 *
 * <p>Control: the rule before STU-8m (at most 6 particle ticks per drawn frame, one tick after a step back, the echo
 * faded by the frame's own time and stamped once per drawn frame, an export starting from an empty renderer) runs
 * the same routes and must FAIL the same checks, or this test proves nothing.</p>
 *
 *   bash tools/jvm-harness/run-tickplan.sh
 */
public final class TickPlanTest {
    static int fails = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS " : "FAIL ") + what);
        if (!ok) fails++;
    }

    static final double DECAY = 0.74;          // Lyric Flight's echo
    static final double LIFE = 4.0, LIFE_VAR = 0.2;
    static final int LIFE_TICKS = (int) Math.round(LIFE * 60);

    /** The toy look's memory. */
    static final class Toy {
        final boolean old;
        long lastTick = Long.MIN_VALUE;
        long stepped;        // particle ticks since the last reset (alive = min(stepped, life))
        double trail;        // the echo buffer's brightness
        double lastTime = Double.NaN;

        Toy(boolean old) {
            this.old = old;
        }

        double alive() {
            return Math.min(stepped, LIFE_TICKS);
        }

        void frame(double t) {
            if (old) oldFrame(t);
            else newFrame(t);
        }

        void newFrame(double t) {
            long tick = TickPlan.tickOf(t);
            int ew = TickPlan.echoWindow(DECAY);
            int pre = Math.max(TickPlan.particleWindow(LIFE, LIFE_VAR), ew);
            TickPlan p = TickPlan.of(lastTick, tick, pre);
            if (p.jump) {
                stepped = 0;
                trail = 0;
            }
            lastTick = tick;
            for (int j = 0; j < p.ticks; j++) {
                if (p.step(j, TickPlan.particleWindow(LIFE, LIFE_VAR))) stepped++;
                if (p.echo(j, ew)) trail *= DECAY;
                if (p.stamp(j, ew)) trail += alive() / LIFE_TICKS;
            }
        }

        /** VisRenderer before STU-8m. */
        void oldFrame(double t) {
            long tick = (long) Math.floor(t * 60);
            int ticks;
            if (lastTick == Long.MIN_VALUE || tick < lastTick) ticks = 1;
            else ticks = (int) Math.min(6, tick - lastTick);
            lastTick = tick;
            stepped += ticks;
            // StudioVis: dt = 1/30 on the first frame, else min(0.1, t - last), 0 when paused.
            double dt = Double.isNaN(lastTime) ? 1.0 / 30 : Math.max(0, Math.min(0.1, t - lastTime));
            lastTime = t;
            trail = trail * Math.pow(DECAY, dt * 60) + alive() / LIFE_TICKS;
        }
    }

    static final double AT = 2.5;

    static Toy play(boolean old, double fps, double from) {
        Toy toy = new Toy(old);
        for (int i = 0; ; i++) {
            double t = from + i / fps;
            if (t > AT + 1e-9) break;
            toy.frame(t);
        }
        if (Math.abs(TickPlan.tickOf(AT) - toy.lastTick) > 0) toy.frame(AT);
        return toy;
    }

    static Toy scrubBackAndRest(boolean old) {
        Toy toy = play(old, 60, 0);
        for (double t = AT; t <= 4.0; t += 1 / 60.0) toy.frame(t);       // played on to 4 s
        for (double t = 4.0; t > AT; t -= 0.025) toy.frame(t);           // the finger drags back
        for (int i = 0; i < 30; i++) toy.frame(AT);                      // and rests: the paused preview redraws
        return toy;
    }

    static Toy oneFrame(boolean old) {
        Toy toy = new Toy(old);
        toy.frame(AT);
        return toy;
    }

    static boolean near(double a, double b, double share) {
        return Math.abs(a - b) <= share * Math.max(Math.abs(a), Math.abs(b)) + 1e-9;
    }

    /** Runs the five routes under one rule; true when they all agree. */
    static boolean routesAgree(boolean old, boolean report) {
        List<String> names = new ArrayList<>();
        List<Toy> toys = new ArrayList<>();
        names.add("play 60 fps"); toys.add(play(old, 60, 0));
        names.add("play 30 fps"); toys.add(play(old, 30, 0));
        names.add("film export 30 fps"); toys.add(play(old, 30, 0));
        names.add("scrub back and rest"); toys.add(scrubBackAndRest(old));
        names.add("one-frame export"); toys.add(oneFrame(old));
        Toy ref = toys.get(0);
        boolean all = true;
        for (int i = 1; i < toys.size(); i++) {
            Toy t = toys.get(i);
            boolean sky = near(t.alive(), ref.alive(), 0.03);
            boolean trail = near(t.trail, ref.trail, 0.03);
            if (report) {
                String sl = names.get(i) + ": the sky as playing at 60 fps (" + (int) t.alive() + " vs " + (int) ref.alive() + " particle ticks)";
                String tl = names.get(i) + ": the trail as playing at 60 fps (" + String.format("%.3f vs %.3f", t.trail, ref.trail) + ")";
                if (old) {
                    System.out.println("  control " + (sky ? "same   " : "DIFFERS") + " " + sl);
                    System.out.println("  control " + (trail ? "same   " : "DIFFERS") + " " + tl);
                } else {
                    check(sky, sl);
                    check(trail, tl);
                }
            }
            all &= sky && trail;
        }
        return all;
    }

    public static void main(String[] a) {
        // The plan itself.
        TickPlan first = TickPlan.of(Long.MIN_VALUE, 150, 241);
        check(first.jump && first.ticks == 241 && first.tickAt(240) == 150, "the first frame is a jump that pre-rolls up to its own tick");
        TickPlan still = TickPlan.of(150, 150, 241);
        check(!still.jump && still.ticks == 0, "a frame on the same tick runs nothing (a paused redraw shows the same picture)");
        TickPlan back = TickPlan.of(150, 149, 241);
        check(back.jump, "a step back is a jump");
        TickPlan far = TickPlan.of(150, 150 + TickPlan.MAX_STEP + 1, 241);
        check(!far.jump && far.ticks == TickPlan.MAX_STEP && far.tickAt(far.ticks - 1) == far.tick,
                "more than " + TickPlan.MAX_STEP + " ticks forward carries on and runs only the last " + TickPlan.MAX_STEP
                        + " (a slow device never pre-rolls every frame)");
        TickPlan ahead = TickPlan.of(150, 150 + 600, 241);
        check(!ahead.jump && ahead.ticks == TickPlan.MAX_STEP, "a seek 10 s ahead costs " + TickPlan.MAX_STEP + " ticks, not a pre-roll");
        TickPlan two = TickPlan.of(150, 152, 241);
        check(!two.jump && two.ticks == 2 && two.stamp(0, 13) && two.stamp(1, 13), "30 fps: two ticks, both stamped");
        TickPlan slow = TickPlan.of(150, 160, 241);
        int stamps = 0;
        for (int j = 0; j < slow.ticks; j++) if (slow.stamp(j, 13)) stamps++;
        check(stamps == TickPlan.STAMPS && slow.stamp(slow.ticks - 1, 13),
                "6 fps: " + TickPlan.STAMPS + " stamps spread over 10 ticks, the last tick among them (" + stamps + ")");
        int ew = TickPlan.echoWindow(DECAY);
        check(Math.pow(DECAY, ew) <= 0.02 && Math.pow(DECAY, ew - 1) > 0.02, "Lyric Flight's echo pre-rolls until 2% is left (" + ew + " ticks)");
        check(TickPlan.echoWindow(0.999) == TickPlan.ECHO_CAP && TickPlan.echoWindow(0) == 1, "the echo pre-roll is capped");
        check(TickPlan.particleWindow(LIFE, LIFE_VAR) == 289, "a 4 s particle (+20%) pre-rolls 289 ticks");
        check(TickPlan.particleWindow(60, 0) == TickPlan.PARTICLE_CAP, "a long-lived particle's pre-roll is capped at 6 s");
        int jumpStamps = 0, jumpEchoes = 0;
        for (int j = 0; j < first.ticks; j++) {
            if (first.stamp(j, ew)) jumpStamps++;
            if (first.echo(j, ew)) jumpEchoes++;
        }
        check(jumpStamps == ew && jumpEchoes == ew, "a jump stamps and fades only in the echo's own window (" + jumpStamps + ")");

        // A device that draws the look only twice a second (the cloud emulator, 12-16): every frame stays cheap and
        // nothing after the first pre-rolls; what it pays is a thinner sky (the skipped ticks emit nothing).
        long last = Long.MIN_VALUE, ran = 0, most = 0, jumps = 0;
        for (double t = 0; t <= 10.0 + 1e-9; t += 0.5) {
            TickPlan p = TickPlan.of(last, TickPlan.tickOf(t), 241);
            if (p.jump) jumps++;
            else { ran += p.ticks; most = Math.max(most, p.ticks); }
            last = p.tick;
        }
        check(jumps == 1 && most <= TickPlan.MAX_STEP, "2 look frames a second: one pre-roll (the first frame), then at most "
                + TickPlan.MAX_STEP + " ticks a frame (" + jumps + " jumps, most " + most + ")");
        System.out.println(String.format("  INFO 2 look frames a second step %d of %d ticks: the sky is about %.0f%% as full",
                ran, 600, 100.0 * ran / 600));

        // Every route to the same moment, fixed rule.
        check(routesAgree(false, true), "STU-8m: scrub, play, film export and one-frame export give the same look at " + AT + " s");
        // Control: the old rule must fail the same checks.
        boolean oldAgrees = routesAgree(true, true);
        check(!oldAgrees, "control: under the rule before STU-8m the routes disagree");

        System.out.println(fails == 0 ? "ALL PASS" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
