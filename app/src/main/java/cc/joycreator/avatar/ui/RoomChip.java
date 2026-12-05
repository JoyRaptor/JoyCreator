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
        SheetKit.press(t);
        paint(t, on);
        return t;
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

    /** A sideways row of chips that fades at its edge where more is off screen (as Studio's tab strip), not cut off mid-word. */
    public static android.widget.HorizontalScrollView fadeEdges(android.widget.HorizontalScrollView hs) {
        hs.setHorizontalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(true);
        hs.setFadingEdgeLength(SheetKit.dp(hs.getContext(), 24));
        return hs;
    }

    /** ON = solid cyan with the words cut out to the ground colour; at rest, Studio's raised grey. */
    public static void paint(TextView t, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(SheetKit.dp(t.getContext(), 16));
        g.setColor(on ? Studio.ARMED : Studio.RAISED);
        t.setBackground(g);
        t.setTextColor(on ? Studio.GROUND : Studio.LABEL);
    }
}
