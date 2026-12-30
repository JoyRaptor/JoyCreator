package com.fadcam.ui.dialogkit;

import android.animation.Keyframe;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.ui.lobby.DialogActs;
import com.fadcam.ui.lobby.JoybotView;

/**
 * Joybot inside a pop-up (UI-DIALOGS). A thin wrapper around the real {@link JoybotView}, which keeps his hover
 * (never stops, even with reduced motion: ruling of 11-14), his calm rings and his sparks. This class adds only
 * his size, his act for the kind, and how he arrives. <b>No JoybotView rewrite.</b>
 *
 * <h3>The flight from his button (BOT-5's job)</h3>
 * Big asks (delete, warning, error, export) want him to fly out of his button, growing toward the camera with
 * trails and a whoosh. That belongs to the Joybot sprites session: it registers a {@link Flight} with
 * {@link #setFlight}. Until it does, or when there is no button on screen ({@code from == null}), FLY pops.
 */
public final class DialogJoybot extends FrameLayout {

    /** The flight from his button to his seat. Return false to decline (the kit then pops him). */
    public interface Flight {
        /**
         * @param bot    the real JoybotView, already in his seat's place and size (window coordinates in {@code seat})
         * @param from   his button on screen, in window coordinates
         * @param seat   where he lands, in window coordinates
         * @param landed run once he has landed
         */
        boolean fly(@NonNull JoybotView bot, @NonNull Rect from, @NonNull Rect seat, @NonNull Runnable landed);
    }

    @Nullable private static Flight flight;

    /** The sprites session's hook. Pass null to go back to the pop. */
    public static void setFlight(@Nullable Flight f) { flight = f; }

    private final JoybotView bot;
    private final Burst burst;
    /** The resting heat shimmer under him (DLG-b), behind him. */
    private final RestingHazeView haze;

