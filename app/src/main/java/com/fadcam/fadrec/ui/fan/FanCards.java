package com.fadcam.fadrec.ui.fan;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.fadcam.fadrec.ui.AnnotationView;
import com.fadcam.ui.dialogkit.JoyDialogCard;
import com.fadcam.ui.dialogkit.KitButtons;

import java.util.ArrayList;
import java.util.List;

/**
 * The fan's three cards, on the app's own doodled card: Drawings (at rest), More (while drawing) and Thickness. They are built once
 * and stay, so what they say is always up to date.
 */
final class FanCards {

    /** What a row does once it is tapped. */
    interface Act { void run(Runnable what, boolean leave); }

    static final float[] DOTS = {5f, 9f, 15f, 22f};
    private static final int[] WIDTHS = {R.id.btnWidthThin, R.id.btnWidthMedium, R.id.btnWidthThick, R.id.btnWidthExtraThick};
    private static final int[] BOARDS = {R.id.btnBoardNone, R.id.btnBoardBlack, R.id.btnBoardWhite};

    final JoyDialogCard drawings, more, width;
    private final Context c;
    private final FanHost host;
    private final Act act;
    private final float d;
    private final int ink, dim, armed, black;
    private final TextView name, about;
    private final LinearLayout recent;
    private final FanButton hideIdle, layersIdle, pagesIdle, webcam, visualiser;
    private final Row hide, snap, layers, pages;
    private final FanButton[] widths = new FanButton[4];
    private final TextView[] boards = new TextView[3];

    FanCards(Context c, FanHost host, Act act, Runnable showDrawings) {
        this.c = c;
        this.host = host;
        this.act = act;
        d = c.getResources().getDisplayMetrics().density;
        ink = ContextCompat.getColor(c, R.color.s_ink);
        dim = ContextCompat.getColor(c, R.color.s_ink_dim);
        armed = ContextCompat.getColor(c, R.color.s_armed);
        black = ContextCompat.getColor(c, R.color.s_ground);

        // ---- Drawings
        drawings = new JoyDialogCard(c);
        LinearLayout in = inside(drawings, R.string.fan_drawings);
        LinearLayout now = new LinearLayout(c);
        now.setId(R.id.fan_project_row);
        now.setOrientation(LinearLayout.VERTICAL);
        now.setPadding(px(16), px(8), px(16), px(8));
        now.setBackground(pill(18));
        now.setContentDescription(c.getString(R.string.fan_rename));
        name = text(15, ink, true);
        name.setId(R.id.fan_project_name);
        about = text(13, dim, false);
        about.setId(R.id.fan_project_about);
        about.setSingleLine(false);
        about.setMaxLines(2);
        now.addView(name);
        now.addView(about);
        now.setOnClickListener(v -> act.run(() -> host.press(R.id.btnCurrentProject), true));
        in.addView(now, line(4));
        recent = new LinearLayout(c);
        recent.setOrientation(LinearLayout.VERTICAL);
        in.addView(recent, line(0));
        row(in, R.id.fan_project_new, FanIcon.PLUS, R.string.fan_new_drawing, () -> act.run(host::newDrawing, true));
        row(in, R.id.fan_project_list, FanIcon.FOLDER, R.string.fan_all_drawings, () -> act.run(() -> host.press(R.id.btnManageProjects), true));
        LinearLayout four = across(in);
        hideIdle = put(four, FanButton.icon(c, R.id.fan_hide_idle, R.string.fan_hide, FanIcon.EYE), this::hide);
        layersIdle = put(four, FanButton.icon(c, R.id.fan_layers_idle, R.string.fan_layers, FanIcon.LAYERS), () -> act.run(() -> host.press(R.id.btnLayers), true));
        pagesIdle = put(four, FanButton.icon(c, R.id.fan_pages_idle, R.string.fan_pages, FanIcon.PAGE), () -> act.run(() -> host.press(R.id.btnPages), true));
        put(four, FanButton.icon(c, R.id.fan_small_bar, R.string.fan_small_bar, FanIcon.MORE), () -> act.run(host::smallBar, false));

        // ---- More
        more = new JoyDialogCard(c);
        in = inside(more, R.string.fan_more);
        hide = row(in, R.id.fan_hide, FanIcon.EYE, R.string.fan_hide, this::hide);
        LinearLayout board = across(in);
        int[] ids = {R.id.fan_board_none, R.id.fan_board_black, R.id.fan_board_white};
        int[] says = {R.string.fan_board_none, R.string.fan_board_black, R.string.fan_board_white};
        for (int i = 0; i < 3; i++) {
            TextView t = text(14, ink, true);
            t.setId(ids[i]);
            t.setText(says[i]);
            t.setContentDescription(c.getString(R.string.fan_board) + ": " + c.getString(says[i]));
            t.setGravity(Gravity.CENTER);
            t.setClickable(true);
            int which = BOARDS[i];
            t.setOnClickListener(v -> act.run(() -> host.press(which), false));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(44), 1f);
            if (i > 0) lp.setMarginStart(px(4));
            board.addView(t, lp);
            boards[i] = t;
        }
        snap = row(in, R.id.fan_snap, FanIcon.GUIDES, R.string.snap_guides, () -> act.run(() -> host.press(R.id.snapGuidesSwitch), false));
        layers = row(in, R.id.fan_layers, FanIcon.LAYERS, R.string.fan_layers, () -> act.run(() -> host.press(R.id.btnLayers), true));
        layers.value.setId(R.id.fan_layers_n);
        pages = row(in, R.id.fan_pages, FanIcon.PAGE, R.string.fan_pages, () -> act.run(() -> host.press(R.id.btnPages), true));
        pages.value.setId(R.id.fan_pages_n);
        row(in, R.id.fan_clear, FanIcon.BIN, R.string.fan_clear, () -> act.run(() -> host.press(R.id.btnClearAll), false));
        row(in, R.id.fan_to_drawings, FanIcon.FOLDER, R.string.fan_drawings, showDrawings);
        LinearLayout two = across(in);
        webcam = put(two, FanButton.icon(c, R.id.fan_webcam_more, R.string.fan_webcam, FanIcon.WEBCAM), () -> act.run(() -> host.press(R.id.btnWebcamToggle), false));
        visualiser = put(two, FanButton.icon(c, R.id.fan_visualiser_more, R.string.fan_visualiser, FanIcon.VISUALISER), () -> act.run(() -> host.press(R.id.btnVisualiserToggle), false));

