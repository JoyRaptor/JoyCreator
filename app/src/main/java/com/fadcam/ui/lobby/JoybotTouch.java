package com.fadcam.ui.lobby;

import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Touching Joybot (owner, 11-15 midday): a tap goes through his click (so TalkBack and a keyboard reach it the same
 * way) and wakes or plays him; a poke, a short push, nudges him the way the finger went; a flick, a fast one, flings
 * him round the chat; a slow drag from his body lifts him (job 21); a light touch on his edge or a drag along his bottom
 * scoots him ({@link JoybotGesture} tells them apart). What he does for each is {@link JoybotDirector}'s.
 */
public final class JoybotTouch implements View.OnTouchListener {

    private final JoybotView bot;
    private final float slop, dp;
    @Nullable private VelocityTracker vt;
    private float x0, y0;
    private long downAt;
    private boolean moved;
    private JoybotGesture.Zone zone = JoybotGesture.Zone.BODY;
    /** The lift in progress: he was picked up by a drag that began on his body. */
    @Nullable private JoybotRoam lifting;

    private JoybotTouch(@NonNull JoybotView bot) {
        this.bot = bot;
        this.slop = ViewConfiguration.get(bot.getContext()).getScaledTouchSlop();
        this.dp = bot.getResources().getDisplayMetrics().density;
    }

    /** Let him be tapped, poked, flicked, picked up and scooted. His click still runs for a tap. */
    public static void attach(@NonNull JoybotView bot) {
        bot.setOnTouchListener(new JoybotTouch(bot));
    }

    private float speedDp() {
        if (vt == null) return 0f;
        vt.computeCurrentVelocity(1000);
        return (float) Math.hypot(vt.getXVelocity(), vt.getYVelocity()) / dp;
    }

    @Override
    public boolean onTouch(View v, MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                x0 = e.getRawX();
                y0 = e.getRawY();
                downAt = e.getEventTime();
                moved = false;
                lifting = null;
                zone = JoybotGesture.zone(e.getX() / Math.max(1f, v.getWidth()), e.getY() / Math.max(1f, v.getHeight()));
                if (vt != null) vt.recycle();
                vt = VelocityTracker.obtain();
                track(e);
                JoybotDirector.ready(bot);                  // his tumble's drawings, open before a flick needs them
                android.util.Log.i(JoybotDirector.LIFE, "touch on his " + zone.name().toLowerCase(java.util.Locale.ROOT));
                return true;
            case MotionEvent.ACTION_MOVE:
                track(e);
                if (!moved && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > slop) {
                    moved = true;
                    // Decided once, as the finger leaves the spot: a slow drag from his body picks him up.
                    if (JoybotGesture.startsLift(zone, speedDp()) && !JoybotDirector.asleep(bot)) lifting = JoybotRoam.lift(bot);
                }
                if (lifting != null) lifting.drag(e.getRawX() - x0, e.getRawY() - y0);
                return true;
            case MotionEvent.ACTION_UP:
                track(e);
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                float vx = 0f, vy = 0f;
                if (vt != null) {
                    vt.computeCurrentVelocity(1000);
                    vx = vt.getXVelocity();
                    vy = vt.getYVelocity();
                }
                float speed = (float) Math.hypot(vx, vy) / dp;
                if (lifting != null) {
                    JoybotRoam r = lifting;
                    lifting = null;
                    if (JoybotGesture.releaseThrows(speed)) { r.cancel(); JoybotDirector.flung(bot, vx, vy); }
                    else r.release();
                    done();
                    return true;
                }
                JoybotGesture.Kind kind = JoybotGesture.onRelease(zone, (float) Math.hypot(dx, dy) / dp, slop / dp, speed, e.getEventTime() - downAt);
                android.util.Log.i(JoybotDirector.LIFE, "let go: " + kind.name().toLowerCase(java.util.Locale.ROOT) + ", "
                        + Math.round(Math.hypot(dx, dy) / dp) + " dp at " + Math.round(speed) + " dp/s");
                switch (kind) {
                    case TAP: v.performClick(); break;
                    case FLICK: JoybotDirector.flung(bot, vx, vy); break;
                    case POKE: JoybotDirector.poked(bot, dx, dy); break;
                    case GLIDE:
                        if (JoybotDirector.asleep(bot)) JoybotDirector.tapped(bot);
                        else JoybotRoam.glide(bot, vx, vy);
                        break;
                    case WALK: {
                        if (JoybotDirector.asleep(bot)) { JoybotDirector.tapped(bot); break; }
                        int[] at = new int[2];
                        v.getLocationOnScreen(at);
                        JoybotRoam.walk(bot, JoybotGesture.walkAway(e.getRawX(), at[0] + v.getWidth() / 2f));
                        break;
                    }
                    default: break;
                }
                done();
                return true;
            case MotionEvent.ACTION_CANCEL:
                android.util.Log.i(JoybotDirector.LIFE, "touch taken away (cancelled)");
                if (lifting != null) { lifting.release(); lifting = null; }
                done();
                return true;
            default:
                return true;
        }
    }

    /** Velocity on the screen, not on him: he moves while he is touched (a nudge), and his own coordinates move with him. */
    private void track(@NonNull MotionEvent e) {
        if (vt == null) return;
        MotionEvent s = MotionEvent.obtain(e);
        s.setLocation(e.getRawX(), e.getRawY());
        vt.addMovement(s);
        s.recycle();
    }

    private void done() {
        if (vt != null) { vt.recycle(); vt = null; }
    }
}
