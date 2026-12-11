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
 * The pilot's labelled one-of-a-few choice (al-ui.js {@code .sl} with a {@code .seg}): the label in the card's label column, then
 * a raised round track holding the choices, the chosen one solid cyan with its words and icon cut out. The label lines up with
 * the slider labels of the same card ({@link CardColumns#evenLabels} reads it, the track is tagged {@link #TRACK}).
 */
final class RoomSeg {
    private RoomSeg() {
    }

    /** The tag on the track, so the card's label column finds this row. */
    static final Object TRACK = new Object();

    /** One choice: its value, its words, its hover label, its icon ({@code 0} = none). */
    static final class Option {
        final String value, text, hover;
        final int icon;

        Option(String value, String text, String hover, int icon) {
            this.value = value;
            this.text = text;
            this.hover = hover;
            this.icon = icon;
        }
    }

    static View make(Context c, String label, Option[] options, String current, java.util.function.Consumer<String> set) {
        float dp = c.getResources().getDisplayMetrics().density;
        LinearLayout box = new LinearLayout(c);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setMinimumHeight(Math.round(RoomLook.SLIDER_MIN_H_DP * dp));
        TextView l = MotionSections.text(c, label, RoomLook.SLIDER_LABEL_SP, Studio.INK_DIM);
        l.setSingleLine(true);
        int labelW = Math.max(Math.round(RoomLook.SLIDER_LABEL_DP * dp), Math.min(Math.round(150 * dp), (int) Math.ceil(l.getPaint().measureText(label)) + Math.round(4 * dp)));
        box.addView(l, new LinearLayout.LayoutParams(labelW, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout track = new LinearLayout(c);
        track.setTag(TRACK);
        int in = Math.round(2 * dp);
        track.setPadding(in, in, in, in);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Studio.RAISED);
        bg.setCornerRadius(999 * dp);
        track.setBackground(bg);
        for (Option o : options) {
            boolean on = o.value.equals(current);
            TextView t = new TextView(c);
            t.setText(o.text);
            t.setTextSize(RoomLook.CHIP_SP);
            RoomType.control(t);
            t.setSingleLine(true);
            t.setGravity(Gravity.CENTER);
            int padX = Math.round(12 * dp);
            t.setPadding(padX, 0, padX, 0);
            RoomChip.icon(t, o.icon);
            t.setSelected(on);                                                    // (the icon's colours follow it)
            t.setTextColor(on ? Studio.GROUND : Studio.LABEL);
            if (on) {
                GradientDrawable pill = new GradientDrawable();
                pill.setColor(Studio.ARMED);
                pill.setCornerRadius(999 * dp);
                t.setBackground(pill);
            }
            TooltipCompat.setTooltipText(t, o.hover);
            t.setContentDescription(o.hover);
            t.setOnClickListener(v -> {
                if (!on) set.accept(o.value);                                     // (choosing the chosen one is no step)
            });
            SheetKit.press(t);
            track.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Math.round(RoomLook.CHIP_H_DP * dp)));   // Studio's chip height, 32 (look ruling 12-11: was 30)
        }
        box.addView(track, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(new View(c), new LinearLayout.LayoutParams(0, 1, 1f));
        return box;
    }
}
