package com.fadcam.ui.theme;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.StudioMode;

/**
 * P100: Settings > Appearance, just under Theme. The owner's three-way switch, a moon, a sun and a phone with no words (each has a
 * hover label), and under it the light ground: Paper white (the default) or Warm off-white, shown while light or phone is chosen.
 * The chosen icon is solid cyan with the glyph cut out (the house ON state). A change is kept at once and the app asks to restart,
 * because the colours are chosen at start; Later keeps the choice for the next start.
 */
public final class LightModeRow {

    private LightModeRow() {}

    @NonNull
    public static View build(@NonNull Activity a) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = SheetKit.dp(a, 16);
        box.setPadding(pad, SheetKit.dp(a, 6), pad, SheetKit.dp(a, 6));
        fill(a, box);
        return box;
    }

    private static void fill(@NonNull Activity a, @NonNull LinearLayout box) {
        box.removeAllViews();
        String mode = LightModeStore.mode(a), ground = LightModeStore.ground(a);

        LinearLayout modes = new LinearLayout(a);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        modes.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = new TextView(a);
        name.setText(R.string.light_mode_row);
        name.setTextSize(14);
        name.setTextColor(Studio.INK);
        modes.addView(name, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        modes.addView(choice(a, box, "dark_mode", R.string.light_mode_dark, StudioMode.DARK.equals(mode), StudioMode.DARK, ground));
        modes.addView(choice(a, box, "light_mode", R.string.light_mode_light, StudioMode.LIGHT.equals(mode), StudioMode.LIGHT, ground));
        modes.addView(choice(a, box, "smartphone", R.string.light_mode_phone, StudioMode.PHONE.equals(mode), StudioMode.PHONE, ground));
        box.addView(modes);

        if (!StudioMode.DARK.equals(mode)) {                                  // the white only matters when light can show
            LinearLayout grounds = new LinearLayout(a);
            grounds.setOrientation(LinearLayout.HORIZONTAL);
            grounds.setGravity(Gravity.CENTER_VERTICAL);
            grounds.setPadding(0, SheetKit.dp(a, 8), 0, 0);
            TextView g = new TextView(a);
            g.setText(R.string.light_mode_ground);
            g.setTextSize(13);
            g.setTextColor(Studio.INK_DIM);
            grounds.addView(g, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            grounds.addView(groundChip(a, box, R.string.light_mode_paper, 0xFFFFFFFF, !StudioMode.WARM.equals(ground), mode, StudioMode.PAPER));
            grounds.addView(groundChip(a, box, R.string.light_mode_warm, 0xFFF7F6F2, StudioMode.WARM.equals(ground), mode, StudioMode.WARM));
            box.addView(grounds);
        }
    }

    @NonNull
    private static View choice(@NonNull Activity a, @NonNull LinearLayout box, @NonNull String glyph, int label, boolean on,
                               @NonNull String mode, @NonNull String ground) {
        TextView b = SheetKit.iconButton(a, glyph, on ? Studio.ON_GO : Studio.INK_DIM, a.getString(label));   // near-black on cyan reads as the glyph cut out, in both modes
        if (on) {
            GradientDrawable fill = new GradientDrawable();
            fill.setColor(Studio.ARMED);
            fill.setCornerRadius(SheetKit.dp(a, 10));
            b.setBackground(fill);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(SheetKit.dp(a, 44), SheetKit.dp(a, 40));
        lp.setMarginStart(SheetKit.dp(a, 4));
        b.setLayoutParams(lp);
        b.setSelected(on);
        b.setOnClickListener(v -> { if (!on) pick(a, box, mode, ground); });
        return b;
    }

    @NonNull
    private static View groundChip(@NonNull Activity a, @NonNull LinearLayout box, int label, int swatch, boolean on,
                                   @NonNull String mode, @NonNull String ground) {
        TextView t = new TextView(a);
        t.setText(label);
        t.setTextSize(12.5f);
        t.setGravity(Gravity.CENTER);
        int h = SheetKit.dp(a, 8);
        t.setPadding(h + SheetKit.dp(a, 4), h - 2, h + SheetKit.dp(a, 4), h - 2);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(SheetKit.dp(a, 10));
        bg.setColor(on ? Studio.ARMED : swatch);                            // each chip wears its own white; chosen is cyan
        if (!on) bg.setStroke(SheetKit.dp(a, 1), Studio.LINE);
        t.setBackground(bg);
        t.setTextColor(on ? Studio.ON_GO : 0xFF18181B);                      // dark ink on a white swatch in either mode
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(SheetKit.dp(a, 6));
        t.setLayoutParams(lp);
        t.setSelected(on);
        com.fadcam.vislab.room.Ui.label(t, a.getString(label));
        t.setOnClickListener(v -> { if (!on) pick(a, box, mode, ground); });
        return t;
    }

    private static void pick(@NonNull Activity a, @NonNull LinearLayout box, @NonNull String mode, @NonNull String ground) {
        LightModeStore.save(a, mode, ground);
        fill(a, box);
        if (!LightModeStore.differsFromShowing(a)) return;                   // e.g. Phone chosen while the phone matches: nothing to redraw
        StudioDialog.builder(a)
                .setTitle(R.string.light_mode_restart_title)
                .setMessage(R.string.light_mode_restart_body)
                .setPositiveButton(R.string.light_mode_restart_now, (d, w) -> LightModeStore.restart(a))
                .setNegativeButton(R.string.light_mode_restart_later, null)
                .show();
    }
}
