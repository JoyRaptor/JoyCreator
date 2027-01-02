package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

/**
 * How loud the computer is on this phone, set from the ear. A line of light lies across, through the ear, and its end is
 * exactly under the finger: to the right is louder, to the left quieter, and the light follows the finger one to one. A slide
 * that begins upward or downward counts too, up is louder. While it is up the bar's signs make way, and the ear at the end of
 * the light can be taken again. A tap stays what it was. It is the phone's own volume, the one its side keys turn.
 */
final class PortalVolume extends View {

    interface Ear {
        boolean hears();

        /** It is to be heard from now on. */
        void hear();

        /** No longer: it was slid to silent. */
        void hush();
    }

    /** The line, and room for the words under it. */
    static final int TALL = 100;
    /** The middle of the line, from the top of this view. */
    private static final int LINE = 24;
    /** From silent to as loud as can be, where there is room; and how near the edges of the glass it goes. */
    private static final int LONG = 200, EDGE = 22;
    /** A finger that rests this long is shown how loud it is before it moves; and one that rested this long only looked. */
    private static final int REST = 150, LOOK = 300;
    private final AudioManager manager;
    private final Ear ear;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF at = new RectF();
    private final Drawable on, off;
    /** The silent end of the line, and its length. */
    private float start, span = 1, level;
    /** The number stands at the end the finger is farther from. */
    private boolean first;
    private Grip grip;
    /** How loud it was before it was slid to silent. */
    private int before;
    private final Runnable leave = () -> {
        signs(true);
        animate().alpha(0).setDuration(200).withEndAction(() -> setVisibility(INVISIBLE));
    };
    /** Under the line, the first time only. */
    private String words = "";

    PortalVolume(Context c, Ear ear) {
        super(c);
        this.ear = ear;
        dp = getResources().getDisplayMetrics().density;
        manager = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        on = ContextCompat.getDrawable(c, R.drawable.ic_portal_ear);
        off = ContextCompat.getDrawable(c, R.drawable.ic_portal_ear_off);
        paint.setTypeface(PortalSkin.archivo(c));
        setVisibility(INVISIBLE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * How long the line is when its light has to end under a finger at `x` and be `from` full there: `most`, or less so that
     * both of its ends stay between `left` and `right`.
     */
    static float span(float x, float from, float left, float right, float most) {
        float l = most;
        if (from > 0) l = Math.min(l, (x - left) / from);
        if (from < 1) l = Math.min(l, (right - x) / (1 - from));
        return Math.max(1, l);
    }

    /**
     * For a slide that began upward or downward: how loud after the finger went `down` from where it began (less than 0: up).
     * All of it is always in reach: `above` further up is as loud as can be, `below` further down is silent.
     */
    static float loud(float from, float down, float above, float below) {
        return within(down > 0 ? from - from * down / Math.max(1, below) : from + (1 - from) * -down / Math.max(1, above));
    }

    /** How far down silence is: as quick as up, where the way up is `above`, but far enough to aim. In dp. */
    static float below(float from, float above) {
        return Math.max(60, Math.min(150, from >= 1 ? 150 : above * from / (1 - from)));
    }

    /** Whether the number stands at the silent end. It changes ends only well past the middle, so that it never flickers. */
    static boolean first(boolean now, float level) {
        return now ? level > .42f : level > .58f;
    }

    private static float within(float to) {
        return Math.max(0, Math.min(1, to));
    }

    private int most() {
        return Math.max(1, manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    }

    private int step() {
        return Math.round(level * most());
    }

    private float now() {
        return manager.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) most();
    }

    @SuppressLint("ClickableViewAccessibility")
    void on(View sign) {
        if (manager == null || manager.isVolumeFixed()) return;
        grip = new Grip(sign);
        sign.setOnTouchListener((v, e) -> grip.touch(v, e, false));
    }

    /** What is seen is what is held: the ear at the end of the light, and the line, take the finger as the ear itself does. */
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (grip == null) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            float over = 24 * dp;
            if (getVisibility() != VISIBLE || Math.abs(e.getY() - LINE * dp) > over || e.getX() < start - over || e.getX() > start + span + over) return false;
        }
        return grip.touch(this, e, true);
    }

    private final class Grip {
        private final View sign;
        private final int slop;
        private float x0, y0, from, above, below;
        private boolean seen, slides, upright, ear, over;

        Grip(View sign) {
            this.sign = sign;
            slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        }

        private final Runnable rests = () -> {
            sign().cancelLongPress();                   // its name would come over the line
            see();
        };

        private View sign() {
            return sign;
        }

        private void see() {
            seen = true;
            words = "";
            show(sign, x0, from);
        }

