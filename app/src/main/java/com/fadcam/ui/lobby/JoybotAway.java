package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

import java.util.Random;

/**
 * Joybot scooted by a finger (owner, 12-03). Two starts:
 * <ul>
 *   <li>{@link #walkAway}: a slow finger. He walks away from it a little way, pauses, then walks home.</li>
 *   <li>{@link #nudged}: a quick nudge. He glides with friction until he stops, dusts himself off, sits a random while,
 *       then walks (or flies) back to his spot.</li>
 * </ul>
 * Offsets are from his seat, in px; he never leaves the box given by {@code minX..maxX, minY..maxY}. Pure Java.
 */
public final class JoybotAway {
    public enum Phase { WALK_OUT, GLIDE, DUST, REST, HOME, DONE }

    public static final float WALK_DP_S = 90f, FRICTION = 3.4f, STOP_DP_S = 14f;
    public static final long DUST_MS = 1100L, REST_MIN_MS = 2500L, REST_MAX_MS = 7000L, WALK_REST_MIN_MS = 600L, WALK_REST_MAX_MS = 1800L;

    public Phase phase;
    public float x, y, vx, vy;
    /** Bounds of his offset (set by the view from his room). */
    public float minX = -1e9f, maxX = 1e9f, minY = -1e9f, maxY = 1e9f;
    /** True while he goes home by his rings instead of on foot. */
    public boolean flyHome;
    /** True while his feet should be walking. */
    public boolean walking() { return phase == Phase.WALK_OUT || (phase == Phase.HOME && !flyHome); }
    /** Facing: -1 left, 1 right, for the way he is going. */
    public float facing = 1f;

    private final Random dice;
    private final float dp;
    private long restLeft, phaseAge;
    private float walkLeftPx;
    private float homeX, homeY, homeDist;
    private long homeAge, homeDur;
    private boolean glided;

    public JoybotAway(@NonNull Random dice, float dp, float x, float y) {
        this.dice = dice;
        this.dp = dp;
        this.x = x;
        this.y = y;
        this.phase = Phase.DONE;
    }

    /** A slow finger: walk away along {@code dirX} (-1 or 1), up to about 30..70 dp. */
    public void walkAway(float dirX) {
        phase = Phase.WALK_OUT;
        glided = false;
        vx = dirX * WALK_DP_S * dp;
        vy = 0f;
        facing = dirX;
        walkLeftPx = (30f + dice.nextInt(41)) * dp;
        phaseAge = 0L;
    }

    /** A quick nudge: velocity in px a second (capped). */
    public void nudged(float vxPx, float vyPx) {
        float cap = 1400f * dp, s = (float) Math.hypot(vxPx, vyPx);
        if (s > cap) { vxPx *= cap / s; vyPx *= cap / s; }
        vx = vxPx;
        vy = vyPx;
        if (vx != 0f) facing = vx < 0 ? -1f : 1f;
        phase = Phase.GLIDE;
        glided = true;
        phaseAge = 0L;
    }

    public boolean done() { return phase == Phase.DONE; }

    /** True while the dust-off should play. */
    public boolean dusting() { return phase == Phase.DUST; }

    /** Move on by {@code dtMs}. */
    public void step(long dtMs) {
        float dt = Math.min(.05f, dtMs / 1000f);
        phaseAge += dtMs;
        switch (phase) {
            case WALK_OUT: {
                float d = Math.abs(vx) * dt;
                x += vx * dt;
                walkLeftPx -= d;
                clamp();
                if (walkLeftPx <= 0f || (vx > 0 && x >= maxX) || (vx < 0 && x <= minX)) {
                    vx = 0f;
                    toRest(WALK_REST_MIN_MS + (long) (dice.nextFloat() * (WALK_REST_MAX_MS - WALK_REST_MIN_MS)));
                }
                break;
            }
            case GLIDE: {
                float k = (float) Math.exp(-FRICTION * dt);
                vx *= k;
                vy *= k;
                x += vx * dt;
                y += vy * dt;
                if (x < minX) { x = minX; vx = Math.abs(vx) * .3f; }
                else if (x > maxX) { x = maxX; vx = -Math.abs(vx) * .3f; }
                if (y < minY) { y = minY; vy = Math.abs(vy) * .3f; }
                else if (y > maxY) { y = maxY; vy = -Math.abs(vy) * .3f; }
                if (Math.hypot(vx, vy) / dp < STOP_DP_S) { vx = vy = 0f; phase = Phase.DUST; phaseAge = 0L; }
                break;
            }
            case DUST:
                if (phaseAge >= DUST_MS) toRest(REST_MIN_MS + (long) (dice.nextFloat() * (REST_MAX_MS - REST_MIN_MS)));
                break;
            case REST:
                restLeft -= dtMs;
                if (restLeft <= 0L) startHome();
                break;
            case HOME: {
                homeAge += dtMs;
                float k = Math.min(1f, homeAge / (float) homeDur);
                float e = flyHome ? k * k * (3f - 2f * k) : k;                 // on foot: steady; by rings: eased
                x = homeX * (1f - e);
                y = homeY * (1f - e);
                if (flyHome) y -= (float) Math.sin(Math.PI * e) * 18f * dp;  // a little arc
                if (k >= 1f) { x = 0f; y = 0f; phase = Phase.DONE; }
                break;
            }
            default:
                break;
        }
    }

    private void clamp() {
        x = Math.max(minX, Math.min(maxX, x));
        y = Math.max(minY, Math.min(maxY, y));
    }

    private void toRest(long ms) { phase = Phase.REST; restLeft = ms; phaseAge = 0L; }

    private void startHome() {
        homeX = x;
        homeY = y;
        homeDist = (float) Math.hypot(x, y);
        flyHome = glided ? dice.nextBoolean() || homeDist > 220f * dp : homeDist > 260f * dp;
        float speed = flyHome ? 260f * dp : WALK_DP_S * dp;
        homeDur = Math.max(450L, (long) (homeDist / speed * 1000f));
        homeAge = 0L;
        if (x != 0f) facing = x > 0 ? -1f : 1f;
        phase = Phase.HOME;
    }
}