    public DialogJoybot(@NonNull Context c) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);
        haze = new RestingHazeView(c);
        addView(haze, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        bot = new JoybotView(c);
        addView(bot, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        burst = new Burst(c);
        addView(burst, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    @NonNull public JoybotView bot() { return bot; }

    /** He pops in without the ring: in a small banner it was a stray circle over his face (owner 12-30). */
    public void noRing() { burst.off = true; }

    /** Start his act for this kind (a loop). */
    public void play(@NonNull String act) {
        opened = false;
        DialogActs.play(bot, act, () -> {
            opened = true;
            comeIn();
        });
    }

    /** Longer than this nobody waits for his picture: then he comes as his plain white drawing. */
    private static final long WAIT = 1200L;
    private boolean opened = true;
    @Nullable private Runnable entrance;

    private void comeIn() {
        Runnable r = entrance;
        entrance = null;
        if (r != null) r.run();
    }

    /**
     * Bring him in. {@code from} is his button on screen (or null), {@code seat} where he lands, both in window
     * coordinates; {@code landed} runs once he is in place.
     */
    public void arrive(@NonNull DialogKind.Arrival kind, @Nullable Rect from, @NonNull Rect seat, @Nullable Runnable landed) {
        Runnable done = () -> {
            haze.landed();
            if (landed != null) landed.run();
        };
        if (kind == DialogKind.Arrival.FLY && from != null && flight != null && flight.fly(bot, from, seat, done)) return;
        if (kind == DialogKind.Arrival.HOP) hop(done);
        else if (kind == DialogKind.Arrival.NONE) done.run();
        else if (opened) pop(done);
        else {
            // His picture is still being opened, and until then he is a flat white drawing, which is lost on a light
            // screen: he stays away and pops in as himself.
            setScaleX(0f);
            setScaleY(0f);
            entrance = () -> pop(done);
            postDelayed(this::comeIn, WAIT);
        }
    }

    /** From nothing to 118% to 100%, with a ring burst: "he always likes this one". */
    private void pop(@NonNull Runnable done) {
        setScaleX(0f);
        setScaleY(0f);
        PropertyValuesHolder sx = PropertyValuesHolder.ofKeyframe(View.SCALE_X,
                Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(.6f, 1.18f), Keyframe.ofFloat(1f, 1f));
        PropertyValuesHolder sy = PropertyValuesHolder.ofKeyframe(View.SCALE_Y,
                Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(.6f, 1.18f), Keyframe.ofFloat(1f, 1f));
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(this, sx, sy);
        a.setDuration(500L);
        a.setStartDelay(150L);
        a.setInterpolator(new PathInterpolator(.3f, 1f, .5f, 1f));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) { done.run(); }
        });
        a.start();
        burst.fire(200L);
    }

    /** In from the near edge to his corner: a jump that stretches up and squashes as he lands. */
    private void hop(@NonNull Runnable done) {
        float d = getResources().getDisplayMetrics().density;
        PropertyValuesHolder tx = PropertyValuesHolder.ofKeyframe(View.TRANSLATION_X,
                Keyframe.ofFloat(0f, -70 * d), Keyframe.ofFloat(.55f, -26 * d), Keyframe.ofFloat(.85f, 0f), Keyframe.ofFloat(1f, 0f));
        PropertyValuesHolder ty = PropertyValuesHolder.ofKeyframe(View.TRANSLATION_Y,
                Keyframe.ofFloat(0f, 14 * d), Keyframe.ofFloat(.55f, -36 * d), Keyframe.ofFloat(.85f, 3 * d), Keyframe.ofFloat(1f, 0f));
        PropertyValuesHolder sc = PropertyValuesHolder.ofKeyframe(View.SCALE_X,
                Keyframe.ofFloat(0f, .85f), Keyframe.ofFloat(.55f, 1.18f), Keyframe.ofFloat(.85f, .96f), Keyframe.ofFloat(1f, 1f));
        PropertyValuesHolder sy = PropertyValuesHolder.ofKeyframe(View.SCALE_Y,
                Keyframe.ofFloat(0f, .85f), Keyframe.ofFloat(.55f, 1.18f), Keyframe.ofFloat(.85f, .96f), Keyframe.ofFloat(1f, 1f));
        PropertyValuesHolder rot = PropertyValuesHolder.ofKeyframe(View.ROTATION,
                Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(.55f, -6f), Keyframe.ofFloat(1f, 0f));
        PropertyValuesHolder al = PropertyValuesHolder.ofKeyframe(View.ALPHA,
                Keyframe.ofFloat(0f, 0f), Keyframe.ofFloat(.2f, 1f), Keyframe.ofFloat(1f, 1f));
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder(this, tx, ty, sc, sy, rot, al);
        a.setDuration(620L);
        a.setStartDelay(100L);
        a.setInterpolator(new PathInterpolator(.3f, .8f, .35f, 1f));
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) { done.run(); }
        });
        a.start();
    }

    /** The ring burst of a pop: a white-hot ring that grows from his middle and fades (page keyframes "burst"). */
    private static final class Burst extends View {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint glow = new Paint(Paint.ANTI_ALIAS_FLAG);
        private long start = -1L;
        boolean off;
        private static final long LIFE = 550L;

        Burst(Context c) {
            super(c);
            float d = c.getResources().getDisplayMetrics().density;
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(2f * d);
            ring.setColor(ContextCompat.getColor(c, R.color.s_hot_core));
            glow.setStyle(Paint.Style.STROKE);
            glow.setStrokeWidth(7f * d);
            glow.setColor(ContextCompat.getColor(c, R.color.s_hot));
        }

        void fire(long delay) {
            if (off) return;
            postDelayed(() -> { start = android.os.SystemClock.uptimeMillis(); invalidate(); }, delay);
        }

        @Override
        protected void onDraw(Canvas c) {
            if (start < 0) return;
            float t = (android.os.SystemClock.uptimeMillis() - start) / (float) LIFE;
            if (t >= 1f) { start = -1L; return; }
            float r = Math.min(getWidth(), getHeight()) * .35f * (.3f + 1.6f * t);
            int a = Math.round(255 * (1f - t));
            glow.setAlpha(a / 3);
            ring.setAlpha(a);
            c.drawCircle(getWidth() / 2f, getHeight() / 2f, r, glow);
            c.drawCircle(getWidth() / 2f, getHeight() / 2f, r, ring);
            postInvalidateOnAnimation();
        }
    }
}