        /** @param mine on the line, which is up already */
        boolean touch(View v, MotionEvent e, boolean mine) {
            boolean looked = e.getEventTime() - e.getDownTime() >= LOOK;
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    ear = mine && Math.abs(e.getX() - start - span * level) < 26 * dp;
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    from = now();
                    seen = slides = over = false;
                    if (mine) see();
                    else sign.postDelayed(rests, REST);
                    return mine;
                case MotionEvent.ACTION_MOVE:
                    if (over) return true;
                    float across = e.getRawX() - x0, down = e.getRawY() - y0;
                    if (!slides) {
                        if (Math.hypot(across, down) < (seen && looked ? 4 * dp : slop)) return mine;
                        slides = true;
                        upright = Math.abs(down) > Math.abs(across);
                        sign.removeCallbacks(rests);
                        if (!mine) noTap(v, e);
                        if (!seen) see();
                        if (upright) {
                            int[] w = new int[2];
                            v.getLocationInWindow(w);
                            float y = w[1] + e.getY();
                            above = Math.max(24 * dp, y - 6 * dp);
                            below = Math.max(24 * dp, Math.min(below(from, above / dp) * dp, v.getRootView().getHeight() - y - 6 * dp));
                            y0 = e.getRawY();           // from here: no jump of what it took to know
                            down = 0;
                        }
                    } else if (upright && Math.abs(across) > Math.abs(down) + 20 * dp) {
                        upright = false;                // it only rolled down first: the line lies across, and so does he
                        from = level;
                        x0 = e.getRawX();
                        across = 0;
                        show(sign, x0, from);
                    }
                    follow(upright ? loud(from, down, above, below) : from + across / span);
                    set();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    sign.removeCallbacks(rests);
                    if (seen) goes(slides ? 600 : 250);
                    if (slides) {
                        if (step() == 0 && PortalVolume.this.ear.hears()) {
                            before = Math.round(from * most());
                            PortalVolume.this.ear.hush();
                        }
                        return true;
                    }
                    boolean tap = e.getActionMasked() == MotionEvent.ACTION_UP && !looked;
                    if (mine) {
                        if (tap && ear) sign.performClick();
                        return true;
                    }
                    if (!looked) return false;
                    noTap(v, e);                        // he only looked how loud it is
                    return true;
                default:
                    return slides || mine;
            }
        }