        // ---- Thickness
        width = new JoyDialogCard(c);
        in = inside(width, R.string.fan_width);
        LinearLayout dots = across(in);
        int[] wids = {R.id.fan_thin, R.id.fan_medium, R.id.fan_thick, R.id.fan_extra};
        int[] names = {R.string.fan_thin, R.string.fan_medium, R.string.fan_thick, R.string.fan_extra};
        for (int i = 0; i < 4; i++) {
            int which = WIDTHS[i];
            widths[i] = put(dots, FanButton.dot(c, wids[i], names[i], DOTS[i]), () -> act.run(() -> host.press(which), true));
        }
    }

    private void hide() { act.run(() -> host.press(R.id.btnToggleCanvasVisibility), false); }

    /** The other drawings are read from the phone only when their card opens. */
    void readRecent() {
        recent.removeAllViews();
        for (String s : host.recent(3)) row(recent, View.NO_ID, FanIcon.PAGE, s, () -> act.run(() -> host.open(s), true));
    }

    void refresh() {
        String on = c.getString(R.string.webcam_overlay_on), off = c.getString(R.string.webcam_overlay_off);
        name.setText(host.projectName());
        about.setText(host.projectAbout());
        boolean hidden = host.drawingsHidden();
        String word = c.getString(hidden ? R.string.fan_show : R.string.fan_hide);
        hideIdle.on(hidden);
        hideIdle.say(word);
        hide.words.setText(word);
        hide.root.setContentDescription(word);
        hide.on(hidden);
        layers.value.setText(host.layerText());
        pages.value.setText(host.pageText());
        layersIdle.say(c.getString(R.string.fan_layers) + ": " + host.layerText());
        pagesIdle.say(c.getString(R.string.fan_pages) + ": " + host.pageText());
        webcam.on(host.webcam());
        visualiser.on(host.visualiser());
        AnnotationView v = host.canvas();
        if (v == null) return;
        snap.value.setText(v.isSnapGuidesEnabled() ? on : off);
        int board = v.isBlackboardMode() ? 1 : v.isWhiteboardMode() ? 2 : 0;
        for (int i = 0; i < 3; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(px(22));
            g.setColor(i == board ? armed : ContextCompat.getColor(c, R.color.s_raised));
            boards[i].setBackground(g);
            boards[i].setTextColor(i == board ? black : ink);
        }
        int w = widthNow(v);
        for (int i = 0; i < 4; i++) widths[i].on(i == w);
    }

    static int widthNow(AnnotationView v) {
        float w = v.getState() == null ? 8f : v.getState().getCurrentStrokeWidth();
        return w <= 4f ? 0 : w <= 8f ? 1 : w <= 16f ? 2 : 3;
    }

    // ---- building

    private final class Row {
        final LinearLayout root = new LinearLayout(c);
        final TextView words = text(15, ink, true), value = text(13, dim, false);
        final View mark;
        private boolean on;

        Row(FanIcon icon) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            mark = new View(c) {
                @Override protected void onDraw(@NonNull Canvas k) {
                    float s = getWidth() / 24f;
                    p.setColor(on ? black : ink);
                    k.scale(s, s);
                    k.drawPath(icon.path(), p);
                }
            };
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setPadding(px(14), 0, px(14), 0);
            root.setBackground(pill(22));
            root.addView(mark, new LinearLayout.LayoutParams(px(20), px(20)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMarginStart(px(10));
            root.addView(words, lp);
            value.setTypeface(ResourcesCompat.getFont(c, R.font.joy_mono));
            root.addView(value);
        }

        void on(boolean v) {
            if (on == v) return;
            on = v;
            if (v) {
                GradientDrawable g = new GradientDrawable();
                g.setCornerRadius(px(22));
                g.setColor(armed);
                root.setBackground(g);
            } else {
                root.setBackground(pill(22));
            }
            words.setTextColor(v ? black : ink);
            mark.invalidate();
        }
    }

    private Row row(LinearLayout in, int id, FanIcon icon, int words, Runnable tap) { return row(in, id, icon, c.getString(words), tap); }

    private Row row(LinearLayout in, int id, FanIcon icon, String words, Runnable tap) {
        Row r = new Row(icon);
        r.root.setId(id);
        r.words.setText(words);
        r.root.setContentDescription(words);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(r.root, words);
        r.root.setOnClickListener(v -> tap.run());
        in.addView(r.root, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(44)));
        ((LinearLayout.LayoutParams) r.root.getLayoutParams()).topMargin = px(4);
        return r;
    }

    private LinearLayout inside(JoyDialogCard card, int title) {
        LinearLayout in = new LinearLayout(c);
        in.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(18, ink, true);
        t.setTypeface(KitButtons.display(c, 800));
        t.setText(title);
        in.addView(t, line(0));
        ScrollView s = new ScrollView(c);
        s.setVerticalScrollBarEnabled(false);
        s.addView(in);
        card.content().addView(s);
        card.setClickable(true);        // a miss between two rows does nothing
        return in;
    }

    private LinearLayout across(LinearLayout in) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        in.addView(l, line(6));
        return l;
    }

    private FanButton put(LinearLayout in, FanButton b, Runnable tap) {
        b.setOnClickListener(v -> tap.run());
        LinearLayout cell = new LinearLayout(c);
        cell.setGravity(Gravity.CENTER);
        cell.addView(b, new LinearLayout.LayoutParams(px(46), px(46)));
        in.addView(cell, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

    private LinearLayout.LayoutParams line(int top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = px(top);
        return lp;
    }

    private TextView text(int sp, int colour, boolean strong) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setTypeface(KitButtons.body(c, strong ? 600 : 400));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private StateListDrawable pill(int radius) {
        StateListDrawable s = new StateListDrawable();
        for (int i = 0; i < 2; i++) {
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(px(radius));
            g.setColor(ContextCompat.getColor(c, i == 0 ? R.color.s_pressed : R.color.s_raised) & 0x00FFFFFF | (i == 0 ? 0xFF000000 : 0xD0000000));
            s.addState(i == 0 ? new int[]{android.R.attr.state_pressed} : new int[0], g);
        }
        return s;
    }

    private int px(float dp) { return Math.round(dp * d); }

    List<View> all() {
        List<View> l = new ArrayList<>();
        l.add(drawings);
        l.add(more);
        l.add(width);
        return l;
    }
}
