package com.fadcam.ui.faditor.tools;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.joyfolder.JoyFolder;
import com.fadcam.joyfolder.PaletteFile;
import com.fadcam.joyfolder.android.JoyFolderHome;
import com.fadcam.ui.faditor.Studio;

import java.util.Collections;
import java.util.List;

/**
 * P036 / PACK-b: the colour picker's palette row. One palette at a time: its name on a pill (tap for the next
 * palette), then its colours. The palettes are the person's own ({@code Supplies/Palettes/}) and those of installed
 * Joy packs ({@link PaletteFile#load}), read off the screen thread; the row stays hidden when there are none, so a
 * picker with no palettes looks exactly as it did.
 */
final class PaletteRow {

    interface OnColour { void pick(@ColorInt int argb); }

    /** Which palette was showing last, so the next picker opens on it. */
    private static String lastShown;

    private PaletteRow() {}

    @NonNull
    static View make(@NonNull Context ctx, float d, int swatchDp, int gapDp, @NonNull OnColour onColour) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Math.round(4 * d), 0, Math.round(1 * d));
        row.setVisibility(View.GONE);

        TextView name = new TextView(ctx);
        name.setTextColor(Studio.LABEL);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setMaxWidth(Math.round(84 * d));
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setPadding(Math.round(8 * d), 0, Math.round(8 * d), 0);
        GradientDrawable pill = new GradientDrawable();
        pill.setCornerRadius(swatchDp * d / 2f);
        pill.setColor(Studio.RAISED);
        name.setBackground(pill);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, Math.round(swatchDp * d));
        nlp.rightMargin = Math.round(6 * d);
        row.addView(name, nlp);

        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout colours = new LinearLayout(ctx);
        colours.setOrientation(LinearLayout.HORIZONTAL);
        colours.setGravity(Gravity.CENTER_VERTICAL);
        scroll.addView(colours);
        row.addView(scroll, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        Context app = ctx.getApplicationContext();
        JoyFolderHome.io().execute(() -> {
            List<PaletteFile> found;
            try {
                JoyFolder jf = JoyFolderHome.open(app);
                found = jf == null ? Collections.emptyList() : PaletteFile.load(jf.fs, jf.roles);
            } catch (RuntimeException e) {
                found = Collections.emptyList();
            }
            final List<PaletteFile> palettes = found;
            new Handler(Looper.getMainLooper()).post(() -> {
                if (palettes.isEmpty()) return;
                final int[] at = {0};
                for (int i = 0; i < palettes.size(); i++) if (palettes.get(i).rel.equals(lastShown)) at[0] = i;
                Runnable show = new Runnable() {
                    @Override public void run() {
                        PaletteFile p = palettes.get(at[0]);
                        lastShown = p.rel;
                        name.setText(p.name);
                        String said = p.pack == null ? "Palette " + p.name : "Palette " + p.name + ", from " + p.pack;
                        name.setContentDescription(palettes.size() > 1 ? said + ". Tap for the next palette" : said);
                        TooltipCompat.setTooltipText(name, name.getContentDescription());
                        colours.removeAllViews();
                        for (int c : p.colours) colours.addView(swatch(ctx, d, swatchDp, gapDp, c, () -> onColour.pick(c)));
                        scroll.scrollTo(0, 0);
                    }
                };
                name.setOnClickListener(v -> {
                    if (palettes.size() < 2) return;
                    at[0] = (at[0] + 1) % palettes.size();
                    show.run();
                });
                show.run();
                row.setVisibility(View.VISIBLE);
            });
        });
        return row;
    }

    @NonNull
    private static View swatch(@NonNull Context ctx, float d, int sizeDp, int gapDp, @ColorInt int color,
                               @NonNull Runnable onTap) {
        View v = new View(ctx);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(color);
        bg.setStroke(Math.round(1 * d), Studio.alpha(Studio.INK, 0x55));
        v.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.round(sizeDp * d), Math.round(sizeDp * d));
        lp.rightMargin = Math.round(gapDp * d);
        v.setLayoutParams(lp);
        String hex = String.format("#%06X", color & 0xFFFFFF);
        v.setContentDescription("Colour " + hex);
        TooltipCompat.setTooltipText(v, hex);
        v.setOnClickListener(x -> onTap.run());
        return v;
    }
}