        private void noTap(View v, MotionEvent e) {
            MotionEvent no = MotionEvent.obtain(e);
            no.setAction(MotionEvent.ACTION_CANCEL);
            v.onTouchEvent(no);
            no.recycle();
        }
    }

    private void follow(float to) {
        level = within(to);
        first = first(first, level);
        invalidate();
    }

    private void set() {
        int step = step();
        if (step != manager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            if (!turn(step)) return;
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        if (step > 0 && !ear.hears()) ear.hear();
    }

    private boolean turn(int step) {
        try {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0);
            return true;
        } catch (SecurityException e) {                 // "Do not disturb" keeps it
            return false;
        }
    }

    /** A tap turned it on. Where the phone is silent that would be heard as nothing: it is as loud again as it was. */
    void heard(View sign) {
        if (manager == null || manager.isVolumeFixed() || now() > 0) return;
        if (!turn(before > 0 ? before : Math.max(1, Math.round(.4f * most())))) return;
        words = "";
        middle(sign);
        goes(900);
    }

    /** The first time it is heard: the line comes by itself for a moment, and says what it is for. */
    void hint(View sign) {
        if (manager == null || manager.isVolumeFixed()) return;
        words = getContext().getString(R.string.portal_volume_hint);
        middle(sign);
        goes(2800);
    }

    private void middle(View sign) {
        int[] its = new int[2];
        sign.getLocationOnScreen(its);
        show(sign, its[0] + sign.getWidth() / 2f, now());
    }

    private void goes(long after) {
        removeCallbacks(leave);
        postDelayed(leave, after);
    }

    /** The bar's signs and its name make way for the line. */
    private void signs(boolean back) {
        ViewGroup bar = grip == null ? null : (ViewGroup) grip.sign.getParent();
        for (int i = 0; bar != null && i < bar.getChildCount(); i++) {
            bar.getChildAt(i).animate().alpha(back ? 1 : 0).setDuration(back ? 200 : 90);
        }
    }

    /** Another size of the glass: the line would be somewhere else. */
    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        if (oldW == 0 || w == oldW || getVisibility() != VISIBLE) return;
        removeCallbacks(leave);
        if (grip != null) grip.over = true;
        post(leave);
    }

    /** The end of the light is at `x` of the glass, and it is this loud there. */
    private void show(View sign, float x, float loud) {
        removeCallbacks(leave);
        int[] mine = new int[2], its = new int[2];
        ((View) getParent()).getLocationOnScreen(mine);
        sign.getLocationOnScreen(its);
        float here = x - mine[0];
        span = span(here, loud, EDGE * dp, getWidth() - EDGE * dp, LONG * dp);
        start = here - loud * span;
        setTranslationY(its[1] - mine[1] + sign.getHeight() / 2f - LINE * dp);
        first = loud > .5f;
        follow(loud);
        signs(false);
        animate().cancel();
        if (getVisibility() != VISIBLE) setAlpha(0);
        setVisibility(VISIBLE);
        animate().alpha(1).setDuration(90).withEndAction(null);
    }

    /**
     * Light from its silent end to its loud one: thin where it is silent and wide where it is loud, so that nobody takes it for a
     * place in a film. All colours are there from the start, more of them is seen the louder it is. Only what lies between `lo`
     * and `hi` of the line is drawn.
     */
    static void light(Canvas c, Paint paint, float x0, float y0, float x1, float y1, float lo, float hi, float level, float dp) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0x33FFFFFF);
        if (hi > lo) c.drawPath(wedge(x0, y0, x1, y1, lo, hi, 0, dp), paint);
        float to = Math.min(hi, level);
        if (to > lo) {
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(x0, y0, x1, y1, PortalLook.back(), null, Shader.TileMode.CLAMP));
            paint.setAlpha(70);
            c.drawPath(wedge(x0, y0, x1, y1, lo, to, 3.5f * dp, dp), paint);
            paint.setAlpha(255);
            c.drawPath(wedge(x0, y0, x1, y1, lo, to, 0, dp), paint);
            paint.setShader(null);
        }
    }

    /** Half as wide as it is there, in dp. */
    static float half(float at) {
        return 1.2f + 5.3f * at;
    }

    private static Path wedge(float x0, float y0, float x1, float y1, float from, float to, float more, float dp) {
        float w = x1 - x0, h = y1 - y0, l = Math.max(1, (float) Math.hypot(w, h)), nx = -h / l, ny = w / l;
        float a = half(from) * dp + more, b = half(to) * dp + more;
        float ax = x0 + w * from, ay = y0 + h * from, bx = x0 + w * to, by = y0 + h * to;
        Path p = new Path(), end = new Path();
        p.moveTo(ax + nx * a, ay + ny * a);
        p.lineTo(bx + nx * b, by + ny * b);
        p.lineTo(bx - nx * b, by - ny * b);
        p.lineTo(ax - nx * a, ay - ny * a);
        p.close();
        end.addCircle(ax, ay, a, Path.Direction.CW);
        p.op(end, Path.Op.UNION);
        end.rewind();
        end.addCircle(bx, by, b, Path.Direction.CW);
        p.op(end, Path.Op.UNION);
        return p;
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float y = LINE * dp, end = start + span, x = start + span * level;
        int step = step();
        paint.setShader(null);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(28 * dp);
        paint.setColor(0xF20C0918);                     // no slab: a tube as slim as its light
        c.drawLine(start, y, end, y, paint);

        float sp = getResources().getDisplayMetrics().scaledDensity;
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(Math.min(16 * sp, 19 * dp));
        String number = String.valueOf(Math.round(100f * step / most()));
        float wide = paint.measureText(number), takes = (wide + 8 * dp) / span;
        light(c, paint, start, y, end, y, first ? takes : 0, first ? 1 : 1 - takes, level, dp);
        paint.setColor(PortalSkin.INK);
        paint.setTextAlign(Paint.Align.CENTER);
        c.drawText(number, first ? start - 5 * dp + wide / 2 : end + 5 * dp - wide / 2, y - (paint.ascent() + paint.descent()) / 2, paint);

        // The ear is what is held: it goes along at the end of the light.
        paint.setColor(0xFF120F22);
        c.drawCircle(x, y, 17 * dp, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * dp);
        paint.setColor(0xFF000000);
        paint.setShader(new LinearGradient(start, y, end, y, PortalLook.back(), null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, 17 * dp, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        Drawable sign = step > 0 && ear.hears() ? on : off;
        int half = Math.round(10 * dp);
        sign.setBounds(Math.round(x) - half, Math.round(y) - half, Math.round(x) + half, Math.round(y) + half);
        sign.draw(c);
        if (!words.isEmpty()) under(c, sp);
    }

    private void under(Canvas c, float sp) {
        paint.setTextSize(Math.min(14 * sp, 20 * dp));
        float room = getWidth() - 40 * dp, asked = paint.measureText(words);
        if (asked > room) paint.setTextSize(paint.getTextSize() * room / asked);     // large letters on a narrow phone
        float half = paint.measureText(words) / 2 + 14 * dp, tall = paint.descent() - paint.ascent() + 10 * dp, top = (LINE + 26) * dp;
        float mid = Math.max(half + 4 * dp, Math.min(getWidth() - half - 4 * dp, start + span / 2));
        at.set(mid - half, top, mid + half, top + tall);
        paint.setColor(0xF20C0918);
        c.drawRoundRect(at, tall / 2, tall / 2, paint);
        paint.setColor(PortalSkin.INK);
        c.drawText(words, mid, top + tall / 2 - (paint.ascent() + paint.descent()) / 2, paint);
    }
}
