package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

import java.util.Random;

/**
 * Joybot picked up (owner, 12-03): "tap and drag on him to lift him up, and he may gently hover there for a little bit and
 * fall to the ground, or fly to the ground with his hovering rings, and return to his spot."
 * HELD (follows the finger, lifted a few dp) -> HOVER (a random while, bobbing) -> FALL (gravity, a small bounce) or
 * FLY (rings, eased down) to the ground (the bottom of his room) -> LAND (a squash, a breath) -> RETURN -> DONE.
 * Offsets from his seat, px. Pure Java.
 */
public final class JoybotLift {
    public enum Phase { HELD, HOVER, FALL, FLY, LAND, RETURN, DONE }

    public static final long HOVER_MIN_MS = 700L, HOVER_MAX_MS = 1900L, LAND_MS = 380L;
    public static final float LIFT_DP = 14f, GRAVITY_DP_S2 = 2600f;

    public Phase phase = Phase.HELD;
    public float x, y;
    /** Squash on landing: 1 none, below 1 squashed (scaleY), with the matching widening in scaleX. */
    public float squashY = 1f;
    /** True while his rings should be firing (flying down or home by air). */
    public boolean rings;
    /** True when he was let go to fall, false when he flies down; fixed at release. */
    public boolean falls;
    public float minX = -1e9f, maxX = 1e9f, minY = -1e9f, maxY = 1e9f;

    private final Random dice;
    private final float dp;
    private float vy, startX, startY, fingerX, fingerY;
    private long age, hoverMs, retAge, retDur, flyAge, flyDur;
    private float flyFromY;
    private boolean bounced, walkBack;

    public JoybotLift(@NonNull Random dice, float dp, float x, float y) {
        this.dice = dice;
        this.dp = dp;
        this.x = x;
        this.y = y;
    }

    /** The finger moved (an offset from his seat, px); he is lifted a little above it. */
    public void drag(float offX, float offY) {
        if (phase != Phase.HELD) return;
        fingerX = offX;
        fingerY = offY;
        x = clampX(offX);
        y = clampY(offY - LIFT_DP * dp);
    }

    /** Let go. */
    public void release() {
        if (phase != Phase.HELD) return;
        phase = Phase.HOVER;
        age = 0L;
        hoverMs = HOVER_MIN_MS + (long) (dice.nextFloat() * (HOVER_MAX_MS - HOVER_MIN_MS));
        falls = dice.nextBoolean();
        startX = x;
        startY = y;
    }

    public boolean done() { return phase == Phase.DONE; }

    public void step(long dtMs) {
        float dt = Math.min(.05f, dtMs / 1000f);
        age += dtMs;
        switch (phase) {
            case HOVER: {
                float bob = (float) Math.sin(age / 1000f * 2f * Math.PI * .9f) * 3f * dp;
                y = clampY(startY + bob);
                rings = !falls;                                             // flyers have their rings lit already
                if (age >= hoverMs) {
                    startY = y;
                    if (falls) { phase = Phase.FALL; vy = 0f; bounced = false; }
                    else { phase = Phase.FLY; flyAge = 0L; flyFromY = y; flyDur = 520L + (long) (Math.abs(maxY - y) / dp * 2f); }
                }
                break;
            }
            case FALL: {
                vy += GRAVITY_DP_S2 * dp * dt;
                y += vy * dt;
                if (y >= maxY) {
                    y = maxY;
                    if (!bounced && vy > 300f * dp) { vy = -vy * .28f; bounced = true; }
                    else { land(); }
                }
                break;
            }
            case FLY: {
                flyAge += dtMs;
                float k = Math.min(1f, flyAge / (float) flyDur);
                float e = k * k * (3f - 2f * k);
                y = flyFromY + (maxY - flyFromY) * e;
                rings = true;
                if (k >= 1f) land();
                break;
            }
            case LAND: {
                float k = Math.min(1f, age / (float) LAND_MS);
                squashY = 1f - .22f * (float) Math.sin(Math.PI * Math.min(1f, k * 1.6f)) * (1f - k * .5f);
                if (k >= 1f) {
                    squashY = 1f;
                    phase = Phase.RETURN;
                    startX = x;
                    startY = y;
                    retAge = 0L;
                    walkBack = dice.nextBoolean();
                    float dist = (float) Math.hypot(x, y);
                    retDur = Math.max(500L, (long) (dist / ((walkBack ? 100f : 260f) * dp) * 1000f));
                    rings = !walkBack;
                }
                break;
            }
            case RETURN: {
                retAge += dtMs;
                float k = Math.min(1f, retAge / (float) retDur);
                float e = walkBack ? k : k * k * (3f - 2f * k);
                x = startX * (1f - e);
                y = startY * (1f - e);
                if (k >= 1f) { x = 0f; y = 0f; rings = false; phase = Phase.DONE; }
                break;
            }
            default:
                break;
        }
    }

    /** True while he walks on the ground on his way home. */
    public boolean walking() { return phase == Phase.RETURN && walkBack; }

    private void land() { y = maxY; phase = Phase.LAND; age = 0L; rings = false; vy = 0f; }

    private float clampX(float v) { return Math.max(minX, Math.min(maxX, v)); }
    private float clampY(float v) { return Math.max(minY, Math.min(maxY, v)); }
}
