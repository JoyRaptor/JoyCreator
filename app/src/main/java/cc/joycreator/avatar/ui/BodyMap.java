package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

import java.util.HashSet;
import java.util.Set;

/**
 * The body map at the left of the panel's head (audit items 17, 18; the pilot's small {@code cards.bodyMap}, 74 x 92): the character
 * facing you, so ITS left arm is on your right. A zone with a part is drawn solid grey, the zone in hand lit cyan, an empty one dashed
 * with the room's purple plus; the little box at the top right is Extras. No words (the pilot's small map has none); a tap anywhere on
 * it picks the nearest zone ({@link MapZones#at}), so nothing on it is dead. Something on four legs is drawn side on.
 */
public final class BodyMap extends View {

    public interface Listener {
        /** A zone was tapped: head, body, armL, armR, legL, legR, tail, ground, extra. */
        void zone(String zone);
    }

    /** The pilot's drawing tables (kept here by name: the emulator tests read them to find a zone's middle). */
    static final Object[][] TWO = MapZones.TWO, FOUR = MapZones.FOUR;
    /** The map's size in dp (the pilot's .bmap: 74 x 92 px). */
    public static final int W_DP = 74, H_DP = 92;

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), plus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final Set<String> has = new HashSet<>();
    private String chosen;
    private boolean four;
    private Listener listener;

    public BodyMap(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        line.setStrokeCap(Paint.Cap.ROUND);
        plus.setStrokeCap(Paint.Cap.ROUND);
        String hover = c.getString(R.string.avatar_hover_body_map);
        TooltipCompat.setTooltipText(this, hover);
        setContentDescription(hover);
    }

    /** Which zones hold a part (Extras counts when there are any), which is in hand (or null), and whether to draw it on four legs. */
    public void set(Set<String> zonesWithParts, String zoneInHand, boolean fourLegs, Listener l) {
        has.clear();
        has.addAll(zonesWithParts);
        chosen = zoneInHand;
        four = fourLegs;
        listener = l;
        invalidate();
    }

    @Override
    protected void onMeasure(int w, int h) {
        setMeasuredDimension(Math.round(W_DP * dp), Math.round(H_DP * dp));
    }

    private float k() {
        return getWidth() / MapZones.W;
    }

    /** The zone's name as the pilot labels it (two legs or four): the path's tab for a zone uses it. */
    public static int label(String zone, boolean four) {
        switch (zone) {
            case "head": return R.string.avatar_map_head;
            case "body": return R.string.avatar_map_body;
            case "armL": return four ? R.string.avatar_map_front_left : R.string.avatar_map_arm_left;
            case "armR": return four ? R.string.avatar_map_front_right : R.string.avatar_map_arm_right;
            case "legL": return four ? R.string.avatar_map_back_left : R.string.avatar_map_leg_left;
            case "legR": return four ? R.string.avatar_map_back_right : R.string.avatar_map_leg_right;
            case "tail": return R.string.avatar_map_tail;
            default: return R.string.avatar_map_ground;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        float k = k(), sy = getHeight() / MapZones.H;
        c.save();
        c.scale(k, sy);                                                      // draw in the pilot's units; strokes are in units too
        for (Object[] z : four ? FOUR : TWO) {
            String zone = (String) z[0];
            float[] v = (float[]) z[2];
            boolean on = zone.equals(chosen), full = has.contains(zone) || "ground".equals(zone), stroke = MapZones.isLine(z);
            line.setColor(on ? Studio.ARMED : full ? Studio.INK_DIM : Studio.INK_OFF);
            // the pilot's .bmap: lines 7 wide (dotted 1 9 when empty), shapes 2.2 wide (dashed 3 4 when empty, raised fill when full)
            line.setStrokeWidth(stroke ? 7f : 2.2f);
            line.setPathEffect(full || on ? null : stroke ? new DashPathEffect(new float[]{1, 9}, 0) : new DashPathEffect(new float[]{3, 4}, 0));
            switch ((String) z[1]) {
                case "L":
                    line.setStyle(Paint.Style.STROKE);
                    c.drawLine(v[0], v[1], v[2], v[3], line);
                    break;
                case "Q": {
                    line.setStyle(Paint.Style.STROKE);
                    Path p = new Path();
                    p.moveTo(v[0], v[1]);
                    p.quadTo(v[2], v[3], v[4], v[5]);
                    c.drawPath(p, line);
                    break;
                }
                default: {
                    RectF r = "R".equals(z[1]) ? new RectF(v[0], v[1], v[0] + v[2], v[1] + v[3]) : null;
                    if (full || on) {                                         // the fill: raised grey, or cyan for the zone in hand
                        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
                        f.setColor(on ? Studio.ARMED : Studio.RAISED);
                        if (r != null) c.drawRoundRect(r, v[4], v[4], f);
                        else c.drawCircle(v[0], v[1], v[2], f);
                    }
                    line.setStyle(Paint.Style.STROKE);
                    if (r != null) c.drawRoundRect(r, v[4], v[4], line);
                    else c.drawCircle(v[0], v[1], v[2], line);
                }
            }
            if (!full && !"extra".equals(zone)) {                             // nothing here yet: the room's plus to add art
                float px = (Float) z[3], py = (Float) z[4];
                plus.setStyle(Paint.Style.FILL);
                plus.setColor(Studio.PANEL);
                c.drawCircle(px, py, 6.5f, plus);
                plus.setStyle(Paint.Style.STROKE);
                plus.setColor(Studio.ROOM_AVATAR);
                plus.setStrokeWidth(1.6f);
                c.drawCircle(px, py, 6.5f, plus);
                plus.setStrokeWidth(1.8f);
                c.drawLine(px - 3, py, px + 3, py, plus);
                c.drawLine(px, py - 3, px, py + 3, plus);
            }
        }
        c.restore();
    }

    /** The zone a tap at these pixels picks (never null on the map). */
    String zoneAt(float px, float py) {
        return MapZones.at(px / k(), py * MapZones.H / getHeight(), four, has);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            String z = zoneAt(e.getX(), e.getY());
            if (z != null && listener != null) listener.zone(z);
            performClick();
        }
        return true;
    }

    @Override
    public boolean performClick() {
        return super.performClick();
    }
}
