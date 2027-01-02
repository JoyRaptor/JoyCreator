package cc.joycreator.portal;

import android.animation.TimeAnimator;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Region;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.PixelCopy;
import android.view.View;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Going into a computer: its picture on the page grows to where its live screen will be, darkened, its name pulsing
 * on it while it waits; then the live screen opens from the middle as a growing circle. Leaving is the same way back. It lies over everything, draws only while something moves or waits,
 * and holds a picture of the page as it was left.
 */
final class PortalZoom extends View {

    /** The page and the place of the computer's picture on it, handed from the page to the live screen. */
    static final class Door {
        final Bitmap page, picture;
        final RectF from;
        /** What its place is filled with once it has left, and how far around it. */
        final Paint ground = new Paint(Paint.ANTI_ALIAS_FLAG);
        final float room;

        Door(Bitmap page, RectF from) {
            this.page = page;
            this.from = from;
            android.graphics.Rect cut = new android.graphics.Rect();
            from.roundOut(cut);
            cut.intersect(0, 0, page.getWidth(), page.getHeight());
            picture = Bitmap.createBitmap(cut.width(), cut.height(), Bitmap.Config.RGB_565);
            new Canvas(picture).drawBitmap(page, -cut.left, -cut.top, null);
            // It leaves its place empty, frame and all: no second one stands behind it.
            room = Math.min(cut.width(), cut.height()) * 0.08f;
            ground.setColor(page.getPixel(Math.max(0, Math.round(cut.left - room * 1.5f)), cut.centerY()));
        }
    }

    /** There and back, as it always was: the owner wants no other. */
    private static final long MOVE_MS = 320;
    /** In seconds: one pulse; the drop that opens the desktop; the name going; when the signs may come; how long a wait is before it is named. */
    private static final float PULSE = 1.5f, OPEN = .7f, NAME = .25f, SIGNS = .5f, PATIENCE = .5f;
    /** So much of the growth is left when the drop may fall: nothing stands still in between. */
    private static final float EARLY = .7f;
    /** In milliseconds: no longer than this does it wait to set off; no more than this does it move in one frame, however late that is. */
    private static final long SETTLE = 180, STEP = 20;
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
                if (result != PixelCopy.SUCCESS || a.isFinishing() || a.isDestroyed()) {
                    go.run();
                    return;
                }
                waiting = new Door(page, from);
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

    private static final int NAME_COLOUR = 0xFFCFE0FF, GLOW = 0xFF5B7CFF, BEAT = 0x96AFFF, EDGE = 0xAA78FF;

