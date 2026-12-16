package com.fadcam.vislab.gl;

/**
 * STU-8m (D-5): what a VisLab look's memory does in one drawn frame, so the same moment of the timeline gives the
 * same picture whether it is scrubbed to, played through or exported.
 *
 * <p>Everything that remembers (particles, the slime web, reaction-diffusion, and the ECHO trails) moves on the
 * absolute 60 Hz grid of the look's clock: tick {@code n} is {@code n / 60} s. A frame runs the ticks since the last
 * frame; a frame on the same tick runs none (a paused or re-drawn frame shows the same picture, where trails used to
 * pile up with every redraw). Under-echo layers are stamped on each tick, so a 30 fps export lays the same trail as a
 * 60 fps preview; past {@link #STAMPS} ticks in one frame (below 20 fps) they are stamped on that many ticks spread
 * evenly, the rest still step and fade.</p>
 *
 * <p>A JUMP (the first frame or a step back: a seek or scrub back, the export's first frame) forgets everything and
 * PRE-ROLLS: it runs the ticks just before this one, each layer only for
 * the last stretch it needs (particles their life, capped at {@link #PARTICLE_CAP}; the costly slime and
 * reaction-diffusion {@link #HEAVY}; the echo until its trail has faded to 2%, capped at {@link #ECHO_CAP}). Every
 * route makes the same plan for the same moment, so a paused preview and a one-frame export agree, and a film's first
 * frame is not an empty sky.</p>
 *
 * <p>More than {@link #MAX_STEP} ticks FORWARD (a seek ahead, or a device too slow to draw a look frame in a third of a
 * second) is not a jump: the look carries on and runs only the last {@link #MAX_STEP} ticks, so a frame never costs
 * more than that. A full sky stays a full sky. Pre-rolling there instead made the emulator's every frame a pre-roll
 * that took seconds, and every next frame further away again (12-16, cloud runs). Plain Java (no GL):
 * {@code tools/jvm-harness/TickPlanTest.java}.</p>
 */
public final class TickPlan {
    /** Ticks per second of the look's clock. */
    public static final int HZ = 60;
    /** The most ticks one continuing frame runs (3 frames a second); a longer gap forward runs only the last ones. */
    public static final int MAX_STEP = 20;
    /** The most ticks one frame stamps under-echo layers on (every tick at 20 fps and up). */
    public static final int STAMPS = 3;
    /** The longest particle pre-roll: 6 s of ticks (each is one small pass). */
    public static final int PARTICLE_CAP = 360;
    /** The pre-roll of the costly layers (slime, reaction-diffusion): 0.2 s. */
    public static final int HEAVY = 12;
    /** The longest echo pre-roll (each tick is one full-frame pass plus the stamped layers). */
    public static final int ECHO_CAP = 20;

    /** True: forget all memory first, then pre-roll. */
    public final boolean jump;
    /** How many ticks this frame runs, oldest first; the last is {@link #tick}. */
    public final int ticks;
    /** This frame's tick. */
    public final long tick;

    private TickPlan(boolean jump, int ticks, long tick) {
        this.jump = jump;
        this.ticks = ticks;
        this.tick = tick;
    }

    /** The tick of the look's clock at {@code seconds}. */
    public static long tickOf(double seconds) {
        return (long) Math.floor(seconds * HZ + 1e-9);
    }

    /**
     * The plan for a frame at {@code tick}, the previous frame having been at {@code lastTick}
     * ({@link Long#MIN_VALUE}: none, or memory was lost), pre-rolling {@code preroll} ticks if it is a jump.
     */
    public static TickPlan of(long lastTick, long tick, int preroll) {
        if (lastTick == Long.MIN_VALUE || tick < lastTick) {
            return new TickPlan(true, Math.max(1, preroll), tick);
        }
        return new TickPlan(false, (int) Math.min(MAX_STEP, tick - lastTick), tick);
    }

    /** The tick that run {@code j} (0 = oldest) is on. */
    public long tickAt(int j) {
        return tick - ticks + 1 + j;
    }

    /** The look's clock at run {@code j}, seconds. */
    public double secondsAt(int j) {
        return tickAt(j) / (double) HZ;
    }

    /** Whether a living layer whose pre-roll is {@code window} ticks steps on run {@code j}. */
    public boolean step(int j, int window) {
        return !jump || j >= ticks - window;
    }

    /** Whether the echo fades and warps on run {@code j} (its pre-roll is {@code echoWindow} ticks). */
    public boolean echo(int j, int echoWindow) {
        return !jump || j >= ticks - echoWindow;
    }

    /** Whether the under-echo layers are stamped into the trail on run {@code j}. */
    public boolean stamp(int j, int echoWindow) {
        if (jump) return j >= ticks - Math.min(echoWindow, ticks);
        if (ticks <= STAMPS) return true;
        // STAMPS of the ticks, spread evenly; the last tick is always one of them.
        return (long) (j + 1) * STAMPS / ticks != (long) j * STAMPS / ticks;
    }

    /** Run {@code j} is the frame's own tick: the sound's punch lands here. */
    public boolean last(int j) {
        return j == ticks - 1;
    }

    /** Pre-roll of a particle layer: its particles' longest life, so a jump shows a full sky. */
    public static int particleWindow(double lifeSeconds, double lifeVar) {
        double life = Math.max(0.05, lifeSeconds) * (1 + Math.max(0, lifeVar));
        return (int) Math.min(PARTICLE_CAP, Math.ceil(life * HZ) + 1);
    }

    /** Pre-roll of the echo: until a trail keeps under 2% ({@code decay} = brightness kept per tick). */
    public static int echoWindow(double decay) {
        if (!(decay > 0)) return 1;
        if (decay >= 0.999) return ECHO_CAP;
        int n = (int) Math.ceil(Math.log(0.02) / Math.log(decay));
        return Math.max(1, Math.min(ECHO_CAP, n));
    }
}
