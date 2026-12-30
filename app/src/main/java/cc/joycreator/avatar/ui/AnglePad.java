package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * Set up's angles pad (PARITY row 6; the pilot's {@code turnPad} while building): one dot per drawing of a set that turns, where
 * it shows. The drawing on show is a solid cyan dot, the others grey (a mirrored one a ring). A tap picks the drawing nearest the
 * finger; with Move the dots on, a finger on a dot drags it and letting go is ONE undo step (the host makes it).
 */
public final class AnglePad extends View {

    public interface Listener {
        /** A tap at x, y (-1..1 each way): show the drawing nearest it. */
        void tapped(double x, double y);

        /** A dot was dragged to x, y and the finger lifted. */
        void dotMoved(String id, double x, double y);

        /** A tap on the diamond between the drawing on show and a neighbour: work on the in-between of the two. */
        default void between(String shownId, String otherId) {
        }

        /** A finger is dragging across the pad, now at x, y (-1..1): the head turns with it, part-way between drawings. */
        default void turning(double x, double y) {
        }

        /** The dragging finger lifted at x, y: the drawing nearest it stays on show. */
        default void turned(double x, double y) {
            tapped(x, y);
        }
    }

    /** One drawing's dot. */
    public static final class Spot {
        final String id;
        float x, y;
        final boolean mirror;

