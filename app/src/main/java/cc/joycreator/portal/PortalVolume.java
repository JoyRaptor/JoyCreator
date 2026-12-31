package cc.joycreator.portal;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.fadcam.R;

/**
 * How loud the computer is on this phone, set from the ear. A line of light lies across, through the ear, and its end is
 * exactly under the finger: to the right is louder, to the left quieter, and the light follows the finger one to one. A slide
 * that begins upward or downward counts too, up is louder. A tap stays what it was. It is the phone's own volume, the one its
 * side keys turn.
 */
final class PortalVolume extends View {

    interface Ear {
        boolean hears();

        /** It is to be heard from now on. */
        void hear();
    }

    /** The line with its ground, and room for the number or the words under it. */
    static final int TALL = 112;
    /** The middle of the line, from the top of this view. */
    private static final int LINE = 24;
    /** From silent to as loud as can be, where there is room; and how near the edges of the glass it goes. */
    private static final int LONG = 200, EDGE = 26;
    /** A finger that rests this long is no quick tap: it is shown how loud it is before it moves. */
    private static final int REST = 150;
    private final AudioManager manager;
    private final Ear ear;
    private final float dp;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF at = new RectF();
    private final Drawable on, off;
    /** The silent end of the line, and its length. */
    private float start, span = 1, level;
    private final Runnable leave = () -> animate().alpha(0).setDuration(260).withEndAction(() -> setVisibility(INVISIBLE));
    /** In place of the number, the first time only. */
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

