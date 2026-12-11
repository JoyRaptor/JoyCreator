package com.fadcam.ui.faditor.doc;

import android.content.Context;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.vislab.room.LookStripPictures;
import com.fadcam.vislab.room.VisLabSession;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * DOC-1m: the Document tab's background row: "Page colour" (the look's own) first, then every VisLab look, each a chip
 * with a still of the look above its name (VisLab's own look-strip stills, one renderer for the whole row). The chip of
 * what shows now is lit. Picking calls {@code pick} with the look id (null = page colour); the host makes it one undo step.
 */
final class DocVisLookRow {

    private static final int STILL_W = 112, STILL_H = 64;   // px of the still (shown at 56 x 32 dp)

    private DocVisLookRow() {}

    /** Builds the row into {@code into}; returns the refresh that lights the chosen chip. Main thread. */
    @NonNull
    static Runnable build(@NonNull Context c, @NonNull LinearLayout into, @NonNull Supplier<String> current,
                          @NonNull Consumer<String> pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(c);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        scroll.addView(chips);
        into.addView(scroll);
        Runnable lit = () -> {
            String now = current.get();
            for (int i = 0; i < chips.getChildCount(); i++) {
                LinearLayout cell = (LinearLayout) chips.getChildAt(i);
                Object id = cell.getTag();
                boolean on = now == null ? id == null : now.equals(id);
                ObjectDrawer.Kit.setChipOn((TextView) cell.getChildAt(1), on);
            }
        };
        Runnable fill = () -> {
            chips.removeAllViews();
            add(c, chips, null, c.getString(R.string.doc_studio_vis_page), c.getString(R.string.doc_studio_vis_page_tip), null, pick);
            VisLabSession s = VisLabSession.get(c);
            List<String> ids = s.lookIds(), names = s.lookNames();
            for (int i = 0; i < ids.size() && i < names.size(); i++) {
                add(c, chips, ids.get(i), names.get(i), c.getString(R.string.doc_studio_vis_look_tip, names.get(i)),
                        s.lookJson(ids.get(i)), pick);
            }
            lit.run();
        };
        fill.run();
        VisLabSession s = VisLabSession.get(c);
        if (!s.isLoaded()) s.whenLoaded(() -> {   // the person's own looks join the row once read
            if (chips.isAttachedToWindow() || chips.getChildCount() > 0) fill.run();
        });
        return lit;
    }

    private static void add(@NonNull Context c, @NonNull LinearLayout chips, @Nullable String id, @NonNull String name,
                            @NonNull String hover, @Nullable String json, @NonNull Consumer<String> pick) {
        LinearLayout cell = new LinearLayout(c);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setTag(id);
        ImageView still = new ImageView(c);
        still.setScaleType(ImageView.ScaleType.CENTER_CROP);
        still.setBackgroundColor(0xFF101114);
        float d = c.getResources().getDisplayMetrics().density;
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(Math.round(56 * d), Math.round(32 * d));
        slp.bottomMargin = Math.round(3 * d);
        cell.addView(still, slp);
        if (json != null) LookStripPictures.show(c, json, still, STILL_W, STILL_H);
        TextView chip = ObjectDrawer.Kit.chip(c, name);
        cell.addView(chip);
        ObjectDrawer.Kit.describe(cell, hover);
        cell.setOnClickListener(x -> pick.accept(id));
        chip.setOnClickListener(x -> pick.accept(id));
        chips.addView(cell, ObjectDrawer.Kit.chipLp(c));
    }
}
