package com.fadcam.ui.faditor;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.List;

/**
 * A small list hanging off the control that opened it, in the Studio's sheet look: where a stock Android pop-up menu
 * used to be. The choice in use is lit; headings group choices, so there is no second menu behind the first.
 */
public final class StudioPopup {

    private static final class Item {
        CharSequence label;
        boolean heading, on, enabled;
        Runnable run;
    }

    private final List<Item> items = new ArrayList<>();

    @NonNull
    public StudioPopup heading(@NonNull CharSequence label) {
        Item i = new Item();
        i.label = label;
        i.heading = true;
        items.add(i);
        return this;
    }

    @NonNull
    public StudioPopup add(@NonNull CharSequence label, boolean on, boolean enabled, @NonNull Runnable run) {
        Item i = new Item();
        i.label = label;
        i.on = on;
        i.enabled = enabled;
        i.run = run;
        items.add(i);
        return this;
    }

    public void show(@NonNull View anchor) {
        Context c = anchor.getContext();
        final PopupWindow pop = new PopupWindow(c);
        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, SheetKit.dp(c, 6), 0, SheetKit.dp(c, 6));
        for (Item i : items) {
            if (i.heading) {
                list.addView(SheetKit.sectionLabel(c, i.label, 0));
                continue;
            }
            SheetKit.Row row = SheetKit.row(c, null, i.label, i.on, SheetKit.Trail.CHECK, v -> {
                pop.dismiss();
                i.run.run();
            });
            row.view.setEnabled(i.enabled);
            row.view.setAlpha(i.enabled ? 1f : 0.45f);
            list.addView(row.view);
        }
        ScrollView scroll = new ScrollView(c);
        scroll.addView(list);

        GradientDrawable face = new GradientDrawable();
        face.setColor(Studio.PANEL);
        face.setStroke(SheetKit.dp(c, 1), Studio.LINE);
        face.setCornerRadius(SheetKit.dp(c, 14));
        scroll.setBackground(face);
        scroll.setClipToOutline(true);

        int width = Math.min(SheetKit.dp(c, 280), c.getResources().getDisplayMetrics().widthPixels - SheetKit.dp(c, 24));
        list.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        pop.setContentView(scroll);
        pop.setBackgroundDrawable(new ColorDrawable(0));
        pop.setWidth(width);
        pop.setFocusable(true);
        pop.setOutsideTouchable(true);
        pop.setElevation(SheetKit.dp(c, 12));
        // Placed by hand, below the control or else above it: left to hang itself (showAsDropDown) the list never appeared
        // for a control at the very bottom of the immersive editor (the sprite track's More, 12-23).
        int[] at = new int[2];
        anchor.getLocationInWindow(at);
        View window = anchor.getRootView();
        int gap = SheetKit.dp(c, 8);
        int below = window.getHeight() - (at[1] + anchor.getHeight()) - gap, above = at[1] - gap;
        boolean down = below >= list.getMeasuredHeight() || below >= above;
        int height = Math.min(list.getMeasuredHeight(), down ? below : above);
        int x = Math.max(gap, Math.min(at[0], window.getWidth() - width - gap));
        pop.setHeight(height);
        pop.showAtLocation(anchor, Gravity.NO_GRAVITY, x, down ? at[1] + anchor.getHeight() : at[1] - height);
    }
}
