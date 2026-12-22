package com.fadcam.ui.faditor.doc;

import android.content.Context;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.vislab.room.LookStripPictures;
import com.fadcam.vislab.room.VisLabSession;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * DOC-1m: the Document tab's Background look row: "None" first, then every VisLab look as a picture chip (a still of the
 * look, VisLab's own look-strip stills: one renderer for the whole row, cached), its name along the bottom. The chip of
 * what shows now has the cyan ring, as the Heading look row's does. Picking calls {@code pick} with the look id (null =
 * none); the host makes it one undo step.
 */
public final class DocVisLookRow {

    private static final int STILL_W = 232, STILL_H = 134;   // px of a still (a chip is 116 x 67 dp)
    private static final int CONTROL = 0xFF1F1F26;

    private DocVisLookRow() {}

    /** Builds the row into {@code into}; returns the refresh that rings the chosen chip. Main thread. */
    @NonNull
    static Runnable build(@NonNull Context c, @NonNull LinearLayout into, @NonNull Supplier<String> current,
                          @NonNull Consumer<String> pick) {
        return build(c, into, c.getString(R.string.doc_studio_vis_page_tip), current, pick);
    }

    /** As above with the "None" chip's own hover words (the player's quick edits use this row too). */
    @NonNull
    public static Runnable build(@NonNull Context c, @NonNull LinearLayout into, @NonNull String noneTip,
                                 @NonNull Supplier<String> current, @NonNull Consumer<String> pick) {
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chips = new LinearLayout(c);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        int p = dp(c, 8);
        chips.setPadding(p, p, p, p);
        scroll.addView(chips);
        into.addView(scroll);
        Runnable lit = () -> {
            String now = current.get();
            for (int i = 0; i < chips.getChildCount(); i++) {
                View cell = chips.getChildAt(i);
                Object id = cell.getTag();
                ring(c, cell, now == null ? id == null : now.equals(id));
            }
        };
        Runnable fill = () -> {
            chips.removeAllViews();
            add(c, chips, null, c.getString(R.string.doc_studio_vis_page), noneTip, null, pick);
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
        if (!s.isLoaded()) s.whenLoaded(fill);   // the person's own looks join the row once read
        return lit;
    }

    private static void add(@NonNull Context c, @NonNull LinearLayout chips, @Nullable String id, @NonNull String name,
                            @NonNull String hover, @Nullable String json, @NonNull Consumer<String> pick) {
        FrameLayout cell = new FrameLayout(c);
        cell.setTag(id);
        int r = dp(c, 2);
        cell.setPadding(r, r, r, r);
        ImageView still = new ImageView(c);
        still.setScaleType(ImageView.ScaleType.CENTER_CROP);
        still.setBackgroundColor(CONTROL);
        still.setClipToOutline(true);
        still.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(c, 6));
            }
        });
        cell.addView(still, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (json != null) LookStripPictures.show(c, json, still, STILL_W, STILL_H);
        TextView word = new TextView(c);
        word.setText(name);
        word.setTextColor(0xFFE4E4E7);
        word.setTextSize(11.5f);
        word.setSingleLine(true);
        word.setEllipsize(android.text.TextUtils.TruncateAt.END);
        word.setShadowLayer(4f, 0f, 1f, 0xCC000000);   // readable on any still
        int pad = dp(c, 6);
        word.setPadding(pad, 0, pad, dp(c, 4));
        word.setGravity(json == null ? Gravity.CENTER : Gravity.BOTTOM | Gravity.START);
        cell.addView(word, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ObjectDrawer.Kit.describe(cell, hover);
        cell.setOnClickListener(x -> pick.accept(id));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(c, 116), dp(c, 67));
        lp.setMarginEnd(dp(c, 6));
        chips.addView(cell, lp);
    }

    /** The chosen chip: a cyan ring (the house ON colour), as the TextLab look chips. */
    private static void ring(@NonNull Context c, @NonNull View cell, boolean on) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(c, 8));
        bg.setColor(on ? Studio.ARMED : 0x00000000);
        cell.setBackground(bg);
        cell.setSelected(on);
    }

    private static int dp(@NonNull Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
