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
 * The labelled body map (PARITY row 24; the pilot's {@code cards.bodyMap}, its big labelled form): the character facing you, so ITS left
 * arm is on your right. Each zone is drawn with its name under it; a zone with a part is solid, the part in hand cyan, an empty one faint
 * with a plus. Something on four legs is drawn side on (the pilot's SHAPES4: front legs where a biped has arms). A tap picks the zone.
 */
public final class BodyMap extends View {

    public interface Listener {
        /** A zone was tapped: head, body, armL, armR, legL, legR, tail, ground. */
        void zone(String zone);
    }

    /** {zone, kind (L line / Q curve / R round rect / C circle), numbers, label x, label y} in the pilot's units; the ground bar sits under the labels (the pilot's big map has none). */
    private static final Object[][] TWO = {
            {"ground", "L", new float[]{24, 130, 78, 130}, 50f, 130f},
            {"tail", "Q", new float[]{64, 84, 82, 96, 92, 110}, 95f, 114f},
            {"legR", "L", new float[]{43, 84, 41, 112}, 38f, 116f}, {"legL", "L", new float[]{57, 84, 59, 112}, 62f, 116f},
            {"armR", "L", new float[]{34, 50, 17, 76}, 4f, 74f}, {"armL", "L", new float[]{66, 50, 83, 76}, 96f, 74f},   // (arm names out past the hands, over the tail: look part 2)
            {"body", "R", new float[]{33, 43, 34, 42, 13}, 50f, 64f}, {"head", "C", new float[]{50, 23, 17}, 50f, 23f}};
    private static final Object[][] FOUR = {
            {"ground", "L", new float[]{22, 130, 94, 130}, 58f, 130f},
            {"tail", "Q", new float[]{84, 58, 95, 54, 99, 42}, 99f, 37f},
            {"legR", "L", new float[]{71, 74, 69, 106}, 68f, 111f}, {"legL", "L", new float[]{80, 74, 84, 106}, 86f, 111f},
            {"armR", "L", new float[]{37, 74, 33, 106}, 31f, 111f}, {"armL", "L", new float[]{46, 74, 50, 106}, 52f, 111f},
            {"body", "R", new float[]{29, 48, 57, 28, 13}, 58f, 62f}, {"head", "C", new float[]{19, 40, 15}, 19f, 40f}};

    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), plus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    private final Set<String> has = new HashSet<>();
    private String chosen;
    private boolean four;
    private Listener listener;

    public BodyMap(Context c) {
        super(c);
        dp = c.getResources().getDisplayMetrics().density;
        line.setStrokeCap(Paint.Cap.ROUND);
        text.setTextSize(8.5f * c.getResources().getDisplayMetrics().scaledDensity);
        text.setTextAlign(Paint.Align.CENTER);
        String hover = c.getString(R.string.avatar_hover_body_map);
        TooltipCompat.setTooltipText(this, hover);
        setContentDescription(hover);
    }

    /** Which zones hold a part, which is in hand (or null), and whether to draw it on four legs. */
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
        setMeasuredDimension(Math.round(128 * dp), Math.round(136 * dp));      // the pilot's big map: -14 -4 128 136
    }

    private float sx(float x) {
        return (x + 14) * getWidth() / 128f;
    }

    private float sy(float y) {
        return (y + 4) * getHeight() / 136f;
    }

    /** The zone's name as the pilot labels it (two legs or four). */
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
        for (Object[] z : four ? FOUR : TWO) {
            String zone = (String) z[0];
            float[] v = (float[]) z[2];
            boolean on = zone.equals(chosen), full = has.contains(zone) || "ground".equals(zone);
            int col = on ? Studio.ARMED : full ? Studio.INK_DIM : Studio.INK_OFF;
            line.setColor(col);
            line.setPathEffect(full ? null : new DashPathEffect(new float[]{3 * dp, 3 * dp}, 0));
            switch ((String) z[1]) {
                case "L":
                    line.setStyle(Paint.Style.STROKE);
                    line.setStrokeWidth(("ground".equals(zone) ? 2.5f : 5f) * dp);
                    c.drawLine(sx(v[0]), sy(v[1]), sx(v[2]), sy(v[3]), line);
                    break;
                case "Q": {
                    line.setStyle(Paint.Style.STROKE);
                    line.setStrokeWidth(5f * dp);
                    Path p = new Path();
                    p.moveTo(sx(v[0]), sy(v[1]));
                    p.quadTo(sx(v[2]), sy(v[3]), sx(v[4]), sy(v[5]));
                    c.drawPath(p, line);
                    break;
                }
                case "R": {
                    line.setStyle(full && !on ? Paint.Style.STROKE : Paint.Style.FILL_AND_STROKE);
                    line.setStrokeWidth(2.5f * dp);
                    float r = v[4] * getWidth() / 128f;
                    c.drawRoundRect(new RectF(sx(v[0]), sy(v[1]), sx(v[0] + v[2]), sy(v[1] + v[3])), r, r, line);
                    break;
                }
                default: {
                    line.setStyle(full && !on ? Paint.Style.STROKE : Paint.Style.FILL_AND_STROKE);
                    line.setStrokeWidth(2.5f * dp);
                    c.drawCircle(sx(v[0]), sy(v[1]), v[2] * getWidth() / 128f, line);
                }
            }
            float lx = (Float) z[3], ly = (Float) z[4];
            if (!full) {                                                       // nothing here yet: a plus to add art
                plus.setColor(Studio.INK_OFF);
                plus.setStyle(Paint.Style.STROKE);
                plus.setStrokeWidth(1.5f * dp);
                c.drawCircle(sx(lx), sy(ly), 5.6f * getWidth() / 128f, plus);
                float r = 2.6f * getWidth() / 128f;
                c.drawLine(sx(lx) - r, sy(ly), sx(lx) + r, sy(ly), plus);
                c.drawLine(sx(lx), sy(ly) - r, sx(lx), sy(ly) + r, plus);
            }
            if ("ground".equals(zone)) continue;                               // (the big map labels the parts only)
            text.setColor(on ? Studio.ARMED : full ? Studio.INK : Studio.INK_FAINT);
            text.setTextAlign("legR".equals(zone) ? Paint.Align.RIGHT : "legL".equals(zone) ? Paint.Align.LEFT : Paint.Align.CENTER);
            float tx = lx + ("legR".equals(zone) ? 5 : "legL".equals(zone) ? -5 : 0), ty = ly + ("head".equals(zone) ? 6 : "body".equals(zone) ? 12 : 11);   // (Head in the middle of its circle, clear of the line)
            c.drawText(getContext().getString(label(zone, four)), sx(tx), sy(ty), text);
        }
    }

    /** The zone nearest a tap (lines count within 11 units, as the pilot's fat invisible twins). */
    String zoneAt(float px, float py) {
        float x = px * 128f / getWidth() - 14, y = py * 136f / getHeight() - 4;
        String best = null;
        float bd = 11;
        for (Object[] z : four ? FOUR : TWO) {                                 // an empty zone's plus adds art for it (the arms' sit past the hands)
            if (has.contains(z[0]) || "ground".equals(z[0])) continue;
            float d = (float) Math.hypot(x - (Float) z[3], y - (Float) z[4]);
            if (d < 8 && d < bd) {
                bd = d;
                best = (String) z[0];
            }
        }
        if (best != null) return best;
        for (Object[] z : four ? FOUR : TWO) {
            float[] v = (float[]) z[2];
            float d;
            switch ((String) z[1]) {
                case "R": d = (x >= v[0] && x <= v[0] + v[2] && y >= v[1] && y <= v[1] + v[3]) ? 0 : 99; break;
                case "C": d = Math.max(0, (float) Math.hypot(x - v[0], y - v[1]) - v[2]); break;
                case "Q": d = Math.min(seg(x, y, v[0], v[1], v[2], v[3]), seg(x, y, v[2], v[3], v[4], v[5])); break;
                default: d = seg(x, y, v[0], v[1], v[2], v[3]);
            }
            if (d < bd) {
                bd = d;
                best = (String) z[0];
            }
        }
        return best;
    }

    private static float seg(float x, float y, float ax, float ay, float bx, float by) {
        float dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy, t = l == 0 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l));
        return (float) Math.hypot(x - (ax + t * dx), y - (ay + t * dy));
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
