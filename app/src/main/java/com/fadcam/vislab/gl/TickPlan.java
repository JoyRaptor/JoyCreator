package com.fadcam.vislab.gl;

/**
 * STU-8m (D-5): what a VisLab look's memory does in one drawn frame, so the same moment of the timeline gives the
 * same picture whether it is scrubbed to, played through or exported.
 *
 * <p>Everything that remembers (particles, the slime web, reaction-diffusion, and the ECHO trails) moves on the
 * absolute 60 Hz grid of the look's clock: tick {@code n} is {@code n / 60} s. A frame runs every tick since the last
 * frame, so a slow device (the emulator drew the look twice a second) shows the picture playing at 60 fps would;
 * a frame on the same tick runs none (a paused or re-drawn frame shows the same picture, where trails used to pile
 * up with every redraw). The trail only needs its last {@link #echoWindow} ticks (older ones have faded under 2%):
 * a frame with more ticks than that clears it and lays just those ({@link #echoRestarts}), so a 30 fps export lays
 * the same trail as a 60 fps preview and no frame costs more than {@link #ECHO_CAP} trail passes.</p>
 *
 * <p>A JUMP (the first frame, a step back, or a gap forward longer than the pre-roll: a seek, a scrub back, the
 * export's first frame) forgets everything and PRE-ROLLS: it runs the ticks just before this one, each layer only for
 * the last stretch it needs (particles their life, capped at {@link #PARTICLE_CAP}; the costly slime and
 * reaction-diffusion {@link #HEAVY}; the echo until its trail has faded to 2%, capped at {@link #ECHO_CAP}). A gap
 * forward no longer than the pre-roll catches up instead, which costs no more. Every route makes the same plan for
 * the same moment, so a paused preview and a one-frame export agree, and a film's first frame is not an empty sky.
 * Plain Java (no GL): {@code tools/jvm-harness/TickPlanTest.java}.</p>
 */
public final class TickPlan {
    /** Ticks per second of the look's clock. */
    public static final int HZ = 60;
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
        int window = Math.max(1, preroll);
        if (lastTick == Long.MIN_VALUE || tick < lastTick || tick - lastTick > window) {
            return new TickPlan(true, window, tick);
        }
        return new TickPlan(false, (int) (tick - lastTick), tick);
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

    /** True: the trail is cleared before this frame (a jump, or more ticks than the trail keeps). */
    public boolean echoRestarts(int echoWindow) {
        return jump || ticks > echoWindow;
    }

    /** Whether the echo fades and warps on run {@code j} (its pre-roll is {@code echoWindow} ticks). */
    public boolean echo(int j, int echoWindow) {
        return j >= ticks - echoWindow;
    }

    /** Whether the under-echo layers are stamped into the trail on run {@code j}: on every run the echo has. */
    public boolean stamp(int j, int echoWindow) {
        return echo(j, echoWindow);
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
