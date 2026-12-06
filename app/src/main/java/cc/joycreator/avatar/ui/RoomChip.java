package cc.joycreator.avatar.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/**
 * The room's chip, the same on every card (AVA look, 11-28: six copies had drifted apart): Studio's sheet chip in size, padding,
 * words and press feedback ({@link SheetKit#chip}), and the owner's ON (solid cyan, the words cut out to the ground colour),
 * not Studio's faint wash. A pill: 32 dp tall, 16 dp corners.
 */
public final class RoomChip {
    private RoomChip() {
    }

    /** A chip with its hover label; {@code tap} may be null (a chip that only shows). */
    public static TextView make(Context c, String text, boolean on, String hover, View.OnClickListener tap) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(RoomLook.CHIP_SP);
        RoomType.control(t);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        int padX = SheetKit.dp(c, RoomLook.CHIP_PAD_DP);
        t.setPadding(padX, 0, padX, 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, SheetKit.dp(c, RoomLook.CHIP_H_DP));
        lp.rightMargin = SheetKit.dp(c, 6);
        t.setLayoutParams(lp);
        if (tap != null) t.setOnClickListener(tap);
        TooltipCompat.setTooltipText(t, hover);
        t.setContentDescription(hover);
        press(t);
        paint(t, on);
        return t;
    }

    /** The pilot's pressed button ({@code #bjoy:active}, {@code #bexport:active}: scale .94) over its .12 s transition. */
    public static final float PRESS_SCALE = 0.94f;
    public static final int PRESS_MS = 120;

    /**
     * Press feedback the finger sees (checklist 15). SheetKit.press scaled to .97 on the pressed state, which a scrolling panel
     * (Perform's column, the card column) only sets after its tap delay: a quick tap ended before the chip moved. Here the chip
     * eases to .94 the moment the finger lands and back when it lifts or the panel takes the touch to scroll; the click itself is
     * left to the chip (the listener never consumes).
     */
    static void press(View v) {
        v.setStateListAnimator(null);
        v.setOnTouchListener((x, e) -> {
            if (!x.isClickable()) return false;
            switch (e.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    scale(x, PRESS_SCALE);
                    break;
                case android.view.MotionEvent.ACTION_UP:
                case android.view.MotionEvent.ACTION_CANCEL:
                    scale(x, 1f);
                    break;
                default:
                    break;
            }
            return false;
        });
    }

    private static void scale(View v, float s) {
        v.animate().scaleX(s).scaleY(s).setDuration(PRESS_MS).setInterpolator(new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f)).start();
    }

    /**
     * A part's tiny picture at the chip's start (the owner's rule: a preview beside every part wherever parts are listed or
     * picked): 20 dp high inside the 32 dp pill, 6 dp to the words, the pill's start padding brought in so the picture sits
     * as round as the pill. Nothing changes when there is no picture.
     */
    public static TextView picture(TextView chip, android.graphics.Bitmap b) {
        if (b == null || b.getWidth() < 1 || b.getHeight() < 1) return chip;
        Context c = chip.getContext();
        int h = SheetKit.dp(c, 20);
        int w = Math.max(1, Math.min(SheetKit.dp(c, 28), Math.round(h * b.getWidth() / (float) b.getHeight())));
        android.graphics.drawable.BitmapDrawable d = new android.graphics.drawable.BitmapDrawable(c.getResources(), b);
        d.setBounds(0, 0, w, h);
        chip.setCompoundDrawablesRelative(d, null, null, null);
        chip.setCompoundDrawablePadding(SheetKit.dp(c, 6));
        chip.setPaddingRelative(SheetKit.dp(c, 6), 0, chip.getPaddingEnd(), 0);
        return chip;
    }

    /** The pilot's chip icon size (.chip svg.ic: 15 px) and its gap to the words (.chip: gap 6 px). */
    public static final int ICON_DP = 15;
    public static final int ICON_GAP_DP = 6;

    /**
     * The pilot's small line icon at the chip's start (audit item 16): one of the {@code R.drawable.av_ic_*} pictures made
     * from the pilot's own icon set by {@code tools/avatar_icons_to_drawables.mjs}. Grey lines take the chip's words colour
     * and the marked part live pink; when the chip is ON both cut out to the ground colour, as its words do
     * ({@link #paint} sets the chip's selected state, which the icon's colours follow). {@code 0} leaves the chip as it was.
     */
    public static TextView icon(TextView chip, @androidx.annotation.DrawableRes int id) {
        if (id == 0) return chip;
        Context c = chip.getContext();
        android.graphics.drawable.Drawable d = androidx.appcompat.content.res.AppCompatResources.getDrawable(c, id);
        if (d == null) return chip;
        d = d.mutate();
        int s = SheetKit.dp(c, ICON_DP);
        d.setBounds(0, 0, s, s);
        chip.setCompoundDrawablesRelative(d, null, null, null);
        chip.setCompoundDrawablePadding(SheetKit.dp(c, ICON_GAP_DP));
        return chip;
    }

    /** {@link #make} with the pilot's icon at its start ({@code iconId} 0 = none). */
    public static TextView make(Context c, String text, boolean on, String hover, View.OnClickListener tap, @androidx.annotation.DrawableRes int iconId) {
        return icon(make(c, text, on, hover, tap), iconId);
    }

    /** A sideways row of chips that fades at its edge where more is off screen (as Studio's tab strip), not cut off mid-word. */
    public static android.widget.HorizontalScrollView fadeEdges(android.widget.HorizontalScrollView hs) {
        hs.setHorizontalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(true);
        hs.setFadingEdgeLength(SheetKit.dp(hs.getContext(), 24));
        return hs;
    }

    /**
     * The pilot's .chip.go (a chip that does something with a result: Try this drawing): Studio's green gradient with dark words,
     * and its icon cut out to the ground colour as on every filled chip.
     */
    public static TextView go(TextView t) {
        t.setSelected(true);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{Studio.GO, Studio.GO_END});
        g.setCornerRadius(SheetKit.dp(t.getContext(), 16));
        t.setBackground(g);
        t.setTextColor(Studio.ON_GO);
        return t;
    }

    /** ON = solid cyan with the words cut out to the ground colour; at rest, Studio's raised grey. */
    public static void paint(TextView t, boolean on) {
        t.setSelected(on);                                                                      // (an icon's colours follow it: av_ic_ink, av_ic_mark)
        RoomAnim.pill(t, SheetKit.dp(t.getContext(), 16), on ? Studio.ARMED : Studio.RAISED, on ? Studio.GROUND : Studio.LABEL);   // a repaint eases .15 s (the pilot's chips)
    }
}
