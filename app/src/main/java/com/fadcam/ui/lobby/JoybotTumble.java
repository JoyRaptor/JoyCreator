package com.fadcam.ui.lobby;

import androidx.annotation.NonNull;

import java.util.Random;

/**
 * A flicked Joybot tumbles in three axes (owner, 12-03), from art that exists (no new art): about the front-to-back axis
 * (plain rotation), and about the other two as a flip that squeezes him through nothing (scaleX or scaleY through 0, then
 * mirrored, which reads as his back or underside), with squash and stretch, while the frames shown change among the
 * bowing, dancing, nervous and other sets. Speed drives the spin; when he slows he finishes the turn he is on and lands
 * upright and unmirrored. Pure Java.
 */
public final class JoybotTumble {
    /** What to show now. */
    public static final class Pose {
        /** Roll, degrees (adds to the view's rotation). */
        public float rollDeg;
        /** Horizontal and vertical scale; negative = seen from behind or underneath. */
        public float scaleX = 1f, scaleY = 1f;
    }

    /** Moments (animations he already has) that read as other views of him: bowing, dancing, nervous, dizzy. */
    public static final String[] FRAMES = {"bow", "cheer", "shake", "dizzy", "roll"};

    private final Random dice;
    private final float dir;
    private float angX, angY, angZ;               // radians
    private float rateX, rateY, rateZ;            // radians a second at full speed
    private float power;                          // 0 slow .. 1 fast, smoothed
    private long frameDue;
    private String lastFrame;
    private boolean settled;

    public JoybotTumble(@NonNull Random dice, float vx) {
        this.dice = dice;
        this.dir = vx < 0 ? -1f : 1f;
        this.rateY = (float) (Math.PI * (3.2 + dice.nextFloat() * 1.6)) * dir;      // about 1.6 to 2.4 turns a second
        this.rateX = (float) (Math.PI * (2.2 + dice.nextFloat() * 1.4)) * (dice.nextBoolean() ? 1f : -1f);
        this.rateZ = (float) (Math.PI * (2.0 + dice.nextFloat() * 1.0)) * dir;
        this.angX = this.angY = 0f;
        this.power = 0f;
        this.frameDue = 0L;
    }

    /** True once he has come to rest upright. */
    public boolean settled() { return settled; }

    /** Move on by {@code dtMs} at {@code speedDpS}; fill {@code out}. */
    public void advance(long dtMs, float speedDpS, @NonNull Pose out) {
        float dt = dtMs / 1000f;
        float want = Math.max(0f, Math.min(1f, (speedDpS - 120f) / 900f));
        power += (want - power) * Math.min(1f, dt * 8f);
        if (power > .05f) {
            settled = false;
            angX += rateX * power * dt;
            angY += rateY * power * dt;
            angZ += rateZ * power * dt;
        } else {
            // slowing: finish the turn he is on, at a gentle rate, then hold
            boolean x = finish(0, dt), y = finish(1, dt), z = finish(2, dt);
            settled = x && y && z;
        }
        pose(out);
    }

    private boolean finish(int axis, float dt) {
        float a = axis == 0 ? angX : axis == 1 ? angY : angZ;
        float rate = Math.abs(axis == 0 ? rateX : axis == 1 ? rateY : rateZ) * .35f;
        float sign = (axis == 0 ? rateX : axis == 1 ? rateY : rateZ) < 0 ? -1f : 1f;
        float turn = (float) (2 * Math.PI);
        float target = sign > 0 ? (float) Math.ceil(a / turn - 1e-4) * turn : (float) Math.floor(a / turn + 1e-4) * turn;
        float left = (target - a) * sign;
        boolean done = left <= 1e-3f;
        if (!done) a += sign * Math.min(left, rate * dt + 1e-3f);
        else a = target;
        if (axis == 0) angX = a; else if (axis == 1) angY = a; else angZ = a;
        return done;
    }

    private void pose(@NonNull Pose out) {
        out.rollDeg = (float) Math.toDegrees(angZ);
        float cy = (float) Math.cos(angY), cx = (float) Math.cos(angX);
        // squash and stretch: stretched along the way he spins when fast
        float stretch = 1f + .12f * power;
        out.scaleX = cy * stretch;
        out.scaleY = cx / stretch;
    }

    /** True when the picture is seen from behind or underneath (a flip has gone past edge-on). */
    public boolean turnedAround(@NonNull Pose p) { return p.scaleX < 0f || p.scaleY < 0f; }

    /**
     * Which of his animations to show now ("bow", "cheer", ...), or null to keep the one playing. A new one every 300 to
     * 480 ms while he is moving fast, never the same twice running.
     */
    public String frameAt(long ageMs) {
        if (power < .15f || ageMs < frameDue) return null;
        frameDue = ageMs + 300L + dice.nextInt(180);
        String f;
        int guard = 0;
        do { f = FRAMES[dice.nextInt(FRAMES.length)]; } while (f.equals(lastFrame) && ++guard < 20);
        lastFrame = f;
        return f;
    }
}
