package com.fadcam.ui.lobby;

import android.os.SystemClock;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Random;

/**
 * Runs Joybot's lift, hover and return ({@link JoybotLift}) and his scoot, glide, dust and walk home ({@link JoybotAway})
 * on the frame clock (owner, 12-03): the maths lives in those classes (tested on the PC); this only moves the view.
 * One mover at a time: starting another (or a toss) takes over through {@link JoybotView#takeFlight}.
 */
final class JoybotRoam implements Runnable {
    private final JoybotView bot;
    private final int turn;
    private final float dp;
    private final View parent;
    @Nullable private final JoybotLift lift;
    @Nullable private final JoybotAway away;
    private long last;
    private boolean dusted;
    private float sx, sy;

    private JoybotRoam(@NonNull JoybotView bot, @NonNull View parent, @Nullable JoybotLift lift, @Nullable JoybotAway away) {
        this.bot = bot;
        this.parent = parent;
        this.dp = bot.getResources().getDisplayMetrics().density;
        this.turn = bot.takeFlight();
        this.lift = lift;
        this.away = away;
        this.last = SystemClock.uptimeMillis();
        this.sx = bot.getTranslationX();
        this.sy = bot.getTranslationY();
    }

    private static void bounds(@NonNull JoybotView b, @NonNull View p, @NonNull float[] o) {
        o[0] = -b.getLeft();
        o[1] = p.getWidth() - b.getLeft() - b.getWidth();
        o[2] = -b.getTop();
        o[3] = p.getHeight() - b.getTop() - b.getHeight();
    }

    /** Picked up: follows {@link #drag} until {@link #release}. Null when he has no parent. */
    @Nullable
    static JoybotRoam lift(@NonNull JoybotView bot) {
        if (!(bot.getParent() instanceof View)) return null;
        View p = (View) bot.getParent();
        float dp = bot.getResources().getDisplayMetrics().density;
        JoybotLift l = new JoybotLift(new Random(), dp, bot.getTranslationX(), bot.getTranslationY());
        float[] b = new float[4];
        bounds(bot, p, b);
        l.minX = b[0]; l.maxX = b[1]; l.minY = b[2]; l.maxY = b[3];
        JoybotRoam r = new JoybotRoam(bot, p, l, null);
        bot.setRingsLit(true);
        bot.react();
        bot.postOnAnimation(r);
        return r;
    }

    /** He walks away from a slow finger ({@code dirX} -1 or 1), rests, walks home. */
    static void walk(@NonNull JoybotView bot, float dirX) {
        start(bot, a -> a.walkAway(dirX));
    }

    /** A quick nudge ({@code vx, vy} px a second): glide, dust, rest, home. */
    static void glide(@NonNull JoybotView bot, float vx, float vy) {
        start(bot, a -> a.nudged(vx, vy));
    }

    private interface Starter { void go(@NonNull JoybotAway a); }

    private static void start(@NonNull JoybotView bot, @NonNull Starter how) {
        if (!(bot.getParent() instanceof View)) return;
        View p = (View) bot.getParent();
        float dp = bot.getResources().getDisplayMetrics().density;
        JoybotAway a = new JoybotAway(new Random(), dp, bot.getTranslationX(), bot.getTranslationY());
        float[] b = new float[4];
        bounds(bot, p, b);
        a.minX = b[0]; a.maxX = b[1]; a.minY = b[2]; a.maxY = b[3];
        how.go(a);
        bot.postOnAnimation(new JoybotRoam(bot, p, null, a));
    }

    /** The finger moved to this offset (px) from where he was when he was picked up. */
    void drag(float dx, float dy) {
        if (lift != null) lift.drag(sx + dx, sy + dy);
    }

    /** Let go: he hovers a little, then falls or flies down and goes home. */
    void release() {
        if (lift != null) lift.release();
    }

    /** Someone else takes him (a throw). */
    void cancel() {
        bot.setRingsLit(false);
        bot.setRotation(0f);
        bot.setScaleX(1f);
        bot.setScaleY(1f);
    }

    @Override
    public void run() {
        if (!bot.flightIs(turn)) { return; }
        long now = SystemClock.uptimeMillis();
        long dt = Math.min(50L, now - last);
        last = now;
        if (lift != null) {
            lift.step(dt);
            bot.setTranslationX(lift.x);
            bot.setTranslationY(lift.y);
            float held = lift.phase == JoybotLift.Phase.HELD ? 1.08f : 1f;
            float sy2 = lift.squashY;
            bot.setScaleX(held * (2f - sy2));
            bot.setScaleY(held * sy2);
            float sway = (float) Math.sin(now / 1000f * 2.4f) * (lift.phase == JoybotLift.Phase.HELD || lift.phase == JoybotLift.Phase.HOVER ? 4f : 0f);
            float walkRock = lift.walking() ? (float) Math.sin(now / 1000f * 14f) * 4f : 0f;
            bot.setRotation(sway + walkRock);
            bot.setRingsLit(lift.rings || lift.phase == JoybotLift.Phase.HELD);
            if (lift.done()) {
                bot.setTranslationX(0f); bot.setTranslationY(0f);
                bot.setRotation(0f); bot.setScaleX(1f); bot.setScaleY(1f);
                bot.setRingsLit(false);
                return;
            }
        } else if (away != null) {
            away.step(dt);
            if (away.dusting() && !dusted) {
                dusted = true;
                bot.trick(JoybotView.TRICK_DUST);                               // brushes the dust off (no zaps)
                bot.say("phew!");
            }
            bot.setTranslationX(away.x);
            bot.setTranslationY(away.y);
            float rock = away.walking() ? (float) Math.sin(now / 1000f * 14f) * 4f : 0f;
            float lean = away.phase == JoybotAway.Phase.GLIDE ? Math.max(-12f, Math.min(12f, away.vx / dp * .03f)) : 0f;
            bot.setRotation(rock + lean);
            bot.setRingsLit(away.phase == JoybotAway.Phase.HOME && away.flyHome);
            if (away.done()) {
                bot.setTranslationX(0f); bot.setTranslationY(0f);
                bot.setRotation(0f);
                bot.setRingsLit(false);
                return;
            }
        }
        bot.postOnAnimation(this);
    }
}