    private final Door door;
    private final Place place;
    private final Drawable wall;
    private final String name;
    /** The desktop is there, or something else has to be said: the signs may come. */
    private final Runnable signs;
    private final boolean calm;
    private final float dp;
    private final Paint letters = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG), hole = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** When it began to wait, and how long the desktop has been opening, in seconds; below 0 while it is not. */
    private long since;
    private float open = -1, glowed;
    private boolean told;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF at = new RectF(), seen = new RectF();
    private final android.graphics.Rect cut = new android.graphics.Rect();
    /** The live screen's last picture, on the way back. */
    @Nullable private Bitmap last;
    private RectF start;
    private float grown;
    private boolean live, moving;
    /** What comes after the way back. */
    @Nullable private Runnable away;
    /** To be done once it has been drawn where it starts. */
    @Nullable private Runnable off;
    /** Where the live picture stood the last time, by computer and window: there it grows to before that is known. */
    private static final java.util.Map<String, RectF> KNOWN = new java.util.HashMap<>();
    /** What it grows to, following softly where the picture's shape becomes known on the way. */
    @Nullable private RectF aim;
    private ValueAnimator anim, drop;
    /** How far into the move, in milliseconds. */
    private float went;

    PortalZoom(Activity a, Door door, Place place, String name, Runnable signs) {
        super(a);
        this.door = door;
        this.place = place;
        this.name = name;
        this.signs = signs;
        calm = PortalOmniNames.still(a);
        dp = getResources().getDisplayMetrics().density;
        wall = PortalSkin.wall(a);
        letters.setTypeface(PortalSkin.archivo(a));
        if (android.os.Build.VERSION.SDK_INT >= 26) letters.setFontVariationSettings("'wdth' 125, 'wght' 800");
        letters.setTextAlign(Paint.Align.CENTER);
        letters.setColor(NAME_COLOUR);
        ring.setStyle(Paint.Style.STROKE);
        hole.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        setClickable(true);                         // nothing is tapped on the way
        setElevation(40 * dp);                      // the bar of the live screen has some of its own
        setOutlineProvider(null);
    }

    /** The page still fits this window (it does not when the phone was turned meanwhile). */
    boolean fits() {
        return getWidth() == door.page.getWidth() && getHeight() == door.page.getHeight();
    }

    /** It sets off once it has been drawn where it starts and the phone draws steadily: a new screen is still being put together then. */
    void grow() {
        moving = true;
        off = () -> settle(SystemClock.uptimeMillis(), 0, 0);
    }

    private void settle(long began, long before, int good) {
        long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis(), late = SystemClock.uptimeMillis() - now;
        int well = before != 0 && now - before < 24 && late < 8 ? good + 1 : 0;
        if (well < 3 && SystemClock.uptimeMillis() - began < SETTLE) {
            invalidate();
            postOnAnimation(() -> settle(began, now, well));
            return;
        }
        if (!moving || getVisibility() != VISIBLE) return;
        run(0, 1, () -> {
            moving = false;
            since = SystemClock.uptimeMillis();
            invalidate();
            if (live) open();
        });
    }

    /** The first live picture is on the glass. */
    void live() {
        if (live) return;
        live = true;
        if (!moving || went >= EARLY * MOVE_MS) open();
    }

    /** The live screen comes from the middle outward. */
    private void open() {
        if (getVisibility() != VISIBLE || open >= 0) return;
        setClickable(false);                        // it is there: a finger may already use it
        if (calm) {
            drop();
            return;
        }
        glowed = lit();
        open = 0;
        drop = clock(Math.round(OPEN * 1000), t -> {
            open = t * OPEN;
            if (open >= SIGNS) tell();
            invalidate();
        }, this::drop);
        drop.start();
    }

    private void tell() {
        if (told) return;
        told = true;
        signs.run();
    }

    private static float ease(float x) {
        float t = Math.max(0, Math.min(1, x));
        return t * t * (3 - 2 * t);
    }

    /** How long it has been waiting beyond what needs no word, in seconds; below 0 while nothing is to be said. */
    private float waited() {
        return since == 0 ? -1 : (SystemClock.uptimeMillis() - since) / 1000f - PATIENCE;
    }

    /** Where in a beat it is, 0 to 1. */
    private float beat() {
        return calm ? 0 : Math.max(0, waited()) % PULSE / PULSE;
    }

    private float swell() {
        return calm ? 1 : .5f - .5f * (float) Math.cos(2 * Math.PI * beat());
    }

    /** How bright the name is. */
    private float lit() {
        return ease(waited() / .25f) * (.42f + .58f * swell());
    }

    /** Something has to be said instead. */
    void drop() {
        if (anim != null) anim.cancel();
        if (drop != null) drop.cancel();
        setVisibility(GONE);
        if (away != null) {                         // it was on its way out: out it goes
            Runnable done = away;
            away = null;
            done.run();
            return;
        }
        tell();
    }

    void shrink(@Nullable Bitmap picture, @Nullable RectF from, Runnable done) {
        if (drop != null) drop.cancel();
        moving = false;                             // also when it had not set off yet
        away = done;
        last = picture;
        start = from;
        open = -1;
        since = 0;
        off = null;
        setClickable(true);
        setVisibility(VISIBLE);
        run(picture == null ? grown : 1, 0, done);
    }

    private void run(float a, float b, Runnable then) {
        if (anim != null) anim.cancel();
        grown = a;
        went = 0;
        PathInterpolator curve = new PathInterpolator(0.3f, 0, 0.1f, 1);
        anim = clock(MOVE_MS, t -> {
            went = t * MOVE_MS;
            grown = a + (b - a) * curve.getInterpolation(t);
            if (moving && live && went >= EARLY * MOVE_MS) open();
            invalidate();
        }, then);
        anim.start();
    }

    private interface Goes { void to(float t); }

    /** From 0 to 1. A late frame holds it up instead of making it jump. */
    private static ValueAnimator clock(long ms, Goes goes, Runnable then) {
        TimeAnimator a = new TimeAnimator();
        float[] at = {0};
        boolean[] over = {false};
        a.setTimeListener((x, total, step) -> {
            if (over[0]) return;
            at[0] = Math.min(ms, at[0] + Math.min(step, STEP));
            goes.to(at[0] / ms);
            if (at[0] >= ms) {
                over[0] = true;
                x.end();
            }
        });
        then(a, then);
        return a;
    }

    private static void then(ValueAnimator anim, Runnable then) {
        anim.addListener(new android.animation.AnimatorListenerAdapter() {
            private boolean cancelled;

            @Override public void onAnimationCancel(android.animation.Animator x) {
                cancelled = true;
            }

            @Override public void onAnimationEnd(android.animation.Animator x) {
                if (!cancelled) then.run();
            }
        });
    }

    @Override protected void onDetachedFromWindow() {
        if (anim != null) anim.cancel();
        if (drop != null) drop.cancel();
        super.onDetachedFromWindow();
    }

    /** Where it grows to: the live picture's place, or this picture fitted into the window until that is known. */
    private RectF goal() {
        RectF there = start != null ? start : place.now();
        if (there != null) {
            if (start == null) KNOWN.put(key(), new RectF(there));
            return there;
        }
        there = KNOWN.get(key());
        if (there != null) return new RectF(there);
        float s = Math.min(getWidth() / door.from.width(), getHeight() / door.from.height());
        float w = door.from.width() * s, h = door.from.height() * s;
        float l = (getWidth() - w) / 2, t = (getHeight() - h) / 2;
        return new RectF(l, t, l + w, t + h);
    }

    private String key() {
        return name + getWidth() + "x" + getHeight();
    }

    private RectF aim() {
        RectF to = goal();
        if (start != null || aim == null || grown == 0) return aim = to;
        float k = open >= 0 ? 1 : .22f;
        aim.set(aim.left + (to.left - aim.left) * k, aim.top + (to.top - aim.top) * k,
                aim.right + (to.right - aim.right) * k, aim.bottom + (to.bottom - aim.bottom) * k);
        return aim;
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        if (off != null) {
            postOnAnimation(off);
            off = null;
        }
        RectF to = aim(), from = door.from;
        at.set(from.left + (to.left - from.left) * grown, from.top + (to.top - from.top) * grown,
                from.right + (to.right - from.right) * grown, from.bottom + (to.bottom - from.bottom) * grown);
        ground(c);
        if (grown < 1 && fits()) {
            paint.setAlpha(Math.round(255 * (1 - grown)));
            c.drawBitmap(door.page, 0, 0, paint);
            // Until it moves the page stands as it was, with the light of the finger on it.
            if (grown > 0 || start != null || last != null) {
                door.ground.setAlpha(Math.round(255 * (1 - grown)));
                c.drawRoundRect(from.left - door.room, from.top - door.room, from.right + door.room, from.bottom + door.room, door.room * 2, door.room * 2, door.ground);
            }
            paint.setAlpha(255);
            if (grown == 0 && start == null && last == null) return;
        }
        if (start != null || last != null) {        // the way back: the live picture turns into the wallpaper as it lands
            c.drawBitmap(door.picture, null, at, paint);
            if (last == null) return;
            paint.setAlpha(Math.round(255 * Math.min(1, grown * 2)));
            c.drawBitmap(last, null, at, paint);
            paint.setAlpha(255);
            return;
        }
        // Enlarged, the picture is larger than the glass: what opens and closes is what can be seen of it.
        seen.set(at);
        if (!seen.intersect(0, 0, getWidth(), getHeight())) seen.set(at);
        float half = seen.width() / 2, x = seen.centerX(), y = seen.centerY();
        // Measured in halves of its width, as far as the corners and a little over.
        float gone = open < 0 ? 0 : 1 - (float) Math.pow(1 - Math.min(1, open / OPEN), 2.2);       // it moves from its first frame on
        float r = open < 0 ? 0 : Math.max(.01f, gone) * ((float) Math.hypot(half, seen.height() / 2) / half + .2f);
        if (r > 0) c.saveLayer(seen, null);
        // Its frame and round corners belong to the small one on the page: grown, they are left outside.
        int in = Math.round(4.5f * dp * grown);
        cut.set(in, in, door.picture.getWidth() - in, door.picture.getHeight() - in);
        c.drawBitmap(door.picture, cut, at, paint);
        paint.setColor(PortalSkin.GROUND);
        paint.setAlpha(Math.round(255 * DARK * grown));
        c.drawRect(at, paint);
        paint.setColor(0xFFFFFFFF);
        if (waited() > 0 && open < 0 && !calm) ring(c, x, y, half);
        if (r > 0) {
            float soft = Math.max(0, (r - .16f) / r);
            hole.setShader(new RadialGradient(x, y, r * half, new int[]{0xFF000000, 0xFF000000, 0x80000000, 0}, new float[]{0, soft, (1 + soft) / 2, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r * half, hole);
            c.restore();
            c.save();
            c.clipRect(at);
            band(c, x, y, (r - .06f) * half, .1f * half, EDGE, .5f * (1 - gone));
            c.restore();
        }
        name(c, x, y);
        if (since != 0 && open < 0 && !calm) postInvalidateOnAnimation();
    }

    /** Around the picture: his wall, the same one in the same place as on the live screen. */
    private void ground(Canvas c) {
        if (open >= 0 && grown >= 1) return;
        c.save();
        if (open >= 0) c.clipRect(at, Region.Op.DIFFERENCE);                // what is behind the picture is opening already
        wall.setBounds(0, 0, getWidth(), getHeight());
        wall.draw(c);
        c.restore();
    }

    /** With each beat a soft ring of light leaves the name. */
    private void ring(Canvas c, float x, float y, float half) {
        float u = beat();
        c.save();
        c.clipRect(at);
        band(c, x, y, (.12f + u * 1.15f) * half, .14f * half, BEAT, .34f * (float) Math.pow(1 - u, 1.5));
        c.restore();
    }

    /** A ring as soft inside as outside. */
    private void band(Canvas c, float x, float y, float r, float soft, int rgb, float a) {
        if (r <= 1 || a <= .004f) return;
        float out = r + soft, in = Math.max(0, (r - soft) / out), mid = r / out;
        int full = Math.round(255 * a) << 24 | rgb, some = Math.round(255 * a * .35f) << 24 | rgb;
        ring.setStyle(Paint.Style.FILL);
        ring.setShader(new RadialGradient(x, y, out, new int[]{rgb, rgb, some, full, some, rgb},
                new float[]{0, in, (in + mid) / 2, mid, (mid + 1) / 2, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, out, ring);
    }

    /** In the middle of the picture, when it takes a while. */
    private void name(Canvas c, float x, float y) {
        float a = lit(), size = 1 + .025f * swell();
        if (open >= 0) {
            a = glowed * (1 - ease(open / NAME));
            size *= 1 + .12f * ease(open / OPEN);
        }
        if (a <= .004f) return;
        letters.setTextSize(34 * dp);
        float wide = letters.measureText(name), room = Math.max(40 * dp, goal().width() * .86f);
        float s = size * Math.min(1, room / Math.max(1, wide));
        letters.setShadowLayer(14 * dp, 0, 0, Math.round(200 * a) << 24 | GLOW & 0xFFFFFF);
        letters.setAlpha(Math.round(255 * a));
        c.save();
        c.translate(x, y);
        c.scale(s, s);
        c.drawText(name, 0, -(letters.ascent() + letters.descent()) / 2, letters);
        c.restore();
    }
}