        public Spot(String id, double x, double y, boolean mirror) {
            this.id = id;
            this.x = (float) x;
            this.y = (float) y;
            this.mirror = mirror;
        }
    }

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG), dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final List<Spot> spots = new ArrayList<>();
    private final float dp;
    private Listener listener;
    private String shown;
    private boolean moveDots;
    private boolean small;                                    // the pilot's .pad.sm (80 dp): the eye's card, beside its angle name
    private Spot dragging;
    private float downX, downY;
    private boolean turning;                                  // a finger dragging across the pad (not on a dot being moved)
    private float turnX, turnY;

    /** How far a finger goes before a tap becomes a drag that turns the head, in dp. */
    static final float TURN_SLOP_DP = 6;
    /** The diamonds as last drawn: x, y in pixels, and the neighbour each one leads to. */
    private final List<float[]> diamondAt = new ArrayList<>();
    private final List<String> diamondTo = new ArrayList<>();

    /** How near to a diamond a tap must land (the pilot's 11 px, a little more for a fingertip), in dp. */
    static final float DIAMOND_REACH_DP = 14;

    public AnglePad(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        fill.setColor(Studio.PANEL);
        line.setColor(Studio.PRESSED);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(1f, dp));
    }

    /** The small pad (80 dp, 12 dp corners) the feature cards carry beside the angle's name. */
    public void setSmall(boolean on) {
        small = on;
        requestLayout();
    }

    public void set(List<Spot> s, String shownId, boolean move, Listener l) {
        spots.clear();
        spots.addAll(s);
        shown = shownId;
        moveDots = move;
        listener = l;
        invalidate();
    }

    /** The drawings that share landmarks with the one in hand: their diamonds are pink. */
    public void setShared(java.util.Set<String> ids) {
        shared.clear();
        if (ids != null) shared.addAll(ids);
        invalidate();
    }

    private final java.util.Set<String> shared = new java.util.HashSet<>();

    @Override
    protected void onMeasure(int w, int h) {
        int s = Math.round((small ? 80 : 132) * dp);
        setMeasuredDimension(s, s);
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = (small ? 12 : 14) * dp;
        c.drawRoundRect(new RectF(0, 0, w, h), r, r, fill);
        c.drawLine(w / 2, 10 * dp, w / 2, h - 10 * dp, line);
        c.drawLine(10 * dp, h / 2, w - 10 * dp, h / 2, line);
        c.drawRoundRect(new RectF(dp, dp, w - dp, h - dp), r, r, line);
        // the pilot's diamonds: a line to each neighbour of the drawing in hand and a diamond halfway, pink when they share landmarks
        int cur = -1;
        float[][] at = new float[spots.size()][];
        for (int i = 0; i < spots.size(); i++) {
            at[i] = new float[]{spots.get(i).x, spots.get(i).y};
            if (spots.get(i).id.equals(shown)) cur = i;
        }
        Spot here = cur < 0 ? null : spots.get(cur);
        diamondAt.clear();
        diamondTo.clear();
        for (int o : PadDiamonds.neighbours(at, cur)) {
            Spot n = spots.get(o);
            boolean has = shared.contains(n.id);
            float ax = toPx(here.x, w), ay = toPx(here.y, h), bx = toPx(n.x, w), by = toPx(n.y, h), mx = (ax + bx) / 2, my = (ay + by) / 2, d = 5 * dp;
            dot.setStyle(Paint.Style.STROKE);
            dot.setStrokeWidth(Math.max(1f, dp));
            dot.setColor(has ? 0x80F43F8E : 0xFF3A3A46);
            c.drawLine(ax, ay, bx, by, dot);
            android.graphics.Path diamond = new android.graphics.Path();
            diamond.moveTo(mx, my - d);
            diamond.lineTo(mx + d, my);
            diamond.lineTo(mx, my + d);
            diamond.lineTo(mx - d, my);
            diamond.close();
            diamondAt.add(new float[]{mx, my});
            diamondTo.add(n.id);
            dot.setStyle(Paint.Style.FILL);
            dot.setColor(has ? Studio.LIVE : 0xFF111114);
            c.drawPath(diamond, dot);
            if (!has) {
                dot.setStyle(Paint.Style.STROKE);
                dot.setStrokeWidth(1.4f * dp);
                dot.setColor(Studio.INK_DIM);
                c.drawPath(diamond, dot);
            }
        }
        for (Spot s : spots) {
            boolean on = s.id.equals(shown);
            dot.setColor(on ? Studio.ARMED : s.mirror ? Studio.INK_FAINT : Studio.INK_DIM);   // the pilot's dots: #a1a1aa, a mirror's ring #71717a
            float rad = (on ? 8 : 6) * dp;
            if (s.mirror) {
                dot.setStyle(Paint.Style.STROKE);
                dot.setStrokeWidth(2 * dp);
            } else dot.setStyle(Paint.Style.FILL);
            c.drawCircle(toPx(s.x, w), toPx(s.y, h), rad, dot);
        }
        if (here != null) {                                                     // the ring round where the head is turned (the pilot's 12 px ring)
            dot.setStyle(Paint.Style.STROKE);
            dot.setStrokeWidth(2 * dp);
            dot.setColor(Studio.INK);
            if (turning) c.drawCircle(toPx(turnX, w), toPx(turnY, h), 12 * dp, dot);      // (under the finger while it turns the head)
            else c.drawCircle(toPx(here.x, w), toPx(here.y, h), 12 * dp, dot);
        }
        dot.setStyle(Paint.Style.FILL);
    }

    /** The pilot's mapping: -1..1 fills the middle 80% of the pad. */
    private float toPx(float v, float size) {
        return (v * 0.4f + 0.5f) * size;
    }

    private float fromPx(float p, float size) {
        return Math.max(-1f, Math.min(1f, (p / size - 0.5f) / 0.4f));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float w = getWidth(), h = getHeight();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                downX = e.getX();
                downY = e.getY();
                dragging = null;
                turning = false;
                if (moveDots) for (Spot s : spots)
                    if (Math.hypot(toPx(s.x, w) - downX, toPx(s.y, h) - downY) < 16 * dp) dragging = s;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging != null) {
                    dragging.x = Math.round(fromPx(e.getX(), w) * 20) / 20f;
                    dragging.y = Math.round(fromPx(e.getY(), h) * 20) / 20f;
                    invalidate();
                } else if (turning || Math.hypot(e.getX() - downX, e.getY() - downY) > TURN_SLOP_DP * dp) {
                    turning = true;                                                 // the pilot's drag to turn: the ring goes with the finger
                    turnX = fromPx(e.getX(), w);
                    turnY = fromPx(e.getY(), h);
                    invalidate();
                    if (listener != null) listener.turning(turnX, turnY);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (listener == null) return true;
                if (dragging != null) listener.dotMoved(dragging.id, dragging.x, dragging.y);
                else if (turning) {
                    turning = false;
                    listener.turned(fromPx(e.getX(), w), fromPx(e.getY(), h));      // (it snaps to the nearest drawing, as the pilot's)
                } else {
                    List<float[]> dots = new ArrayList<>();
                    for (Spot s : spots) dots.add(new float[]{toPx(s.x, w), toPx(s.y, h)});
                    int d = shown == null ? -1 : PadDiamonds.hit(diamondAt, dots, e.getX(), e.getY(), DIAMOND_REACH_DP * dp);
                    if (d >= 0) listener.between(shown, diamondTo.get(d));      // the in-between of two drawings (owner 12-27)
                    else listener.tapped(fromPx(e.getX(), w), fromPx(e.getY(), h));
                }
                dragging = null;
                return true;
            case MotionEvent.ACTION_CANCEL:
                dragging = null;
                if (turning) {
                    turning = false;
                    invalidate();
                    if (listener != null) listener.turned(turnX, turnY);
                }
                return true;
            default:
                return true;
        }
    }
}
