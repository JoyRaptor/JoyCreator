package cc.joycreator.portal;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Going into a computer: its picture on the page grows to where its live screen will be, darkened until that screen
 * fades in over it; leaving is the same way back. It lies over everything, draws only while something moves or waits,
 * and holds a picture of the page as it was left.
 */
final class PortalZoom extends View {

    /** The page and the place of the computer's picture on it, handed from the page to the live screen. */
    static final class Door {
        final Bitmap page, picture;
        final RectF from;

        Door(Bitmap page, RectF from) {
            this.page = page;
            this.from = from;
            android.graphics.Rect cut = new android.graphics.Rect();
            from.roundOut(cut);
            cut.intersect(0, 0, page.getWidth(), page.getHeight());
            picture = Bitmap.createBitmap(cut.width(), cut.height(), Bitmap.Config.RGB_565);
            new Canvas(picture).drawBitmap(page, -cut.left, -cut.top, null);
            // It leaves its place empty, frame and all: no second one stands behind it.
            float room = Math.min(cut.width(), cut.height()) * 0.08f;
            Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG);
            ground.setColor(page.getPixel(Math.max(0, Math.round(cut.left - room * 1.5f)), cut.centerY()));
            new Canvas(page).drawRoundRect(new RectF(cut.left - room, cut.top - room, cut.right + room,
                    cut.bottom + room), room * 2, room * 2, ground);
        }
    }

    private static final long MOVE_MS = 320, FADE_MS = 260;
    private static final float DARK = 0.5f;
    @Nullable private static Door waiting;

    /** Take a picture of this window, then go on; without one when it cannot be had. */
    static void open(Activity a, RectF from, Runnable go) {
        waiting = null;
        View all = a.getWindow().getDecorView();
        int w = all.getWidth(), h = all.getHeight();
        if (w <= 0 || h <= 0 || from.width() < 8 || from.height() < 8 || !from.intersect(0, 0, w, h)) {
            go.run();
            return;
        }
        Bitmap page = Bitmap.createBitmap(w, h, Bitmap.Config.RGB_565);
        try {
            PixelCopy.request(a.getWindow(), page, result -> {
                if (result == PixelCopy.SUCCESS) waiting = new Door(page, from);
                go.run();
            }, new Handler(Looper.getMainLooper()));
        } catch (IllegalArgumentException e) {
            go.run();
        }
    }

    @Nullable static Door take() {
        Door d = waiting;
        waiting = null;
        return d;
    }

    interface Place {
        /** Where the live screen's picture is, in this window; or null while its shape is not known. */
        @Nullable RectF now();
    }

    private final Door door;
    private final Place place;
    private final Drawable wall;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF at = new RectF();
    /** The live screen's last picture, on the way back. */
    @Nullable private Bitmap last;
    private RectF start;
    private float grown;
    private boolean live, moving;
    private ValueAnimator anim;

    PortalZoom(Activity a, Door door, Place place) {
        super(a);
        this.door = door;
        this.place = place;
        wall = PortalSkin.wall(a);
        setClickable(true);                         // nothing is tapped on the way
    }

    /** The page still fits this window (it does not when the phone was turned meanwhile). */
    boolean fits() {
        return getWidth() == door.page.getWidth() && getHeight() == door.page.getHeight();
    }

    void grow() {
        moving = true;
        run(0, 1, () -> {
            moving = false;
            if (live) fade();
        });
    }

    /** The first live picture is on the glass. */
    void live() {
        live = true;
        if (!moving) fade();
    }

    private void fade() {
        animate().alpha(0).setDuration(FADE_MS).withEndAction(() -> setVisibility(GONE));
    }

    /** Something has to be said instead. */
    void drop() {
        if (anim != null) anim.cancel();
        animate().cancel();
        setVisibility(GONE);
    }

    void shrink(@Nullable Bitmap picture, RectF from, Runnable done) {
        last = picture;
        start = from;
        animate().cancel();
        setAlpha(1);
        setVisibility(VISIBLE);
        run(1, 0, done);
    }

    private void run(float a, float b, Runnable then) {
        if (anim != null) anim.cancel();
        grown = a;
        anim = ValueAnimator.ofFloat(a, b);
        anim.setDuration(MOVE_MS);
        anim.setInterpolator(new PathInterpolator(0.3f, 0, 0.1f, 1));
        anim.addUpdateListener(v -> {
            grown = (float) v.getAnimatedValue();
            invalidate();
        });
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(android.animation.Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (!cancelled) then.run();
            }
        });
        anim.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        super.onDetachedFromWindow();
    }

    /** Where it grows to: the live picture's place, or this picture fitted into the window until that is known. */
    private RectF goal() {
        RectF there = start != null ? start : place.now();
        if (there != null) return there;
        float s = Math.min(getWidth() / door.from.width(), getHeight() / door.from.height());
        float w = door.from.width() * s, h = door.from.height() * s;
        float l = (getWidth() - w) / 2, t = (getHeight() - h) / 2;
        return new RectF(l, t, l + w, t + h);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        wall.setBounds(0, 0, getWidth(), getHeight());
        wall.draw(c);
        if (grown < 1 && fits()) {
            paint.setAlpha(Math.round(255 * (1 - grown)));
            c.drawBitmap(door.page, 0, 0, paint);
            paint.setAlpha(255);
        }
        RectF to = goal(), from = door.from;
        at.set(from.left + (to.left - from.left) * grown, from.top + (to.top - from.top) * grown,
                from.right + (to.right - from.right) * grown, from.bottom + (to.bottom - from.bottom) * grown);
        c.drawBitmap(door.picture, null, at, paint);
        if (last != null) {                         // the live picture turns back into the wallpaper as it lands
            paint.setAlpha(Math.round(255 * Math.min(1, grown * 2)));
            c.drawBitmap(last, null, at, paint);
            paint.setAlpha(255);
        } else {
            paint.setColor(PortalSkin.GROUND);
            paint.setAlpha(Math.round(255 * DARK * grown));
            c.drawRect(at, paint);
            paint.setColor(0xFFFFFFFF);
        }
    }
}
