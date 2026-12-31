package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;

import androidx.annotation.NonNull;

/**
 * Where he is among the rows of keys. The names of the rows stand over the keys, this one's in the middle with the pink to
 * blue line under it. Left alone for a moment they shrink together into dots, and the line into the dot of this row; a touch
 * on the omnibar brings the names back. All of it lies straight on the wall or the picture, black or white by what that shows.
 */
@SuppressLint("ViewConstructor")
final class PortalOmniNames extends View {
    interface Out {
        /** A name was touched: that many rows on. 0 is this one. */
        void go(int steps);

        void held();
    }

    private static final long NAMES_MS = 2200;
    private static final int RIM = 0xFF0B0816;

    private final Out out;
    private final PortalInk ink;
    private final TextPaint near = new TextPaint(Paint.ANTI_ALIAS_FLAG), now = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG), soft = new Paint();
    private final Matrix put = new Matrix();
    private final float dp;
    private final int[] on = new int[2];
    private PortalInk.Tone[] tones = {};
    private final PortalInk.Tone one = new PortalInk.Tone();
    private String[] names = {};
    private float[] wide = {}, at = {};
    private int here;
    /** In place of the names: what was just held, or how to go on. */
    private String said = "";
    /**
     * Words come and go softly, one after the other: what stands there fades, and only then the next comes up. `speaks` is what
     * is drawn now ("" for the names), `there` how much of it, 0 to 1.
     */
    private static final long GOES_MS = 170, COMES_MS = 340;
    private String speaks = "";
    private float there = 1;
    private long then;
    /** The names beside this one pink, as he can choose. */
    private boolean pink;
    /** 0 names, 1 dots. And how far the names still have to slide after a change. */
    private float small, goal, slip;
    private final Runnable shrink = () -> {
        goal = 1;
        invalidate();
    };
    private final Runnable longer = this::longer;
    private float downX;
    private boolean spent;

    PortalOmniNames(Context c, PortalInk ink, Out out) {
        super(c);
        this.ink = ink;
        this.out = out;
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        dp = m.density;
        dress(near, 14, 17, 560, m);
        dress(now, 16.5f, 20, 760, m);
        paint.setStrokeCap(Paint.Cap.ROUND);
        soft.setShader(new LinearGradient(0, 0, 1, 0, 0xFF000000, 0, Shader.TileMode.CLAMP));
        soft.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
        setClickable(true);
    }

    private void dress(TextPaint p, float sp, float most, int weight, android.util.DisplayMetrics m) {
        p.setTypeface(PortalSkin.archivo(getContext()));
        if (Build.VERSION.SDK_INT >= 26) p.setFontVariationSettings("'wdth' 100, 'wght' " + weight);
        p.setTextSize(Math.min(sp * m.scaledDensity, most * m.density));
        p.setTextAlign(Paint.Align.CENTER);
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeWidth(4.6f * m.density);
    }

    /** Things move only where the phone lets them. */
    static boolean still(Context c) {
        return Settings.Global.getFloat(c.getContentResolver(), Settings.Global.ANIMATOR_DURATION_SCALE, 1) == 0;
    }

    void pink(boolean on) {
        pink = on;
        wake();
    }

    /** All rows from left to right and which of them is this one, or words said in their place. */
    void set(String[] all, int which, String words) {
        boolean same = java.util.Arrays.equals(all, names) && which == here && words.equals(said);
        if (same) return;
        if (all.length == names.length && which != here) {
            int by = Math.floorMod(which - here, all.length);
            slip = (by <= all.length / 2 ? 1 : -1) * 70 * dp;
        }
        if (tones.length != all.length) {
            tones = new PortalInk.Tone[all.length];
            for (int i = 0; i < all.length; i++) tones[i] = new PortalInk.Tone();
        }
        names = all;
        here = which;
        said = words;
        wide = new float[all.length];
        at = new float[all.length];
        for (int i = 0; i < all.length; i++) wide[i] = (i == here ? now : near).measureText(all[i]);
        StringBuilder aloud = new StringBuilder(words.isEmpty() ? all[which] : words);
        setContentDescription(aloud);
        wake();
    }

    /** The names, for a while. */
    void wake() {
        goal = 0;
        removeCallbacks(shrink);
        postDelayed(shrink, NAMES_MS);
        invalidate();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(shrink);
        removeCallbacks(longer);
    }

    // ---------------------------------------------------------------- drawing

    @Override protected void onDraw(@NonNull Canvas c) {
        int n = names.length;
        if (n == 0) return;
        boolean quiet = still(getContext()), more = false;
        long time = android.os.SystemClock.uptimeMillis();
        float passed = Math.min(40, time - then);           // after a rest the first step is a small one too
        then = time;
        if (quiet) {
            speaks = said;
            there = 1;
        } else if (!speaks.equals(said)) {
            there -= passed / GOES_MS;
            more = true;
            if (there <= 0) {
                there = 0;
                speaks = said;
                if (said.isEmpty()) small = 0;               // the names come back as names, not as dots
            }
        } else if (there < 1) {
            there = Math.min(1, there + passed / COMES_MS);
            more = there < 1;
        }
        float to = !speaks.isEmpty() ? 0 : said.isEmpty() ? goal : small, shows = there * there * (3 - 2 * there);
        small += (to - small) * (quiet ? 1 : to > small ? .1f : .28f);
        if (Math.abs(to - small) < .004f) small = to;
        else more = true;
        slip *= quiet ? 0 : .76f;
        if (Math.abs(slip) < .5f) slip = 0;
        else more = true;
        getLocationInWindow(on);
        float middle = getWidth() / 2f, word = 19 * dp, dot = 27 * dp;
        if (!speaks.isEmpty()) {
            boolean comes = speaks.equals(said);
            if (say(c, middle, word + (comes ? (1 - shows) * 5 * dp : 0), shows, quiet) || more) postInvalidateOnAnimation();
            return;
        }
        places(middle);
        float e = small * small * (3 - 2 * small);
        int kept = c.saveLayerAlpha(0, 0, getWidth(), getHeight(), Math.round(255 * shows));
        for (int i = 0; i < n; i++) more |= row(c, i, middle, word, dot, e, quiet);
        soften(c, 0, 30 * dp);
        soften(c, getWidth(), -30 * dp);
        c.restoreToCount(kept);
        if (more) postInvalidateOnAnimation();
    }

    /** This one in the middle, the others round it as on a ring. */
    private void places(float middle) {
        int n = names.length;
        at[here] = middle;
        float right = middle, left = middle;
        int r = here, l = here;
        for (int k = 1; k < n; k++) {
            boolean on = k % 2 == 1;
            int i = Math.floorMod(here + (on ? (k + 1) / 2 : -k / 2), n);
            float gap = (wide[on ? r : l] + wide[i]) / 2 + 22 * dp;
            if (on) {
                right += gap;
                at[i] = right;
                r = i;
            } else {
                left -= gap;
                at[i] = left;
                l = i;
            }
        }
    }

    private boolean row(Canvas c, int i, float middle, float word, float dot, float e, boolean quiet) {
        boolean mine = i == here;
        float dots = middle + (i - (names.length - 1) / 2f) * 16 * dp + Integer.signum(i - here) * 5 * dp;
        float x = at[i] + slip + (dots - at[i] - slip) * e, seen = Math.max(0, Math.min(1, 1 - e * 1.5f));
        float reach = wide[i] + (16 * dp - wide[i]) * e;
        PortalInk.Tone t = tones[i];
        ink.judge(t, on[0] + x, on[1] + word, reach, 18 * dp);
        boolean more = t.ease(quiet ? 1 : .2f);
        int plain = mine ? PortalInk.mix(0xFFFFFFFF, 0xFF121214, t.dark)
                : PortalInk.mix(PortalInk.mix(0xFFBEB8DA, 0xFFECE9F8, t.rim), 0xFF4A4560, t.dark);
        int color = mine || !pink ? plain : PortalInk.mix(PortalLook.voice(false), PortalLook.voice(true), t.dark);
        if (seen > 0) {
            c.save();
            c.translate(x, word + (dot - word) * e);
            float z = 1 - .84f * e;
            c.scale(z, z);
            words(c, names[i], mine ? now : near, color, t, seen);
            c.restore();
        }
        float shows = Math.max(0, Math.min(1, e * 1.8f - .6f));
        if (mine && !pink) {
            float half = wide[i] / 2 + (9 * dp - wide[i] / 2) * e, y = 34 * dp + (dot - 34 * dp) * e, h = (2.4f + 3.1f * e) * dp;
            paint.setStyle(Paint.Style.STROKE);
            if (t.rim > .02f) {
                paint.setColor(RIM);
                paint.setAlpha(Math.round(255 * t.rim));
                paint.setStrokeWidth(h + 3 * dp);
                c.drawLine(x - half + 2 * dp, y, x + half - 2 * dp, y, paint);
            }
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(x - half, 0, x + half, 0, PortalLook.tones(),
                    null, Shader.TileMode.CLAMP));
            paint.setStrokeWidth(h);
            c.drawLine(x - half + 2 * dp, y, x + half - 2 * dp, y, paint);
            paint.setShader(null);
        } else if (shows > 0) {
            float r = (mine ? 4.4f : 3) * dp;
            paint.setStyle(Paint.Style.FILL);
            if (t.rim > .02f) {
                paint.setColor(RIM);
                paint.setAlpha(Math.round(255 * t.rim * shows));
                c.drawCircle(x, dot, r + 1.7f * dp, paint);
            }
            paint.setColor(color);
            paint.setAlpha(Math.round(255 * shows));
            c.drawCircle(x, dot, r, paint);
        }
        return more;
    }

    private void words(Canvas c, String s, TextPaint p, int color, PortalInk.Tone t, float seen) {
        float y = -(p.ascent() + p.descent()) / 2, edge = Math.max(t.rim, .55f * (1 - t.dark));
        if (edge > .02f) {
            p.setStyle(Paint.Style.STROKE);
            p.setColor(RIM);
            p.setAlpha(Math.round(255 * edge * seen));
            c.drawText(s, 0, y, p);
            p.setStyle(Paint.Style.FILL);
        }
        p.setColor(color);
        p.setAlpha(Math.round(255 * seen));
        c.drawText(s, 0, y, p);
    }

    private boolean say(Canvas c, float x, float y, float shows, boolean quiet) {
        String s = TextUtils.ellipsize(speaks, now, getWidth() - 12 * dp, TextUtils.TruncateAt.END).toString();
        ink.judge(one, on[0] + x, on[1] + y, now.measureText(s), 18 * dp);
        boolean more = one.ease(quiet ? 1 : .2f);
        c.save();
        c.translate(x, y);
        words(c, s, now, PortalInk.mix(PortalLook.voice(false), PortalLook.voice(true), one.dark), one, shows);
        c.restore();
        return more;
    }

    private void soften(Canvas c, float edge, float by) {
        put.setScale(by, 1);
        put.postTranslate(edge, 0);
        soft.getShader().setLocalMatrix(put);
        c.drawRect(Math.min(edge, edge + by), 0, Math.max(edge, edge + by), getHeight(), soft);
    }

    // ---------------------------------------------------------------- touching (a swipe is the omnibar's)

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            spent = small > .5f;                                  // on the dots it only brings the names
            if (!spent && said.isEmpty() && touched(downX) == 0) postDelayed(longer, 450);
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(longer);
            if (action == MotionEvent.ACTION_UP && !spent && said.isEmpty()) out.go(touched(downX));
        }
        return true;
    }

    private void longer() {
        spent = true;
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        out.held();
    }

    /** How many rows on the touched name is. */
    private int touched(float x) {
        int best = here;
        float away = Float.MAX_VALUE;
        for (int i = 0; i < at.length; i++) {
            float d = Math.max(0, Math.abs(x - at[i]) - wide[i] / 2);
            if (d >= away) continue;
            away = d;
            best = i;
        }
        int by = names.length == 0 ? 0 : Math.floorMod(best - here, names.length);
        return by <= names.length / 2 ? by : by - names.length;
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName("android.widget.SeekBar");
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
    }

    @Override public boolean performAccessibilityAction(int action, Bundle args) {
        if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) out.go(1);
        else if (action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) out.go(-1);
        else return super.performAccessibilityAction(action, args);
        return true;
    }
}
