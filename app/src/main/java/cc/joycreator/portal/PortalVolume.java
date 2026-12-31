package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.media.AudioManager;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;

import com.fadcam.R;

/**
 * A finger that slides up or down from the ear sets how loud the computer is on this phone, and a column of light beside the
 * ear says how loud. A tap stays what it was. It is the phone's own volume, the one its side keys turn.
 */
final class PortalVolume extends View {

    interface Ear {
        boolean hears();

        /** It is to be heard from now on. */
        void hear();
    }

    /** The column, and how far down a finger goes from the start to silence. */
    static final int TALL = 168, WIDE = 30;
    /** Room for words on either side of it. */
    static final int SIDE = 210;
    private final AudioManager manager;
    private final Ear ear;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF at = new RectF();
    private float level;
    private final Runnable leave = () -> animate().alpha(0).setDuration(260).withEndAction(() -> setVisibility(INVISIBLE));
    /** Beside the column, the first time only. */
    private String words = "";
    private boolean before;
    /** The ear is at the foot of the screen: the column stands over it. */
    private boolean over;

    PortalVolume(Context c, Ear ear) {
        super(c);
        this.ear = ear;
        dp = getResources().getDisplayMetrics().density;
        manager = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        paint.setTypeface(PortalSkin.plex(c));
        setVisibility(INVISIBLE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /**
     * How loud after the finger went `down` from where it began (less than 0: up). All of it is always in reach: the edge above
     * is as loud as can be, however near, and `below` further down is silent.
     */
    static float loud(float from, float down, float above, float below) {
        float to = down > 0 ? from - from * down / Math.max(1, below) : from + (1 - from) * -down / Math.max(1, above);
        return Math.max(0, Math.min(1, to));
    }

    private int most() {
        return Math.max(1, manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
    }

    private float now() {
        return manager.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) most();
    }

    @SuppressLint("ClickableViewAccessibility")
    void on(View sign) {
        if (manager == null || manager.isVolumeFixed()) return;
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        sign.setOnTouchListener(new OnTouchListener() {
            private float y0, from, above, below;
            private boolean slides;

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        y0 = e.getRawY();
                        from = now();
                        float far = (TALL - 20) * dp;       // of a bar at the foot the way up would be the whole glass
                        above = Math.max(24 * dp, Math.min(far, y0 - 6 * dp));
                        below = Math.max(24 * dp, Math.min(far, v.getRootView().getHeight() - y0 - 6 * dp));
                        slides = false;
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        if (!slides) {
                            if (Math.abs(e.getRawY() - y0) < slop) return false;
                            slides = true;
                            y0 = e.getRawY();               // from here: no jump of what it took to know
                            MotionEvent no = MotionEvent.obtain(e);
                            no.setAction(MotionEvent.ACTION_CANCEL);
                            v.onTouchEvent(no);             // no longer a tap or a long press
                            no.recycle();
                            words = "";
                            show(v, from);
                        }
                        set(v, loud(from, e.getRawY() - y0, above, below));
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if (!slides) return false;
                        slides = false;
                        goes(500);
                        return true;
                    default:
                        return slides;
                }
            }
        });
    }

    private void set(View sign, float to) {
        level = to;
        invalidate();
        int step = Math.round(to * most());
        if (step != manager.getStreamVolume(AudioManager.STREAM_MUSIC)) {
            try {
                manager.setStreamVolume(AudioManager.STREAM_MUSIC, step, 0);
            } catch (SecurityException e) {         // "Do not disturb" keeps it
                return;
            }
            sign.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        if (step > 0 && !ear.hears()) ear.hear();
    }

    /** The first time it is heard: the column comes by itself for a moment, and says what it is for. */
    void hint(View sign) {
        if (manager == null || manager.isVolumeFixed()) return;
        words = getContext().getString(R.string.portal_volume_hint);
        show(sign, now());
        goes(3200);
    }

    private void goes(long after) {
        removeCallbacks(leave);
        postDelayed(leave, after);
    }

    /** Left of the ear, where the finger does not cover it. */
    private void show(View sign, float at_) {
        removeCallbacks(leave);
        level = at_;
        int[] mine = new int[2], its = new int[2];
        ((View) getParent()).getLocationInWindow(mine);
        sign.getLocationInWindow(its);
        float x = its[0] - mine[0] - 6 * dp - WIDE * dp;
        before = x > SIDE * dp;
        setTranslationX(x - SIDE * dp);
        over = its[1] - mine[1] > ((View) getParent()).getHeight() / 2;
        setTranslationY(its[1] - mine[1] + (over ? -(TALL + 2) * dp : sign.getHeight() + 2 * dp));
        animate().cancel();
        if (getVisibility() != VISIBLE) setAlpha(0);
        setVisibility(VISIBLE);
        animate().alpha(1).setDuration(140).withEndAction(null);
        invalidate();
    }

    /** The light in a column, from `low` up to `high`: all colours are there from the start, more of them is seen the louder it is. */
    static void light(Canvas c, Paint paint, float x, float low, float high, float level, float dp) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(7 * dp);
        paint.setColor(0x26FFFFFF);
        c.drawLine(x, low, x, high, paint);
        if (level > 0) {
            float to = low + (high - low) * level;
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(0, low, 0, high, new int[]{PortalSkin.BLUE, PortalSkin.VIOLET, PortalSkin.PINK}, null, Shader.TileMode.CLAMP));
            paint.setAlpha(70);
            paint.setStrokeWidth(15 * dp);
            c.drawLine(x, low, x, to, paint);
            paint.setAlpha(255);
            paint.setStrokeWidth(7 * dp);
            c.drawLine(x, low, x, to, paint);
            paint.setShader(null);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float left = SIDE * dp + dp, right = left + (WIDE - 2) * dp, bottom = getHeight() - dp, round = (right - left) / 2;
        at.set(left, dp, right, bottom);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xF0120F22);
        c.drawRoundRect(at, round, round, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp);
        paint.setColor(0x40FFFFFF);
        c.drawRoundRect(at, round, round, paint);
        paint.setStyle(Paint.Style.FILL);
        light(c, paint, (left + right) / 2, bottom - 11 * dp, 12 * dp, level, dp);
        if (words.isEmpty()) return;
        paint.setTextSize(Math.min(14 * getResources().getDisplayMetrics().scaledDensity, 18 * dp));
        float room = Math.min(SIDE * dp, before ? getTranslationX() + left : ((View) getParent()).getWidth() - getTranslationX() - right) - 18 * dp, asked = paint.measureText(words);
        if (asked > room) paint.setTextSize(paint.getTextSize() * room / asked);     // large letters on a narrow phone
        paint.setColor(PortalSkin.INK);
        paint.setTextAlign(before ? Paint.Align.RIGHT : Paint.Align.LEFT);
        paint.setShadowLayer(4 * dp, 0, 0, 0xFF000000);
        c.drawText(words, before ? left - 10 * dp : right + 10 * dp, over ? getHeight() - 15 * dp : 24 * dp, paint);
        paint.clearShadowLayer();
    }
}
