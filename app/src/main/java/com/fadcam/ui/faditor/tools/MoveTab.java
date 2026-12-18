package com.fadcam.ui.faditor.tools;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.MovePlan;

/**
 * STU-8v: the merged Move tab's view (owner's picks 12-18, A3 B2 C5 D2 E4 F1 G3 H1 I2 J1 K5;
 * {@code tasks/design/STU-8v_move_tab_build_spec.md}). One strip that slides sideways when it does not fit, three
 * groups under tiny-caps headers, split by a thin divider:
 * <pre>
 *   LANE  [up, in front] [new lane above] [down, behind] [new lane below]  |
 *   TIME  [start here] [full length] [end here]                            |
 *   LINE UP  (To Title ›) [start] [centre] [end]
 * </pre>
 * Square icon-only buttons, 40dp, every one with a hover label. The icons are drawn in their own colours (green lanes,
 * ink arrow, the playhead's pink) and never tinted by the button. A button that cannot act at all is faint (D2);
 * Up on the top lane and Down on the bottom one are not offered. Everything it does goes through {@link Host}.
 */
public final class MoveTab {
    private MoveTab() {}

    /** What the tab asks and tells the editor. */
    public interface Host {
        /** Whether the object sits on a lane (the LANE group is left out when it does not). */
        boolean onLane();
        /** Whether Up (Down) is offered: not on the top (bottom) lane. */
        boolean offersStep(boolean up);
        /** A video or sound clip: its flags slide it, and their icons say so. */
        boolean slides();
        void hop(boolean up);
        void newLane(boolean above);
        /** Start here / End here at the playhead. */
        void edgeHere(boolean start);
        /** Hold Start here / End here: type a time. */
        void typeEdge(boolean start);
        void fullLength();
        /** The line-up target's name, or null when there is nothing else to line up with. */
        @Nullable String targetName();
        void nextTarget();
        void lineUp(@NonNull MovePlan.Edge edge);
    }

    /** The faint level of a button that cannot act (the swatches' and the old lane chips' level). */
    static final float FAINT = 0.4f;

    @NonNull
    public static View build(@NonNull Context ctx, @NonNull Host h) {
        final LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(ctx, 14), 0, dp(ctx, 14), dp(ctx, 10));

        final HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        final LinearLayout strip = new LinearLayout(ctx);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(strip);
        root.addView(scroll);

        // LANE (C5 + K5): hop up / new lane above / hop down / new lane below.
        final ImageView up, down;
        if (h.onLane()) {
            LinearLayout lane = group(ctx, strip, R.string.move_head_lane);
            up = button(ctx, lane, R.drawable.ic_move_hop_up, R.string.move_tip_hop_up, v -> h.hop(true), null);
            button(ctx, lane, R.drawable.ic_move_new_above, R.string.move_tip_new_above, v -> h.newLane(true), null);
            down = button(ctx, lane, R.drawable.ic_move_hop_down, R.string.move_tip_hop_down, v -> h.hop(false), null);
            button(ctx, lane, R.drawable.ic_move_new_below, R.string.move_tip_new_below, v -> h.newLane(false), null);
            divider(ctx, strip);
        } else {
            up = null;
            down = null;
        }

        // TIME (E4 + F1): the clip set slides, the rest stretch.
        final boolean slides = h.slides();
        LinearLayout time = group(ctx, strip, R.string.move_head_time);
        button(ctx, time, slides ? R.drawable.ic_move_slide_start : R.drawable.ic_move_start_here,
                slides ? R.string.move_tip_slide_start : R.string.move_tip_start,
                v -> h.edgeHere(true), v -> { h.typeEdge(true); return true; });
        button(ctx, time, R.drawable.ic_move_full_length,
                slides ? R.string.move_tip_footage : R.string.move_tip_full, v -> h.fullLength(), null);
        button(ctx, time, slides ? R.drawable.ic_move_slide_end : R.drawable.ic_move_end_here,
                slides ? R.string.move_tip_slide_end : R.string.move_tip_end,
                v -> h.edgeHere(false), v -> { h.typeEdge(false); return true; });
        divider(ctx, strip);

