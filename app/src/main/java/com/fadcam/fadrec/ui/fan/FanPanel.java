package com.fadcam.fadrec.ui.fan;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.fadcam.fadrec.ui.AnnotationView;
import com.fadcam.ui.capture.RecordButton;
import com.fadcam.ui.dialogkit.DialogJoybot;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyDialogCard;
import com.fadcam.ui.dialogkit.KitButtons;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the fan opens: buttons around the thumb, or one card. It says where it wants its window ({@link #window}) and places its
 * buttons inside it; {@link Fan} moves the window there.
 */
final class FanPanel extends FrameLayout {

    static final int[] COLOURS = {0xFFF44336, 0xFF2196F3, 0xFF4CAF50, 0xFFFFEB3B, 0xFFFFFFFF, 0xFF000000};
    private static final int[] COLOUR_IDS = {R.id.fan_red, R.id.fan_blue, R.id.fan_green, R.id.fan_yellow, R.id.fan_white, R.id.fan_black};
    private static final int[] CLASSIC_COLOURS = {R.id.btnColorRed, R.id.btnColorBlue, R.id.btnColorGreen, R.id.btnColorYellow, R.id.btnColorWhite, R.id.btnColorBlack};
    private static final int[] COLOUR_NAMES = {R.string.fan_red, R.string.fan_blue, R.string.fan_green, R.string.fan_yellow, R.string.fan_white, R.string.fan_black};
    private static final int CARD_W = 272, BOT = 84, HEAD = 14, BOT_ROOM = 56 + HEAD;     // he bobs: room above his head

    /** Where the window goes, in screen pixels. */
    final Rect window = new Rect();

    private final FanHost host;
    private final Runnable moved;
    private final FanCards cards;
    private final float d;
    private final RecordButton record;
    private final FanButton pause, webcam, visualiser, draw, drawings, undo, redo, eraser, select, text, shape, any, width, more;
    private final FanButton[] colours = new FanButton[6];
    private final TextView time, undoN, redoN, say;
    private final Map<View, float[]> at = new LinkedHashMap<>();       // the ring's buttons, their middles on the screen
    private final Paint veil = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Rect area = new Rect(), tab = new Rect();
    private FanEdge edge = FanEdge.RIGHT;
    private float x, y;
    private int mode = -1;
    @Nullable private JoyDialogCard card;
    @Nullable private DialogJoybot bot;
    @Nullable private View under;
    private boolean open;

    /** @param moved the window or what is in it changed place */
    FanPanel(@NonNull Context c, FanHost host, Runnable moved) {
        super(c);
        this.host = host;
        this.moved = moved;
        d = getResources().getDisplayMetrics().density;
        setId(R.id.fan_panel);
        setWillNotDraw(false);
        setClipChildren(false);
        setClickable(true);
        setOnClickListener(v -> leave());       // a tap between the buttons

        record = new RecordButton(c);
        record.setOnClickListener(v -> act(() -> {
            if (host.taking()) host.stopTake();
            else host.press(R.id.btnRecordingCollapsed);
        }, true));
        addView(record, new LayoutParams(px(56), px(56)));
        pause = ring(FanButton.icon(c, R.id.fan_pause, R.string.floating_menu_pause, FanIcon.PAUSE), () -> {
            if (host.heldByMenu()) host.keepPaused();
            else host.press(R.id.btnPauseResumeRec);
        }, true);
        webcam = ring(FanButton.icon(c, R.id.fan_webcam, R.string.fan_webcam, FanIcon.WEBCAM), () -> host.press(R.id.btnWebcamToggle), false);
        visualiser = ring(FanButton.icon(c, R.id.fan_visualiser, R.string.fan_visualiser, FanIcon.VISUALISER), () -> host.press(R.id.btnVisualiserToggle), false);
        draw = ring(FanButton.icon(c, R.id.fan_draw, R.string.fan_draw, FanIcon.BRUSH), this::drawOrStop, true);
        drawings = ring(FanButton.icon(c, R.id.fan_drawings, R.string.fan_drawings, FanIcon.FOLDER), this::showDrawings, false);
        undo = ring(FanButton.icon(c, R.id.fan_undo, R.string.fan_undo, FanIcon.UNDO), () -> host.press(R.id.btnUndo), false);
        redo = ring(FanButton.icon(c, R.id.fan_redo, R.string.fan_redo, FanIcon.REDO), () -> host.press(R.id.btnRedo), false);
        eraser = ring(FanButton.icon(c, R.id.fan_eraser, R.string.fan_eraser, FanIcon.ERASER),
                () -> host.press(host.canvas().getState().isEraserMode() && !host.canvas().isSelectionMode() ? R.id.btnPenTool : R.id.btnEraserTool), false);
        select = ring(FanButton.icon(c, R.id.fan_select, R.string.fan_select, FanIcon.SELECT), () -> host.press(R.id.btnSelectTool), false);
        text = ring(FanButton.icon(c, R.id.fan_text, R.string.fan_text, FanIcon.TEXT), () -> host.press(R.id.btnTextTool), true);
        shape = ring(FanButton.icon(c, R.id.fan_shape, R.string.fan_shape, FanIcon.SHAPE), () -> host.press(R.id.btnShapeTool), true);
        for (int i = 0; i < 6; i++) {
            int which = CLASSIC_COLOURS[i];
            colours[i] = ring(FanButton.colour(c, COLOUR_IDS[i], COLOUR_NAMES[i], COLOURS[i]), () -> {
                host.press(R.id.btnPenTool);        // a colour always picks up the pen
                host.press(which);
            }, false);
        }
        any = ring(FanButton.rainbow(c, R.id.fan_any_colour, R.string.fan_any_colour), () -> {
            host.press(R.id.btnPenTool);
            host.press(R.id.btnColorPicker);
        }, true);
        width = ring(FanButton.icon(c, R.id.fan_width, R.string.fan_width, FanIcon.WIDTH), () -> show(cardOf(2), "present-right"), false);
        more = ring(FanButton.icon(c, R.id.fan_more, R.string.fan_more, FanIcon.MORE), () -> show(cardOf(1), "checklists"), false);

        time = label(R.id.fan_time, 12);
        time.setTypeface(ResourcesCompat.getFont(c, R.font.joy_mono));
        undoN = label(R.id.fan_undo_n, 11);
        redoN = label(R.id.fan_redo_n, 11);
        say = label(R.id.fan_say, 14);
        say.setTypeface(KitButtons.display(c, 700));
        cards = new FanCards(c, host, this::act, this::showDrawings);
        for (View v : cards.all()) {
            v.setVisibility(GONE);
            addView(v, new LayoutParams(px(CARD_W), LayoutParams.WRAP_CONTENT));
        }
        for (FanButton b : new FanButton[]{redo, width, more}) size(b, 42);      // the outer ring is the fuller one
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setVisibility(GONE);
        setVisibility(GONE);
    }

    private JoyDialogCard cardOf(int i) { return i == 0 ? cards.drawings : i == 1 ? cards.more : cards.width; }

    private void drawOrStop() {
        boolean starting = !host.drawing();
        host.press(R.id.btnToggleAnnotation);
        if (!starting) return;
        if (host.drawingsHidden()) host.press(R.id.btnToggleCanvasVisibility);
        host.press(R.id.btnPenTool);
    }

    private void showDrawings() {
        cards.readRecent();
        show(cards.drawings, "inspecting-files");
    }

    private void act(Runnable what, boolean leave) {
        what.run();
        refresh();
        if (leave) leave();
    }

    private void leave() { if (open) host.toggle(); }

    // ---- opening and closing

    /** @param tab the tab, @param area the part of the screen without the system's bars; both in screen pixels */
    void open(Rect tab, Rect area, FanEdge e) {
        open = true;
        this.tab.set(tab);
        this.area.set(area);
        if (e == FanEdge.MIDDLE) {
            edge = tab.centerX() > area.centerX() ? FanEdge.RIGHT : FanEdge.LEFT;
            x = tab.centerX();
            y = tab.centerY();
        } else {
            edge = e;
            x = e == FanEdge.LEFT ? tab.left : e == FanEdge.RIGHT ? tab.right : tab.centerX();
            y = e == FanEdge.TOP ? tab.top : e == FanEdge.BOTTOM ? tab.bottom : tab.centerY();
        }
        animate().cancel();
        setAlpha(1f);
        card = null;
        mode = -1;
        refresh();
        setVisibility(VISIBLE);
    }

    void close() {
        open = false;
        hit(null);
        animate().cancel();
        animate().alpha(0f).setDuration(110).withEndAction(() -> {
            setVisibility(GONE);
            putCardAway();
            mode = -1;
        }).start();
    }

    boolean cardOpen() { return card != null; }

    void refresh() {
        cards.refresh();
        boolean taking = host.taking(), drawing = host.drawing();
        // the same red and yellow Joybot as everywhere; yellow also while it only waits for this to close
        record.setId(taking ? R.id.fan_stop : R.id.fan_record);
        record.setRecording(taking);
        record.setPaused(taking && host.paused());
        boolean mine = host.paused() && !host.heldByMenu();
        pause.on(mine);
        pause.say(getContext().getString(mine ? R.string.floating_menu_resume : R.string.floating_menu_pause));
        state(webcam, host.webcam(), R.string.fan_webcam);
        state(visualiser, host.visualiser(), R.string.fan_visualiser);
        draw.show(drawing ? FanIcon.CLOSE : FanIcon.BRUSH);
        draw.say(getContext().getString(drawing ? R.string.fan_stop_drawing : R.string.fan_draw));
        time();
        AnnotationView v = host.canvas();
        if (v != null && v.getState() != null) {
            boolean sel = v.isSelectionMode(), rub = !sel && v.getState().isEraserMode();
            eraser.on(rub);
            select.on(sel);
            int now = v.getState().getCurrentColor();
            boolean one = false;
            for (int i = 0; i < 6; i++) {
                colours[i].on(!sel && !rub && now == COLOURS[i]);
                one |= now == COLOURS[i];
            }
            any.on(!sel && !rub && !one);
            undoN.setText(String.valueOf(v.getUndoCount()));
            redoN.setText(String.valueOf(v.getRedoCount()));
            undo.setAlpha(v.canUndo() ? 1f : 0.4f);
            redo.setAlpha(v.canRedo() ? 1f : 0.4f);
        }
        int is = drawing ? taking ? 3 : 2 : taking ? 1 : 0;
        if (open && card == null && is != mode) layRing(is);
    }

    private void state(FanButton b, boolean on, int name) {
        b.on(on);
        b.say(getContext().getString(name) + ": " + getContext().getString(on ? R.string.webcam_overlay_on : R.string.webcam_overlay_off));
    }

    void time() {
        boolean p = host.paused();
        time.setText(p ? getContext().getString(R.string.fan_paused_at, host.takeTime()) : host.takeTime());
        time.setTextColor(ContextCompat.getColor(getContext(), p ? R.color.s_careful : R.color.s_danger));
    }

    // ---- the ring

    private void layRing(int is) {
        mode = is;
        at.clear();
        boolean drawing = is >= 2, taking = is == 1 || is == 3;
        List<View> in = new ArrayList<>(), out = new ArrayList<>();
        if (drawing) {
            in.add(undo); in.add(eraser); in.add(select); in.add(text); in.add(shape); in.add(draw);
            out.add(redo);
            for (View v : colours) out.add(v);
            out.add(any); out.add(width); out.add(more);
        } else if (taking) {
            in.add(webcam); in.add(pause); in.add(record); in.add(draw); in.add(visualiser); in.add(drawings);
        } else {
            in.add(webcam); in.add(draw); in.add(record); in.add(visualiser); in.add(drawings);
        }
        float w = area.width() / d, h = area.height() / d, ax = (x - area.left) / d, ay = (y - area.top) / d;
        size(record, drawing ? 38 : 56);
        size(pause, drawing ? 38 : 48);
        // while drawing the take keeps its own buttons, close to the tab
        List<View> near = new ArrayList<>();
        if (is == 3) { near.add(record); near.add(time); near.add(pause); }
        else if (is == 2) near.add(record);
        else if (is == 1) near.add(time);
        float far = 0f;
        if (!near.isEmpty()) far = put(near, FanRing.place(near.size(), 54f, 104f, is == 3 ? 40f : 0f, edge, ax, ay, w, h));
        boolean many = drawing || taking;
        far = put(in, FanRing.place(in.size(), Math.max(many ? 104f : 96f, far + 46f), many ? 158f : 150f, 49f, edge, ax, ay, w, h));
        if (drawing) put(out, FanRing.place(out.size(), Math.max(164f, far + 54f), 158f, 41f, edge, ax, ay, w, h));

        window.set(tab);
        for (float[] p : at.values()) window.union((int) p[0] - px(46), (int) p[1] - px(66), (int) p[0] + px(46), (int) p[1] + px(46));
        window.intersect(area.left, 0, area.right, Math.max(area.bottom, tab.bottom));
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setVisibility(GONE);
        int i = 0;
        for (View v : at.keySet()) pop(v, i++);
        if (drawing) { pop(undoN, 0); pop(redoN, 1); }
        moved.run();
        requestLayout();
        invalidate();
    }

    /** @return how far from the tab they went */
    private float put(List<View> v, FanRing r) {
        for (int i = 0; i < r.at.length; i++) at.put(v.get(i), new float[]{area.left + r.at[i][0] * d, area.top + r.at[i][1] * d});
        return r.radius;
    }

    private void size(View v, int dp) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        lp.width = lp.height = px(dp);
        v.setLayoutParams(lp);
    }

    private void pop(View v, int i) {
        v.setVisibility(VISIBLE);
        v.animate().cancel();
        v.setScaleX(1f);
        v.setScaleY(1f);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        v.setScaleX(0.6f);
        v.setScaleY(0.6f);
        v.animate().scaleX(1f).scaleY(1f).setStartDelay(i * 8L).setDuration(200).setInterpolator(new OvershootInterpolator(1.6f)).start();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        for (Map.Entry<View, float[]> e : at.entrySet()) middle(e.getKey(), e.getValue()[0], e.getValue()[1]);
        if (at.containsKey(undo)) {
            float[] u = at.get(undo), o = at.get(redo);
            middle(undoN, u[0] + 17 * d, u[1] + 17 * d);
            middle(redoN, o[0] + 17 * d, o[1] + 17 * d);
        }
    }

    /** The child's middle goes to this place on the screen. */
    private void middle(View v, float sx, float sy) {
        int w = v.getMeasuredWidth(), h = v.getMeasuredHeight();
        int l = Math.round(sx - window.left - w / 2f), t = Math.round(sy - window.top - h / 2f);
        l = Math.max(0, Math.min(getWidth() - w, l));
        v.layout(l, t, l + w, t + h);
    }

    @Override protected void onDraw(@NonNull Canvas c) {
        if (card != null) return;
        float vx = x - window.left, vy = y - window.top, r = 260 * d;
        // gone before the window ends, wherever that is not the end of the screen: no box around the buttons
        if (window.left > area.left) r = Math.min(r, vx);
        if (window.top > area.top) r = Math.min(r, vy);
        if (window.right < area.right) r = Math.min(r, getWidth() - vx);
        if (window.bottom < area.bottom) r = Math.min(r, getHeight() - vy);
        r = Math.max(r, 60 * d);
        veil.setShader(new RadialGradient(vx, vy, r, new int[]{0xA0000000, 0x88000000, 0x30000000, 0}, new float[]{0f, 0.45f, 0.8f, 1f}, Shader.TileMode.CLAMP));
        c.drawCircle(vx, vy, r, veil);
    }

    // ---- sliding out of the tab onto a button

    void slide(float sx, float sy) {
        View best = null;
        float near = 36 * d;
        for (Map.Entry<View, float[]> e : at.entrySet()) {
            if (e.getKey() == time) continue;
            float far = (float) Math.hypot(e.getValue()[0] - sx, e.getValue()[1] - sy);
            if (far < near) {
                near = far;
                best = e.getKey();
            }
        }
        if (best != under) hit(best);
    }

    private void hit(@Nullable View v) {
        if (under != null) {
            if (under instanceof FanButton) ((FanButton) under).hit(false);
            under.animate().scaleX(1f).scaleY(1f).setDuration(90).start();
        }
        under = v;
        say.setVisibility(v == null ? GONE : VISIBLE);
        if (v == null) return;
        if (v instanceof FanButton) ((FanButton) v).hit(true);
        v.animate().cancel();
        v.animate().scaleX(1.22f).scaleY(1.22f).setStartDelay(0).setDuration(90).start();
        say.setText(v.getContentDescription());
        say.bringToFront();
        say.measure(MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED);
        float[] p = at.get(v);
        // above the finger, or below it where the screen ends
        float up = p[1] - 48 * d - window.top < 14 * d ? 48 * d : -48 * d;
        say.setTranslationX(Math.max(0, Math.min(getWidth() - say.getMeasuredWidth(), p[0] - window.left - say.getMeasuredWidth() / 2f)));
        say.setTranslationY(p[1] + up - window.top - say.getMeasuredHeight() / 2f);
    }

    /** The finger let go: does what the button under it does. */
    void release() {
        View v = under;
        hit(null);
        if (v != null) v.performClick();
    }

    // ---- the cards

    private void show(JoyDialogCard which, String joybotDoes) {
        putCardAway();
        card = which;
        at.clear();
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).setVisibility(GONE);
        cards.refresh();
        int w = px(CARD_W), room = px(BOT_ROOM), gap = px(14), edgeGap = px(6);
        which.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(area.height() - room - 2 * edgeGap, MeasureSpec.AT_MOST));
        int h = which.getMeasuredHeight() + room;
        int l = edge == FanEdge.LEFT ? tab.right + gap : edge == FanEdge.RIGHT ? tab.left - gap - w : tab.centerX() - w / 2;
        int t = edge == FanEdge.TOP ? tab.bottom + gap - room / 2 : edge == FanEdge.BOTTOM ? tab.top - gap - h : tab.centerY() - h / 2;
        l = Math.max(area.left + edgeGap, Math.min(area.right - edgeGap - w, l));
        t = Math.max(area.top, Math.min(area.bottom - edgeGap - h, t));
        window.set(l, t, l + w, t + h);
        LayoutParams lp = new LayoutParams(w, which.getMeasuredHeight());
        lp.topMargin = room;
        which.setLayoutParams(lp);
        which.setPivotX(edge == FanEdge.LEFT ? 0 : edge == FanEdge.RIGHT ? w : w / 2f);
        which.setPivotY(which.getMeasuredHeight() / 2f);
        pop(which, 0);
        // he sits on it (owner's pick)
        bot = new DialogJoybot(getContext());
        LayoutParams seat = new LayoutParams(px(BOT), px(BOT), Gravity.TOP | Gravity.END);
        seat.topMargin = px(HEAD);
        addView(bot, seat);
        bot.play(joybotDoes);
        bot.arrive(DialogKind.Arrival.POP, null, new Rect(w - px(BOT), px(HEAD), w, px(HEAD + BOT)), null);
        moved.run();
        requestLayout();
        invalidate();
    }

    private void putCardAway() {
        if (bot != null) removeView(bot);
        bot = null;
        if (card != null) card.setVisibility(GONE);
        card = null;
    }

    // ---- building

    private FanButton ring(FanButton b, Runnable what, boolean leave) {
        b.setOnClickListener(v -> act(what, leave));
        addView(b, new LayoutParams(px(48), px(48)));
        return b;
    }

    private TextView label(int id, int sp) {
        TextView t = new TextView(getContext());
        t.setId(id);
        t.setTextSize(sp);
        t.setTextColor(ContextCompat.getColor(getContext(), R.color.s_ink));
        t.setGravity(Gravity.CENTER);
        t.setPadding(px(sp > 12 ? 8 : 5), px(sp > 12 ? 4 : 1), px(sp > 12 ? 8 : 5), px(sp > 12 ? 4 : 1));
        GradientDrawable g = new GradientDrawable();
        g.setColor(ContextCompat.getColor(getContext(), R.color.s_ground));
        g.setCornerRadius(px(8));
        t.setBackground(g);
        addView(t, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        return t;
    }

    private int px(float dp) { return Math.round(dp * d); }
}
