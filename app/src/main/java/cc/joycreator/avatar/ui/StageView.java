package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.view.View;

import cc.joycreator.avatar.file.CharacterDoc;
import com.fadcam.ui.faditor.Studio;

/**
 * The stage: old-black, the character fitted into the room left between the hint line and the stage buttons
 * (spec A2). One view; fingers (pins, the box, Perform) are added here as the stages are built.
 */
public final class StageView extends View {
    private CharacterDoc doc;
    private PoseRenderer pose;
    private java.util.function.Function<CharacterDoc, PoseRenderer> factory = RestPose::new;
    private final Paint hint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private String hintText = "";
    private String selected;
    /** False in Perform (the lead, 11-28): a part left in hand from Set up or Arrange showed its cyan box and Spotlight (everything
     *  else dimmed, the part undimmed) over the performance. Perform shows only the character. */
    private boolean selectionShown = true;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);

    public StageView(Context c) {
        super(c);
        scale = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(android.view.ScaleGestureDetector d) {
                lastFx = d.getFocusX();
                lastFy = d.getFocusY();
                return true;
            }

            @Override
            public boolean onScale(android.view.ScaleGestureDetector d) {
                float nz = Math.max(1f, Math.min(6f, zoom * d.getScaleFactor()));
                float fx = d.getFocusX(), fy = d.getFocusY();
                float cx = (fx - baseX - panX) / (baseS * zoom), cy = (fy - baseY - panY) / (baseS * zoom);   // the spot under the fingers stays there
                zoom = nz;
                panX = fx - baseX - cx * baseS * zoom + 0f;
                panY = fy - baseY - cy * baseS * zoom + 0f;
                panX += 0f;
                lastFx = fx;
                lastFy = fy;
                if (zoom <= 1.001f) {
                    panX = 0;
                    panY = 0;
                }
                invalidate();
                return true;
            }
        });
        setBackgroundColor(Studio.GROUND);
        hint.setColor(Studio.INK_DIM);
        hint.setTextSize(12f * c.getResources().getDisplayMetrics().density);
        line.setStyle(Paint.Style.STROKE);
        line.setColor(com.fadcam.ui.faditor.Studio.ARMED);
        line.setStrokeWidth(Math.max(1f, c.getResources().getDisplayMetrics().density));
    }

    /** What draws the character: {@link RestPose} until the solver's renderer is plugged in here. */
    public void setRendererFactory(java.util.function.Function<CharacterDoc, PoseRenderer> f) {
        factory = f == null ? RestPose::new : f;
        if (pose != null) pose.release();
        pose = doc == null ? null : factory.apply(doc);
        lastSignals = null;
        invalidate();
    }

    public void setCharacter(CharacterDoc d) {
        if (pose != null && d != null && pose.samePictures(d)) {
            pose.retarget(d);      // an edit of the tree: the decoded pictures stay
        } else {
            if (pose != null) pose.release();
            pose = d == null ? null : factory.apply(d);
            lastSignals = null;
        }
        doc = d;
        invalidate();
    }

    /** Look at one drawing of a set without changing the file; null puts the set back as it was. */
    public void tryDrawing(String setId, String kidId) {
        if (pose != null) pose.tryDrawing(setId, kidId);
        invalidate();
    }

    /** The live signals for this frame (the take's lane names); the stage draws them as far as its drawing can. */
    public void setSignals(java.util.Map<String, Object> signals) {
        if (signals == lastSignals) return;                     // item 43: called every frame; the same signals again change nothing
        lastSignals = signals;
        if (pose != null) pose.setSignals(signals);
        // the GPU stage draws the moving character: this overlay redraws only for what it draws from the pose itself
        if (!glBacked || marks != null || (selected != null && selectionShown)) invalidate();
    }

    private java.util.Map<String, Object> lastSignals;

    public void setSelectionShown(boolean on) {
        if (selectionShown == on) return;
        selectionShown = on;
        invalidate();
    }

    /** The part in hand: a cyan hairline round where it is on the picture (the Spotlight look comes with the stage buttons). */
    public void setSelected(String id) {
        selected = id;
        invalidate();
    }

    // ── matching landmarks (spec A9): one drawing solid, its neighbour a tinted ghost, numbered dots to drag ──

    /** One landmark dot on the picture. */
    public static final class Dot {
        public float x, y;
        public String state = "here";       // here, behind, off
        public String label;                // the number, or null
        public int color;
        public boolean small;
        /** Drawn as a picture instead of a dot: {@link #TURN_OVER} = the pilot's small round arrow (a limb's Flip elbow / knee). */
        public int glyph;
        /** A dashed ring round it, its radius in picture pixels (the pilot's pin {@code ring}: the Chest pin's breathing ring); 0 = none. */
        public float ring;
        public Object tag;
        /** Lane F (checklist 27): how a handle is drawn: null a round pin; "corner" a square; "turn" the round turn button; "pivot" the turns-about ring. */
        public String kind;

        public static final int TURN_OVER = 1;
    }

    /** The pilot's flip pin (al-cards.js flip, 'Flip elbow'): a dark round button with a light ring and a turning arrow, ON = cyan. */
    private void drawTurnOver(Canvas c, float x, float y, int color, float dp) {
        float r = 9f * dp / fitS, sw = 1.6f * dp / fitS;
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(color == Studio.ARMED ? Studio.ARMED : Studio.SURFACE);
        c.drawCircle(x, y, r, dotPaint);
        dotPaint.setStyle(Paint.Style.STROKE);
        dotPaint.setStrokeWidth(sw);
        dotPaint.setColor(color == Studio.ARMED ? Studio.GROUND : Studio.INK);
        c.drawCircle(x, y, r, dotPaint);
        float a = r * 0.5f;                                                   // the arrow: most of a circle, its head at the top
        dotPaint.setStrokeCap(Paint.Cap.ROUND);
        c.drawArc(new android.graphics.RectF(x - a, y - a, x + a, y + a), -60, 290, false, dotPaint);
        float hx = x + a * (float) Math.cos(Math.toRadians(-60)), hy = y + a * (float) Math.sin(Math.toRadians(-60));
        c.drawLine(hx, hy, hx - a * 0.75f, hy - a * 0.05f, dotPaint);
        c.drawLine(hx, hy, hx + a * 0.05f, hy + a * 0.75f, dotPaint);
        dotPaint.setStrokeCap(Paint.Cap.BUTT);
    }

    /** What the landmarks screen shows and does on the stage; null puts the stage back to normal. */
    public interface LandmarkLayer {
        CharacterDoc.Node solid();

        CharacterDoc.Node ghost();

        int ghostTint();

        /** A finger went down on empty picture inside the thing being moved (the box): true to take the drag. */
        default boolean beginMove(float x, float y) {
            return false;
        }

        /** The finger that {@link #beginMove} took has moved ({@code last}: lifted). */
        default void moveBy(float x, float y, boolean last) {
        }

        /** True while dragging should show the loupe (pins). */
        default boolean loupe() {
            return false;
        }

        java.util.List<Dot> dots();

        /** Lines drawn under the dots, in character pixels, as {x0, y0, x1, y1, ...} segments (the Arrange box); null for none. */
        default float[] outline() {
            return null;
        }

        /** Told before dots are drawn or hit: how many character pixels one dp is now (for handles that sit a fixed dp away). */
        default void pxPerDp(float s) {
        }

        /** A tap on empty picture, at character pixels. */
        void tap(float x, float y);

        void picked(Dot d);

        /** The drag was cut short (a second finger, or the system took the touch): what the live drag wrote is put back, and no step is made. */
        default void cancelDrag() {
        }

        /** A dot dragged to x, y; {@code last} when the finger lifts (the edit is made then, as one undo step). */
        void moved(Dot d, float x, float y, boolean last);
    }

    private LandmarkLayer marks;
    private Dot dragging;
    private boolean moving;
    private boolean glBacked;
    // the view: zoom and pan (two fingers; Fit puts them back), "pick a piece", and how the part in hand is shown
    private float zoom = 1f, panX, panY, baseS = 1f, baseX, baseY, lastFx, lastFy;
    private boolean picking;
    private int lookIndex;
    private final android.view.ScaleGestureDetector scale;
    private final java.util.function.Consumer<String>[] pickListener = new java.util.function.Consumer[1];
    public static final int LOOKS = 5;
    private float dragX, dragY, fitS = 1, fitX, fitY;
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG), dotText = new Paint(Paint.ANTI_ALIAS_FLAG);

    public void setLandmarks(LandmarkLayer layer) {
        if (layer != marks) dragging = null;                            // (the same layer set again, as a pick's refresh does, keeps the finger's drag)
        boolean other = marks != layer;
        marks = layer;
        if (other) reader.invalidateRoot();
        invalidate();
    }

    // ── the handles for a screen reader (ACC-1b, {@link StageReader}) ──
    private final StageReader reader = new StageReader(this);

    {
        androidx.core.view.ViewCompat.setAccessibilityDelegate(this, reader);
        if (android.os.Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);   // (the reader makes it focusable; no grey wash over the picture)
    }

    @Override
    protected boolean dispatchHoverEvent(android.view.MotionEvent e) {
        return reader.dispatchHoverEvent(e) || super.dispatchHoverEvent(e);
    }

    java.util.List<Dot> dotsNow() {
        return marks == null || picking || doc == null || pose == null ? java.util.Collections.<Dot>emptyList() : marks.dots();
    }

    /** Which handle is under (x, y) in this view's pixels, or -1. */
    int dotAt(float x, float y) {
        if (marks == null || picking) return -1;
        Dot at = hit((x - fitX) / fitS, (y - fitY) / fitS);
        java.util.List<Dot> all = dotsNow();
        for (int i = 0; at != null && i < all.size(); i++) if (all.get(i) == at || all.get(i).x == at.x && all.get(i).y == at.y) return i;
        return -1;
    }

    /** The handle's place on this view, 48 dp across. */
    android.graphics.Rect dotBox(Dot d) {
        int r = Math.round(24 * getResources().getDisplayMetrics().density), x = Math.round(fitX + d.x * fitS), y = Math.round(fitY + d.y * fitS);
        return new android.graphics.Rect(x - r, y - r, x + r, y + r);
    }

    boolean pickDot(int i) {
        java.util.List<Dot> all = dotsNow();
        if (i < 0 || i >= all.size() || dragging != null || moving) return false;
        marks.picked(all.get(i));
        invalidate();
        return true;
    }

    /** One step as a whole drag: picked, moved, let go (one undo step). */
    boolean stepDot(int i, float dxDp, float dyDp) {
        if (!pickDot(i)) return false;
        java.util.List<Dot> all = dotsNow();                               // (picking can make them again)
        if (i >= all.size()) return false;
        Dot d = all.get(i);
        float px = getResources().getDisplayMetrics().density / fitS, x = d.x + dxDp * px, y = d.y + dyDp * px;
        marks.moved(d, x, y, false);
        marks.moved(d, x, y, true);
        invalidate();
        return true;
    }

    /** The part being drawn: the pose as it is, so a layer with no solid or ghost (the pins) shows the whole character. */
    public PoseRenderer renderer() {
        return pose;
    }

    private void drawMarks(Canvas c, float dp) {
        if (marks.solid() == null && marks.ghost() == null && !glBacked) pose.draw(c);
        if (marks.ghost() != null) pose.drawSubtree(c, marks.ghost(), marks.ghostTint(), 120);
        if (marks.solid() != null) pose.drawSubtree(c, marks.solid(), 0, 255);
        drawDots(c, dp, false);
    }

    /** The dots; {@code zoomed} in the loupe, where they are drawn at the same size as on the stage. */
    private void drawDots(Canvas c, float dp, boolean zoomed) {
        if (!zoomed) marks.pxPerDp(dp / fitS);
        java.util.List<Dot> all = marks.dots();
        float[] lines = marks.outline();
        if (lines != null && lines.length >= 4) {                // the Arrange box's outline and the stem to its turn handle
            dotPaint.setStyle(Paint.Style.STROKE);
            dotPaint.setStrokeWidth(1.25f * dp / fitS);
            dotPaint.setColor(BOX_LINE);
            c.drawLines(lines, dotPaint);
        }
        for (Dot d : all) {                                                   // the rings first, under every dot (the pilot: 2 px cyan at 80%, dashes 5 5)
            if (d.ring <= 0) continue;
            float x = d == dragging ? dragX : d.x, y = d == dragging ? dragY : d.y;
            dotPaint.setStyle(Paint.Style.STROKE);
            dotPaint.setStrokeWidth(2 * dp / fitS);
            dotPaint.setColor(0xCC22D3EE);
            dotPaint.setPathEffect(new android.graphics.DashPathEffect(new float[]{5 * dp / fitS, 5 * dp / fitS}, 0));
            c.drawCircle(x, y, d.ring, dotPaint);
            dotPaint.setPathEffect(null);
        }
        for (Dot d : all) {
            float x = d == dragging ? dragX : d.x, y = d == dragging ? dragY : d.y;
            float r = (d.small ? 4.5f : 7f) * dp / fitS;
            dotPaint.setColor(d.color);
            if (d.kind != null && drawHandle(c, d, x, y, dp / fitS)) continue;
            if (d.glyph == Dot.TURN_OVER) drawTurnOver(c, x, y, d.color, dp);
            else if ("behind".equals(d.state)) {
                dotPaint.setStyle(Paint.Style.STROKE);
                dotPaint.setStrokeWidth(2 * dp / fitS);
                c.drawCircle(x, y, r, dotPaint);
            } else if ("off".equals(d.state)) {
                dotPaint.setColor(Studio.INK_FAINT);
                dotPaint.setStyle(Paint.Style.FILL);
                c.drawCircle(x, y, r * 0.8f, dotPaint);
                dotPaint.setStyle(Paint.Style.STROKE);
                dotPaint.setStrokeWidth(1.5f * dp / fitS);
                dotPaint.setColor(Studio.INK);
                c.drawLine(x - r, y + r, x + r, y - r, dotPaint);
            } else {                                                          // the pilot's pin: a dark ring, the colour, a small dark middle (item 16)
                float pr = (d.small ? 5.5f : 7.5f) * dp / fitS;
                dotPaint.setStyle(Paint.Style.FILL);
                dotPaint.setColor(0xD903181C);
                c.drawCircle(x, y, pr + 2.5f * dp / fitS, dotPaint);
                dotPaint.setColor(d.color);
                c.drawCircle(x, y, pr, dotPaint);
                dotPaint.setColor(0xFF03181C);
                c.drawCircle(x, y, 2f * dp / fitS, dotPaint);
            }
        }
        drawDotNames(c, dp, all, zoomed);
    }

    /** The pilot's box line and handle fill: the palette's cyan (al-app.js #22d3ee). */
    private static final int BOX_LINE = Studio.ARMED;
    /** The pilot's dark edge round a handle, rgba(3,24,28,.9). */
    private static final int BOX_EDGE = 0xE603181C;

    /**
     * The Arrange box's handles as the pilot draws them (al-app.js, lane F checklist 27): a corner is a 10 dp cyan square in a 14 dp
     * dark one; the turn handle a cyan disc of 8 in a dark one of 10 with its turn arrow drawn dark (its stalk is in the outline);
     * the middle a quiet four-way cross; the turns-about pin a yellow ring with a dot in it. {@code s} = one dp in character
     * pixels. False for a kind it does not know (drawn as a pin).
     */
    private boolean drawHandle(Canvas c, Dot d, float x, float y, float s) {
        switch (d.kind) {
            case "corner": {
                dotPaint.setStyle(Paint.Style.FILL);
                dotPaint.setColor(BOX_EDGE);
                c.drawRect(x - 7 * s, y - 7 * s, x + 7 * s, y + 7 * s, dotPaint);
                dotPaint.setColor(BOX_LINE);
                c.drawRect(x - 5 * s, y - 5 * s, x + 5 * s, y + 5 * s, dotPaint);
                return true;
            }
            case "turn": {
                dotPaint.setStyle(Paint.Style.FILL);
                dotPaint.setColor(BOX_EDGE);
                c.drawCircle(x, y, 10 * s, dotPaint);
                dotPaint.setColor(BOX_LINE);
                c.drawCircle(x, y, 8 * s, dotPaint);
                dotPaint.setStyle(Paint.Style.STROKE);
                dotPaint.setStrokeWidth(1.6f * s);
                dotPaint.setColor(0xFF03181C);
                c.drawArc(x - 4 * s, y - 4 * s, x + 4 * s, y + 4 * s, 36, 252, false, dotPaint);
                android.graphics.Path head = new android.graphics.Path();
                head.moveTo(x + 1.2f * s, y - 6.8f * s);
                head.lineTo(x + 1.4f * s, y - 3.2f * s);
                head.lineTo(x - 2.4f * s, y - 3.8f * s);
                c.drawPath(head, dotPaint);
                return true;
            }
            case "move": {
                dotPaint.setStyle(Paint.Style.STROKE);
                dotPaint.setColor(BOX_EDGE);
                dotPaint.setStrokeWidth(4 * s);
                c.drawLine(x - 8 * s, y, x + 8 * s, y, dotPaint);
                c.drawLine(x, y - 8 * s, x, y + 8 * s, dotPaint);
                dotPaint.setColor(Studio.INK);
                dotPaint.setStrokeWidth(1.8f * s);
                c.drawLine(x - 8 * s, y, x + 8 * s, y, dotPaint);
                c.drawLine(x, y - 8 * s, x, y + 8 * s, dotPaint);
                return true;
            }
            case "pivot": {
                dotPaint.setStyle(Paint.Style.FILL);
                dotPaint.setColor(Studio.GROUND);
                c.drawCircle(x, y, 7 * s, dotPaint);
                dotPaint.setStyle(Paint.Style.STROKE);
                dotPaint.setStrokeWidth(2 * s);
                dotPaint.setColor(d.color);
                c.drawCircle(x, y, 6 * s, dotPaint);
                dotPaint.setStyle(Paint.Style.FILL);
                c.drawCircle(x, y, 2.5f * s, dotPaint);
                return true;
            }
            default:
                return false;
        }
    }

    /** A pin name's pill: Studio's surface at 78%, the pilot's rgba(13,13,16,.78). */
    private static final int PIN_NAME_FILL = (0xC7 << 24) | (Studio.SURFACE & 0xFFFFFF);

    /** The pills of the names drawn on the last frame, in stage pixels {l, t, r, b} (read by the emulator's look check). */
    public final java.util.List<float[]> namePills = new java.util.ArrayList<>();

    /**
     * The pins' names, each on a dark pill as the pilot's, placed so none runs into another or covers a dot, and a name written
     * once where several pins of that name sit close together (PARITY row 26, {@link DotLabels}).
     */
    private void drawDotNames(Canvas c, float dp, java.util.List<Dot> all, boolean zoomed) {
        int n = all.size();
        float[] xs = new float[n], ys = new float[n], ws = new float[n];
        String[] names = new String[n];
        dotText.setColor(Studio.INK);
        dotText.setTextSize(11 * dp / fitS);
        for (int i = 0; i < n; i++) {
            Dot d = all.get(i);
            xs[i] = d == dragging ? dragX : d.x;
            ys[i] = d == dragging ? dragY : d.y;
            names[i] = d.label;
            ws[i] = d.label == null ? 0 : dotText.measureText(d.label);
        }
        float s = dp / fitS;
        float[][] pills = DotLabels.place(xs, ys, names, ws, 20 * s, 7 * s, 6 * s, 64 * s);
        if (!zoomed) namePills.clear();
        Paint.FontMetrics fm = dotText.getFontMetrics();
        for (int i = 0; i < n; i++) {
            float[] p = pills[i];
            if (p == null) continue;
            if (!zoomed) namePills.add(p);
            dotPaint.setStyle(Paint.Style.FILL);
            dotPaint.setColor(PIN_NAME_FILL);
            float rr = (p[3] - p[1]) / 2;
            c.drawRoundRect(p[0], p[1], p[2], p[3], rr, rr, dotPaint);
            c.drawText(names[i], p[0] + 6 * s, (p[1] + p[3]) / 2 - (fm.ascent + fm.descent) / 2, dotText);
        }
    }

    /** While a dot is dragged: a round loupe above the finger, three times the size, that follows it (the pin-placing ruling). */
    private void drawLoupe(Canvas c, float dp) {
        float r = 46 * dp, lx = Math.max(r, Math.min(getWidth() - r, fitX + dragX * fitS)), ly = fitY + dragY * fitS - 84 * dp;
        if (ly < r) ly = fitY + dragY * fitS + 84 * dp;
        int save = c.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addCircle(lx, ly, r, android.graphics.Path.Direction.CW);
        c.clipPath(clip);
        c.drawColor(Studio.SURFACE);
        float z = fitS * 3f;
        c.translate(lx - dragX * z, ly - dragY * z);
        c.scale(z, z);
        pose.draw(c);
        float oldFit = fitS;
        fitS = z;
        drawDots(c, dp, true);
        fitS = oldFit;
        c.restoreToCount(save);
        dotPaint.setStyle(Paint.Style.STROKE);
        dotPaint.setStrokeWidth(2 * dp);
        dotPaint.setColor(Studio.INK);
        c.drawCircle(lx, ly, r, dotPaint);
        dotPaint.setStyle(Paint.Style.FILL);
        dotPaint.setColor(com.fadcam.ui.faditor.Studio.ARMED);
        c.drawCircle(lx, ly, 2.5f * dp, dotPaint);
    }

    private Dot hit(float cx, float cy) {
        if (marks == null) return null;
        float dp = getResources().getDisplayMetrics().density, reach = 24 * dp / fitS;
        Dot best = null;
        float bd = reach * reach;
        for (Dot d : marks.dots()) {
            float dx = d.x - cx, dy = d.y - cy, dd = dx * dx + dy * dy;
            if (dd <= bd) {
                bd = dd;
                best = d;
            }
        }
        return best;
    }

    // HOV-b (12-18): a pen or mouse over a handle is told what it does (pins by name, the box's corners, turn and move).
    private final com.fadcam.ui.faditor.HoverSpots hoverSpots = new com.fadcam.ui.faditor.HoverSpots(this, this::hoverLabelAt);

    @Override
    public boolean onHoverEvent(android.view.MotionEvent e) {
        hoverSpots.onHover(e);
        return super.onHoverEvent(e);
    }

    /** The label of the handle under (x, y) in this view's pixels, or null. */
    @androidx.annotation.Nullable
    CharSequence hoverLabelAt(float x, float y) {
        if (marks == null || picking || dragging != null || moving) return null;
        Dot d = hit((x - fitX) / fitS, (y - fitY) / fitS);
        return d == null ? null : StageHoverLabels.forDot(d.kind, d.glyph, d.label);
    }

    /** A finger on the body while performing: it takes the character with it (walking). Coordinates are the character's own. */
    public interface BodyDrag {
        /** Does a finger going down here take the body? (Only when the character can travel.) */
        boolean grab(float x, float y);

        void drag(float x, float y);

        void release();
    }

    /** Fingers on a live stage (Motion and Perform), each on its own; {@link LiveGrab} decides what each one takes. */
    private StageFingers fingers;

    public void setFingers(StageFingers f) {
        if (fingers != null) fingers.upAll();
        fingers = f;
    }

    /** True when the fingers have this event: nothing else on the stage reads it. */
    private boolean fingersTook(android.view.MotionEvent e) {
        if (fingers == null) return false;
        if (marks != null || picking) {                                   // building, or picking a piece: nothing is held
            if (fingers.any()) fingers.upAll();
            return false;
        }
        int act = e.getActionMasked(), i = e.getActionIndex();
        switch (act) {
            case android.view.MotionEvent.ACTION_DOWN:
                fingers.upAll();                                          // (a gesture whose end never came)
                // fall through
            case android.view.MotionEvent.ACTION_POINTER_DOWN: {
                boolean had = fingers.any();
                boolean took = fingers.down(e.getPointerId(i), (e.getX(i) - fitX) / fitS, (e.getY(i) - fitY) / fitS);
                return took || had && fingers.any();
            }
            case android.view.MotionEvent.ACTION_MOVE: {
                if (!fingers.any()) return false;
                for (int k = 0; k < e.getPointerCount(); k++)
                    if (fingers.holds(e.getPointerId(k))) fingers.move(e.getPointerId(k), (e.getX(k) - fitX) / fitS, (e.getY(k) - fitY) / fitS);
                return true;
            }
            case android.view.MotionEvent.ACTION_POINTER_UP:
            case android.view.MotionEvent.ACTION_UP: {
                boolean had = fingers.any();
                fingers.up(e.getPointerId(i));
                if (act == android.view.MotionEvent.ACTION_UP) fingers.upAll();
                return had;
            }
            case android.view.MotionEvent.ACTION_CANCEL: {
                boolean had = fingers.any();
                fingers.upAll();
                return had;
            }
            default:
                return fingers.any();
        }
    }

    private BodyDrag body;
    private boolean bodyHeld;

    public void setBodyDrag(BodyDrag b) {
        body = b;
        bodyHeld = false;
    }

    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        if (fingersTook(e)) return true;
        if (body != null && marks == null && !picking && e.getPointerCount() == 1) {
            float bx = (e.getX() - fitX) / fitS, by = (e.getY() - fitY) / fitS;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    bodyHeld = body.grab(bx, by);
                    if (bodyHeld) return true;
                    break;
                case android.view.MotionEvent.ACTION_MOVE:
                    if (bodyHeld) {
                        body.drag(bx, by);
                        return true;
                    }
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    if (bodyHeld) {
                        bodyHeld = false;
                        body.release();
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        if (bodyHeld) {                                                  // a second finger came down: let go of the body
            bodyHeld = false;
            body.release();
        }
        scale.onTouchEvent(e);
        if (scale.isInProgress() || e.getPointerCount() > 1) {          // two fingers: zoom and pan, never a drag of a dot
            if (marks != null && (dragging != null || moving)) marks.cancelDrag();
            dragging = null;
            moving = false;
            if (e.getActionMasked() == android.view.MotionEvent.ACTION_MOVE && e.getPointerCount() == 2 && zoom > 1.001f) {
                float fx = (e.getX(0) + e.getX(1)) / 2f, fy = (e.getY(0) + e.getY(1)) / 2f;
                panX += fx - lastFx;
                panY += fy - lastFy;
                lastFx = fx;
                lastFy = fy;
            }
            invalidate();
            return true;
        }
        if (marks == null || picking) {                                   // the pick tool wins over the pins (the whole character's are up from the start)
            if (picking && pose != null && doc != null && e.getActionMasked() == android.view.MotionEvent.ACTION_UP && pickListener[0] != null) {
                CharacterDoc.Node n = pose.hit((e.getX() - fitX) / fitS, (e.getY() - fitY) / fitS);
                if (n != null) pickListener[0].accept(n.id);
            }
            return picking || super.onTouchEvent(e);
        }
        float cx = (e.getX() - fitX) / fitS, cy = (e.getY() - fitY) / fitS;
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                dragging = hit(cx, cy);
                dragX = cx;
                dragY = cy;
                moving = false;
                if (dragging != null) marks.picked(dragging);
                else moving = marks.beginMove(cx, cy);
                invalidate();
                return true;
            case android.view.MotionEvent.ACTION_MOVE:
                if (dragging != null) {
                    dragX = cx;
                    dragY = cy;
                    marks.moved(dragging, cx, cy, false);
                    invalidate();
                } else if (moving) {
                    marks.moveBy(cx, cy, false);
                    invalidate();
                }
                return true;
            case android.view.MotionEvent.ACTION_UP:
                if (moving) {
                    moving = false;
                    marks.moveBy(cx, cy, true);
                } else if (dragging != null) {
                    boolean moved = Math.hypot(dragX - dragging.x, dragY - dragging.y) > 2 / fitS;
                    Dot d = dragging;
                    dragging = null;
                    if (moved) marks.moved(d, cx, cy, true);
                } else marks.tap(cx, cy);
                invalidate();
                return true;
            case android.view.MotionEvent.ACTION_CANCEL:
                if (dragging != null || moving) marks.cancelDrag();
                dragging = null;
                moving = false;
                invalidate();
                return true;
            default:
                return true;
        }
    }

    /**
     * True when the real character is drawn by the GPU surface behind this view: this view then draws only what goes over it
     * (dots, boxes, the selection) and is see-through. False: this view draws the stand-in itself.
     */
    public void setGlBacked(boolean on) {
        glBacked = on;
        setBackgroundColor(on ? 0x00000000 : Studio.GROUND);
        invalidate();
    }

    /** The view's scale and offset (character pixels to this view's pixels), as the GPU drawing needs them. */
    public float viewScale() {
        return fitS;
    }

    public float viewX() {
        return fitX;
    }

    public float viewY() {
        return fitY;
    }

    /** The next tap on the picture takes the piece under the finger (the Pick a piece button). */
    public void setPicking(boolean on, java.util.function.Consumer<String> then) {
        picking = on;
        pickListener[0] = then;
    }

    public boolean picking() {
        return picking;
    }

    /** Frames the part in hand (or the whole character when nothing is in hand). */
    public void fitToHand() {
        zoom = 1f;
        panX = panY = 0;
        android.graphics.RectF r = selected == null || pose == null || doc == null ? null : pose.bounds(doc.find(selected));
        if (r != null && r.width() > 1 && r.height() > 1) {
            float viewW = getWidth() - 60 * getResources().getDisplayMetrics().density, viewH = getHeight() - 36 * getResources().getDisplayMetrics().density;
            zoom = Math.max(1f, Math.min(6f, 0.8f * Math.min(viewW / (r.width() * baseS), viewH / (r.height() * baseS))));
            float cx = r.centerX(), cy = r.centerY();
            panX = viewW / 2f - baseX - cx * baseS * zoom;
            panY = viewH / 2f - baseY - cy * baseS * zoom;
        }
        invalidate();
    }

    /** Cycles how the part in hand is shown: Spotlight, dashes, glow, corners, wash. Returns the new index. */
    public int cycleLook() {
        lookIndex = (lookIndex + 1) % LOOKS;
        invalidate();
        return lookIndex;
    }

    public int look() {
        return lookIndex;
    }

    private void drawSelection(Canvas c, android.graphics.RectF r, float dp, float s) {
        float w = Math.max(1f, dp) / s;
        line.setStrokeWidth(w);
        line.setPathEffect(null);
        line.setStyle(Paint.Style.STROKE);
        switch (lookIndex) {
            case 0: {   // Spotlight: everything else steps back
                if (glBacked) break;                            // (the GPU dims round the part's own outline, as the pilot's: no box)
                int save = c.save();
                c.clipRect(r, android.graphics.Region.Op.DIFFERENCE);
                dotPaint.setStyle(Paint.Style.FILL);
                dotPaint.setColor(0x99000000);
                c.drawRect(-10000, -10000, 20000, 20000, dotPaint);
                c.restoreToCount(save);
                c.drawRect(r, line);
                break;
            }
            case 1:     // dashes
                line.setPathEffect(new android.graphics.DashPathEffect(new float[]{6 * dp / s, 4 * dp / s}, 0));
                c.drawRect(r, line);
                line.setPathEffect(null);
                break;
            case 2:     // glow
                line.setStrokeWidth(w * 6);
                line.setAlpha(60);
                c.drawRect(r, line);
                line.setAlpha(255);
                line.setStrokeWidth(w);
                c.drawRect(r, line);
                break;
            case 3: {   // corners
                float k = Math.min(r.width(), r.height()) * 0.2f;
                line.setStrokeWidth(w * 2.5f);
                c.drawLine(r.left, r.top, r.left + k, r.top, line);
                c.drawLine(r.left, r.top, r.left, r.top + k, line);
                c.drawLine(r.right, r.top, r.right - k, r.top, line);
                c.drawLine(r.right, r.top, r.right, r.top + k, line);
                c.drawLine(r.left, r.bottom, r.left + k, r.bottom, line);
                c.drawLine(r.left, r.bottom, r.left, r.bottom - k, line);
                c.drawLine(r.right, r.bottom, r.right - k, r.bottom, line);
                c.drawLine(r.right, r.bottom, r.right, r.bottom - k, line);
                line.setStrokeWidth(w);
                break;
            }
            default:    // wash
                line.setStyle(Paint.Style.FILL);
                line.setAlpha(50);
                c.drawRect(r, line);
                line.setAlpha(255);
                line.setStyle(Paint.Style.STROKE);
                c.drawRect(r, line);
        }
    }

    /** Room round the picture while a character walks toward you: below the feet and each side, in character pixels (0 = none). */
    public void setRoom(float below, float side) {
        if (below == roomBelow && side == roomSide) return;
        roomBelow = below;
        roomSide = side;
        invalidate();
    }

    private float roomBelow, roomSide;
    // the pilot's framing (audit item 6): room to walk while alive, what the hint pill and the strip take, the ground line, the rings
    private boolean walkRoom;
    private float[] focusBox;
    private boolean haveView;
    private float curS, curX, curY;
    private long lastNs;
    private java.util.function.Consumer<String> hintSink;

    /** The box to close in on (character pixels, already grown round the part), or null for the whole character (audit item 7). */
    public void setFocus(float[] box) {
        if (java.util.Arrays.equals(box, focusBox)) return;
        focusBox = box == null ? null : box.clone();
        zoom = 1f;                                              // a new pick takes the view back from the fingers, as the pilot's
        panX = panY = 0;
        invalidate();
    }

    /** The hint goes to the room's pill instead of being drawn at the stage's foot (audit item 7). */
    public void setHintSink(java.util.function.Consumer<String> sink) {
        hintSink = sink;
        if (sink != null) sink.accept(hintText);
        invalidate();
    }
    private float topRoom, bottomRoom;
    private Double groundY;
    private java.util.List<float[]> rings;
    private CharacterDoc restOf;
    private PoseRenderer restBy;
    private double[] restCache;
    private final Paint aid = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** Alive and it travels: the fit leaves room to walk either side (the pilot's Perform and Motion). */
    public void setWalkRoom(boolean on) {
        if (on == walkRoom) return;
        walkRoom = on;
        invalidate();
    }

    /** Pixels the hint pill takes at the top and the buttons and strip at the bottom: the character is fitted between. */
    public void setCover(float top, float bottom) {
        if (Math.abs(top - topRoom) < 0.5f && Math.abs(bottom - bottomRoom) < 0.5f) return;
        topRoom = top;
        bottomRoom = bottom;
        invalidate();
    }

    /** The dashed ground line (stage y), or null; and the quiet rings on hands, feet and pins ({x, y, radius dp}), or null. */
    public void setLiveAids(Double ground, java.util.List<float[]> ringsNow) {
        boolean same = (ground == null ? groundY == null : groundY != null && Math.abs(ground - groundY) < 0.01) && ringsNow == rings;
        groundY = ground;
        rings = ringsNow;
        if (!same) invalidate();
    }

    /** The drawing's box at rest, worked out once per character (an edit brings a new document). */
    private double[] restBox() {
        if (doc != restOf || pose != restBy) {
            restOf = doc;
            restBy = pose;
            restCache = doc == null || pose == null || doc.root == null ? null : pose.restBounds(doc.root);
        }
        return restCache;
    }

    /** The pilot's live aids, over the character: the ground line (1 dp, dashes 2 / 6, ink at 16%) and the rings (1.5 dp, white at 34%). */
    private void drawLiveAids(Canvas c, float dp, float s) {
        aid.setStyle(Paint.Style.STROKE);
        if (groundY != null) {
            aid.setColor(0x29E4E4E7);
            aid.setStrokeWidth(dp / s);
            aid.setPathEffect(new android.graphics.DashPathEffect(new float[]{2 * dp / s, 6 * dp / s}, 0));
            float y = groundY.floatValue();
            c.drawLine((-fitX) / s, y, (getWidth() - fitX) / s, y, aid);
            aid.setPathEffect(null);
        }
        java.util.List<float[]> r = rings;
        if (r != null) {
            aid.setColor(0x57FFFFFF);
            aid.setStrokeWidth(1.5f * dp / s);
            for (float[] q : r) c.drawCircle(q[0], q[1], q[2] * dp / s, aid);
        }
    }
    private android.graphics.RectF fitRect, fitBox;

    /**
     * The frame is on: fit {@code box} (the character's drawing, in character pixels) into {@code rect} (stage pixels) instead of the
     * whole canvas into the stage. Both null puts the stage back as it always was. The view is then {@link #setView}'s to move.
     */
    public void setFit(android.graphics.RectF rect, android.graphics.RectF box) {
        boolean same = (rect == null ? fitRect == null : rect.equals(fitRect)) && (box == null ? fitBox == null : box.equals(fitBox));
        if (same) return;
        fitRect = rect == null ? null : new android.graphics.RectF(rect);
        fitBox = box == null ? null : new android.graphics.RectF(box);
        invalidate();
    }

    /** Where the view is now relative to the fitted one: scale (1 = fitted), and the pan in pixels. */
    public void setView(float zoomTo, float panXTo, float panYTo) {
        if (zoomTo == zoom && panXTo == panX && panYTo == panY) return;     // item 43: the frame's camera sets it every frame
        zoom = zoomTo;
        panX = panXTo;
        panY = panYTo;
        invalidate();
    }

    public float zoomNow() {
        return zoom;
    }

    public float panXNow() {
        return panX;
    }

    public float panYNow() {
        return panY;
    }

    /** The fitted view (before zoom and pan): scale and origin, as last drawn. */
    public float[] baseView() {
        return new float[]{baseS, baseX, baseY};
    }

    public void setHint(String s) {
        hintText = s == null ? "" : s;
        if (hintSink != null) hintSink.accept(hintText);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float dp = getResources().getDisplayMetrics().density;
        float hintRoom = hintText.isEmpty() || hintSink != null ? 0 : 28 * dp;   // the hint line's room at the foot (none: the pill has it)
        if (doc != null && pose != null && doc.w > 0 && doc.h > 0) {
            // the pilot's fit (al-app.js fit / fitTo): the drawing's own box, with room to walk while it is alive, fitted into what the
            // hint pill (top) and the buttons and strip (bottom) leave of the whole stage, 14 dp clear of the sides
            float[] b = focusBox != null ? focusBox : StageFit.box(restBox(), doc.w, doc.h, walkRoom, roomBelow, roomSide);
            float[] v = StageFit.fit(b, getWidth(), getHeight(), topRoom, Math.max(bottomRoom, hintRoom), dp, doc.w, doc.h, focusBox != null ? 8 : StageFit.PAD_DP);
            // audit item 7: the view glides to a new framing (the pilot's 1 - e^(-14 dt) a frame), never jumps
            long now = System.nanoTime();
            if (!haveView || fitRect != null) {
                curS = v[0]; curX = v[1]; curY = v[2];
                haveView = true;
            } else {
                float dt = Math.min(0.05f, Math.max(0.001f, (now - lastNs) / 1e9f)), k = 1f - (float) Math.exp(-14 * dt);
                curS += (v[0] - curS) * k; curX += (v[1] - curX) * k; curY += (v[2] - curY) * k;
                if (Math.abs(v[0] - curS) < 0.001f * v[0] && Math.abs(v[1] - curX) < 0.3f && Math.abs(v[2] - curY) < 0.3f) {
                    curS = v[0]; curX = v[1]; curY = v[2];
                } else postInvalidateOnAnimation();
            }
            lastNs = now;
            float s = curS, ox = curX, oy = curY;
            if (fitRect != null && fitBox != null && fitBox.width() > 1 && fitBox.height() > 1) {     // the frame is on: the character is fitted INTO it (scene slice)
                s = Math.min((fitRect.width() - 8 * dp) / fitBox.width(), (fitRect.height() - 5.6f * dp) / fitBox.height());
                ox = fitRect.centerX() - fitBox.centerX() * s;
                oy = fitRect.centerY() - fitBox.centerY() * s;
            }
            int save = c.save();
            fitS = s;
            fitX = ox;
            fitY = oy;
            baseS = s;
            baseX = ox;
            baseY = oy;
            fitS = s * zoom;
            fitX = ox + panX;
            fitY = oy + panY;
            s = s * zoom;
            c.translate(ox + panX, oy + panY);
            c.scale(s, s);
            if (marks != null) drawMarks(c, dp);
            else if (!glBacked) pose.draw(c);
            if (marks == null) drawLiveAids(c, dp, s);
            if (selected != null && marks == null && selectionShown) {
                CharacterDoc.Node n = doc.find(selected);
                android.graphics.RectF r = n == null ? null : pose.bounds(n);
                if (r != null) drawSelection(c, r, dp, s);
            }
            c.restoreToCount(save);
        }
        if (marks != null && dragging != null && doc != null && pose != null && marks.loupe()) drawLoupe(c, dp);
        if (!hintText.isEmpty() && hintSink == null) c.drawText(hintText, 12 * dp, getHeight() - 10 * dp, hint);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (pose != null) pose.release();
        pose = null;
    }
}