        // LINE UP (G3 + H1): the nearest object by name, tap to cycle; start / centre / end.
        LinearLayout line = group(ctx, strip, R.string.move_head_line_up);
        final TextView target = ObjectDrawer.Kit.chip(ctx, "");
        target.setMaxWidth(dp(ctx, 160));   // a long name ends in an ellipsis rather than pushing the buttons away
        ObjectDrawer.Kit.describe(target, ctx.getString(R.string.move_tip_target));
        ObjectDrawer.Kit.pressable(target);
        line.addView(target, ObjectDrawer.Kit.chipLp(ctx));
        final ImageView[] align = {
                button(ctx, line, R.drawable.ic_move_align_start, R.string.move_tip_align_start,
                        v -> h.lineUp(MovePlan.Edge.START), null),
                button(ctx, line, R.drawable.ic_move_align_centre, R.string.move_tip_align_centre,
                        v -> h.lineUp(MovePlan.Edge.CENTRE), null),
                button(ctx, line, R.drawable.ic_move_align_end, R.string.move_tip_align_end,
                        v -> h.lineUp(MovePlan.Edge.END), null)};

        // Re-read after every edit and playhead move; only what changed is touched, so a button is never swapped
        // out from under the finger between its down and its up.
        final Runnable refresh = () -> {
            if (up != null) show(up, h.offersStep(true));
            if (down != null) show(down, h.offersStep(false));
            final String name = h.targetName();
            final String words = name == null ? ctx.getString(R.string.move_no_target)
                    : ctx.getString(R.string.move_target, name);
            if (!words.contentEquals(target.getText())) target.setText(words);
            final float a = name == null ? FAINT : 1f;
            target.setAlpha(a);
            for (ImageView b : align) b.setAlpha(a);
        };
        target.setOnClickListener(v -> { h.nextTarget(); refresh.run(); });
        refresh.run();
        root.setTag(R.id.faditor_tag_row_refresh, refresh);
        return root;
    }

    private static void show(@NonNull View v, boolean on) {
        final int want = on ? View.VISIBLE : View.GONE;
        if (v.getVisibility() != want) v.setVisibility(want);
    }

    /** A header in tiny caps over a row of buttons (I2). */
    @NonNull
    private static LinearLayout group(@NonNull Context ctx, @NonNull LinearLayout strip, int head) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        TextView label = ObjectDrawer.Kit.sectionLabel(ctx, ctx.getString(head));
        label.setPadding(dp(ctx, 2), dp(ctx, 6), 0, 0);
        col.addView(label);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        col.addView(row);
        strip.addView(col);
        return row;
    }

    /** The thin divider between groups (options page {@code .sep}: 1 x 22dp, 6dp each side). */
    private static void divider(@NonNull Context ctx, @NonNull LinearLayout strip) {
        View sep = new View(ctx);
        sep.setBackgroundColor(ObjectDrawer.Kit.EDGE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, dp(ctx, 1)), dp(ctx, 22));
        lp.leftMargin = dp(ctx, 6);
        lp.rightMargin = dp(ctx, 6);
        lp.topMargin = dp(ctx, 14);   // centred on the buttons, below the header
        strip.addView(sep, lp);
    }

    /**
     * B2's square button: 40dp to the finger, a round square drawn 3dp in (the drawer's control fill and ring), the
     * 20dp icon in its own colours. No image tint: tinting would paint the green lanes and the pink playhead ink.
     */
    @NonNull
    private static ImageView button(@NonNull Context ctx, @NonNull LinearLayout row, int icon, int tip,
                                    @NonNull View.OnClickListener tap, @Nullable View.OnLongClickListener hold) {
        ImageView b = new ImageView(ctx);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.FIT_CENTER);
        b.setPadding(dp(ctx, 10), dp(ctx, 10), dp(ctx, 10), dp(ctx, 10));
        GradientDrawable face = new GradientDrawable();
        face.setColor(ObjectDrawer.Kit.CTL);
        face.setCornerRadius(dp(ctx, 12));
        face.setStroke(Math.max(1, dp(ctx, 1)), ObjectDrawer.Kit.RING);
        int in = dp(ctx, 3);
        ObjectDrawer.Kit.background(b, new InsetDrawable(face, in, in, in, in));
        ObjectDrawer.Kit.describe(b, ctx.getString(tip));
        ObjectDrawer.Kit.pressable(b);
        b.setOnClickListener(tap);
        if (hold != null) b.setOnLongClickListener(v -> {
            v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
            return hold.onLongClick(v);
        });
        row.addView(b, new LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40)));
        return b;
    }

    private static int dp(@NonNull Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
