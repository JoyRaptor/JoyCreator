package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import com.fadcam.ui.faditor.Studio;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The tabs of those waiting out of sight (the pilot's {@code .waittab}): one small tab at the side of the glass for every cast member that
 * cannot be seen, at the height of its floor, a chevron toward where it is and its picture. Drag a tab and it walks in after the finger; a
 * tap brings it to the edge. The layer covers the glass and takes only the touches that land on a tab; every other touch falls through to
 * the scene's own layer below.
 */
final class SceneTabs extends FrameLayout {

    /** What the scene does with a finger on a tab. */
    interface Owner {
        /** A finger came down on this character's tab (glass pixels). The character is taken in hand. */
        void tabDown(String id, float x, float y);

        /** The finger on the tab moved to glass x. */
        void tabMove(float x);

        /** The finger left the tab; {@code moved} false = it was a tap. */
        void tabUp(String id, boolean moved);
    }

    /** One tab to show: who, which side ('l' or 'r'), where (glass px from the top), its words and its picture (may be null). */
    static final class Want {
        final String id;
        final char side;
        final float top;
        final String say;
        final Bitmap pic;
        final String initial;

        Want(String id, char side, float top, String say, Bitmap pic, String initial) {
            this.id = id;
            this.side = side;
            this.top = top;
            this.say = say;
            this.pic = pic;
            this.initial = initial == null ? "" : initial;
        }
    }

    private final float dp;
    private final Owner owner;
    private final Map<String, Tab> tabs = new HashMap<>();

    SceneTabs(Context c, Owner owner) {
        super(c);
        this.dp = c.getResources().getDisplayMetrics().density;
        this.owner = owner;
        setClipChildren(false);
    }

    /** Once a frame: these tabs and no others. */
    void update(List<Want> want) {
        java.util.Set<String> keep = new java.util.HashSet<>();
        for (Want w : want) {
            keep.add(w.id);
            Tab t = tabs.get(w.id);
            if (t == null) {
                t = new Tab(getContext(), w.id);
                tabs.put(w.id, t);
                addView(t, new FrameLayout.LayoutParams(Math.round(TAB_W * dp), Math.round(TAB_H * dp)));
            }
            t.set(w);
        }
        for (java.util.Iterator<Map.Entry<String, Tab>> i = tabs.entrySet().iterator(); i.hasNext(); ) {
            Map.Entry<String, Tab> e = i.next();
            if (!keep.contains(e.getKey())) {
                if (e.getValue().down) continue;                      // a finger is still dragging it in: the tab stays under the finger until it lifts
                removeView(e.getValue());
                i.remove();
            }
        }
    }

    /** How many tabs are up, and the one for this id (for tests). */
    int count() {
        return tabs.size();
    }

    View tabOf(String id) {
        return tabs.get(id);
    }

    static final float TAB_W = 52, TAB_H = 32;

    /** A small square picture of the character standing, for its tab (off the main thread); null when it has none. */
    static Bitmap thumb(cc.joycreator.avatar.file.CharacterDoc d, int side) {
        if (d == null) return null;
        // The room's own small-picture drawer (the one Thumbs uses for the lists): its pieces decoded at a quarter, drawn standing still.
        // (The Studio poser drew nothing on a plain canvas: it needs the GL path.)
        RestPose rest = new RestPose(d, 4);
        Bitmap bmp = null;
        try {
            android.graphics.RectF r = rest.bounds(d.root);                  // what the standing character shows, not the empty page around it
            if (r == null || r.width() < 1 || r.height() < 1) return null;
            float k = Math.min(side / r.width(), side / r.height());
            bmp = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(bmp);
            cv.translate((side - r.width() * k) / 2f, (side - r.height() * k) / 2f);
            cv.scale(k, k);
            cv.translate(-r.left, -r.top);
            rest.draw(cv);
            return bmp;
        } catch (RuntimeException | OutOfMemoryError e) {
            if (bmp != null) bmp.recycle();
            return null;
        } finally {
            rest.release();
        }
    }

    private final class Tab extends View {
        final String id;
        char side = 'l';
        Bitmap pic;
        String initial = "";
        boolean down, moved;
        float x0, y0;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path bg = new Path();

        Tab(Context c, String id) {
            super(c);
            this.id = id;
        }

        void set(Want w) {
            boolean left = w.side != side;
            side = w.side;
            pic = w.pic;
            initial = w.initial;
            setContentDescription(w.say);                               // every control has a hover label
            if (android.os.Build.VERSION.SDK_INT >= 26) setTooltipText(w.say);
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) getLayoutParams();
            int g = w.side == 'l' ? android.view.Gravity.START : android.view.Gravity.END;
            if (lp.gravity != (g | android.view.Gravity.TOP) || lp.topMargin != Math.round(w.top)) {
                lp.gravity = g | android.view.Gravity.TOP;
                lp.topMargin = Math.round(w.top);
                setLayoutParams(lp);
            }
            if (left) invalidate();
            else postInvalidate();
        }

        @Override
        protected void onDraw(Canvas cv) {
            float w = getWidth(), h = getHeight(), r = h / 2;
            boolean l = side == 'l';
            bg.reset();
            RectF b = new RectF(l ? -r : 0, 0, l ? w : w + r, h);        // the outer side runs off the glass, so only the inner side shows round
            bg.addRoundRect(b, r, r, Path.Direction.CW);
            p.setStyle(Paint.Style.FILL);
            p.setColor(down ? 0xCC2A2A32 : 0x8C101014);                     // a see-through drawer colour, never solid
            cv.drawPath(bg, p);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(dp);
            p.setColor(0x14FFFFFF);
            cv.drawPath(bg, p);
            p.setColor(down ? Studio.INK : Studio.INK_DIM);
            p.setStrokeWidth(2.2f * dp);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            float cx = (l ? 11 : w / dp - 11) * dp, cy = h / 2, a = 3.2f * dp;
            Path ch = new Path();
            if (l) {
                ch.moveTo(cx + a * 0.6f, cy - a);
                ch.lineTo(cx - a * 0.6f, cy);
                ch.lineTo(cx + a * 0.6f, cy + a);
            } else {
                ch.moveTo(cx - a * 0.6f, cy - a);
                ch.lineTo(cx + a * 0.6f, cy);
                ch.lineTo(cx - a * 0.6f, cy + a);
            }
            cv.drawPath(ch, p);
            float s = 24 * dp, x = l ? 20 * dp : w - 20 * dp - s;
            if (pic != null) cv.drawBitmap(pic, null, new RectF(x, (h - s) / 2, x + s, (h + s) / 2), null);
            else if (!initial.isEmpty()) {                          // its picture is still being made: its first letter
                p.setStyle(Paint.Style.FILL);
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(15 * dp);
                cv.drawText(initial, x + s / 2, h / 2 + 5.5f * dp, p);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            float gx = getX() + e.getX(), gy = getY() + e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    down = true;
                    moved = false;
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    getParent().requestDisallowInterceptTouchEvent(true);
                    invalidate();
                    owner.tabDown(id, gx, gy);
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (!down) return true;
                    if (!moved && Math.hypot(e.getRawX() - x0, e.getRawY() - y0) > 8 * dp) moved = true;
                    if (moved) owner.tabMove(gx);
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (!down) return true;
                    down = false;
                    invalidate();
                    owner.tabUp(id, moved);
                    return true;
                default:
                    return true;
            }
        }
    }
}