    private static float within(float to) {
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
            private float x0, y0, from, above, below;
            private boolean seen, slides, upright;
            private final Runnable rests = () -> {
                sign.cancelLongPress();                 // its name would stand where the number does
                see();
            };

            private void see() {
                seen = true;
                words = "";
                show(sign, x0, from);
            }

            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        x0 = e.getRawX();
                        y0 = e.getRawY();
                        from = now();
                        seen = slides = false;
                        v.postDelayed(rests, REST);
                        return false;
                    case MotionEvent.ACTION_MOVE:
                        float over = e.getRawX() - x0, down = e.getRawY() - y0;
                        if (!slides) {
                            if (Math.hypot(over, down) < slop) {
                                if (seen) follow(from + over / span);
                                return false;
                            }
                            slides = true;
                            upright = Math.abs(down) > Math.abs(over);
                            v.removeCallbacks(rests);
                            MotionEvent no = MotionEvent.obtain(e);
                            no.setAction(MotionEvent.ACTION_CANCEL);
                            v.onTouchEvent(no);         // no longer a tap or a long press
                            no.recycle();
                            if (!seen) see();
                            if (upright) {
                                y0 = e.getRawY();       // from here: no jump of what it took to know
                                down = 0;
                                above = Math.max(24 * dp, y0 - 6 * dp);
                                below = Math.max(24 * dp, Math.min(150 * dp, v.getRootView().getHeight() - y0 - 6 * dp));
                            }
                        }
                        follow(upright ? loud(from, down, above, below) : from + over / span);
                        set(v);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        v.removeCallbacks(rests);
                        if (seen) goes(slides ? 700 : 150);
                        return slides;
                    default:
                        return slides;
                }
            }
        });
    }

    private void follow(float to) {
        level = within(to);
        invalidate();
    }

    private void set(View sign) {
        int step = Math.round(level * most());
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

    /** The first time it is heard: the line comes by itself for a moment, and says what it is for. */
    void hint(View sign) {
        if (manager == null || manager.isVolumeFixed()) return;
        words = getContext().getString(R.string.portal_volume_hint);
        int[] its = new int[2];
        sign.getLocationOnScreen(its);
        show(sign, its[0] + sign.getWidth() / 2f, now());
        goes(3200);
    }

    private void goes(long after) {
        removeCallbacks(leave);
        postDelayed(leave, after);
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
        follow(loud);
        animate().cancel();
        if (getVisibility() != VISIBLE) setAlpha(0);
        setVisibility(VISIBLE);
        animate().alpha(1).setDuration(90).withEndAction(null);
    }

    /** Light along a line, from its silent end to its loud one: all colours are there from the start, more of them is seen the louder it is. */
    static void light(Canvas c, Paint paint, float x0, float y0, float x1, float y1, float level, float dp) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(7 * dp);
        paint.setColor(0x26FFFFFF);
        c.drawLine(x0, y0, x1, y1, paint);
        if (level > 0) {
            float x = x0 + (x1 - x0) * level, y = y0 + (y1 - y0) * level;
            paint.setColor(0xFF000000);
            paint.setShader(new LinearGradient(x0, y0, x1, y1, new int[]{PortalSkin.BLUE, PortalSkin.VIOLET, PortalSkin.PINK}, null, Shader.TileMode.CLAMP));
            paint.setAlpha(70);
            paint.setStrokeWidth(15 * dp);
            c.drawLine(x0, y0, x, y, paint);
            paint.setAlpha(255);
            paint.setStrokeWidth(7 * dp);
            c.drawLine(x0, y0, x, y, paint);
            paint.setShader(null);
        }
        paint.setStyle(Paint.Style.FILL);
    }

    private void ground(Canvas c, float left, float top, float right, float bottom) {
        float round = (bottom - top) / 2;
        at.set(left, top, right, bottom);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xFF120F22);
        c.drawRoundRect(at, round, round, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp);
        paint.setColor(0x40FFFFFF);
        c.drawRoundRect(at, round, round, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        float y = LINE * dp, end = start + span, x = start + span * level;
        ground(c, start - 22 * dp, y - 22 * dp, end + 22 * dp, y + 22 * dp);
        light(c, paint, start, y, end, y, level, dp);
        // The ear is what is held: it goes along at the end of the light.
        paint.setColor(0xFF120F22);
        c.drawCircle(x, y, 17 * dp, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2 * dp);
        paint.setColor(0xFF000000);
        paint.setShader(new LinearGradient(start, y, end, y, new int[]{PortalSkin.BLUE, PortalSkin.VIOLET, PortalSkin.PINK}, null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, 17 * dp, paint);
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        Drawable sign = level > 0 ? on : off;
        int half = Math.round(10 * dp);
        sign.setBounds(Math.round(x) - half, Math.round(y) - half, Math.round(x) + half, Math.round(y) + half);
        sign.draw(c);

        paint.setTextAlign(Paint.Align.CENTER);
        float sp = getResources().getDisplayMetrics().scaledDensity;
        if (!words.isEmpty()) {
            paint.setTextSize(Math.min(14 * sp, 20 * dp));
            float room = getWidth() - 40 * dp, asked = paint.measureText(words);
            if (asked > room) paint.setTextSize(paint.getTextSize() * room / asked);     // large letters on a narrow phone
            under(c, words, (start + end) / 2);
            return;
        }
        // Below the finger, and a little to the left: the finger comes from below, and for most from the right.
        paint.setTextSize(Math.min(20 * sp, 26 * dp));
        under(c, String.valueOf(Math.round(100f * Math.round(level * most()) / most())), x - 46 * dp);
    }

    private void under(Canvas c, String text, float x) {
        Paint.FontMetrics m = paint.getFontMetrics();
        float half = Math.max(26 * dp, paint.measureText(text) / 2 + 14 * dp), tall = (m.descent - m.ascent) + 10 * dp;
        float mid = Math.max(half + 4 * dp, Math.min(getWidth() - half - 4 * dp, x)), top = (LINE + 32) * dp;
        ground(c, mid - half, top, mid + half, top + tall);
        paint.setColor(PortalSkin.INK);
        c.drawText(text, mid, top + tall / 2 - (m.ascent + m.descent) / 2, paint);
    }
}
