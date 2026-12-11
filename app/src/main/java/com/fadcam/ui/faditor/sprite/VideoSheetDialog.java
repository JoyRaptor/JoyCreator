package com.fadcam.ui.faditor.sprite;

import android.content.Context;
import android.util.TypedValue;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * P059: the one question a video clip asks on its way to becoming a sprite sheet: how many frames, and whether to
 * knock out the backdrop. Frame-count chips (no typing, one thumb) and a tick box, in the Lab's own colours.
 */
public final class VideoSheetDialog {
    public interface Done { void go(int frames, boolean keyBackdrop); }
    /** Called when the person backs out, so the caller can close a sheet that has no picture. */
    public interface Cancelled { void cancelled(); }

    private static final int[] CHOICES = {8, 12, 16, 24};

    private VideoSheetDialog() {}

    public static void show(@NonNull Context ctx, @NonNull Done done, @NonNull Cancelled cancel) {
        int pad = dp(ctx, 20);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, dp(ctx, 8), pad, 0);

        TextView hint = new TextView(ctx);
        hint.setText(R.string.sprite_video_hint);
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        hint.setTextColor(SpriteTheme.DIM);
        hint.setPadding(0, 0, 0, dp(ctx, 12));
        root.addView(hint);

        final int[] frames = {12};
        final TextView[] chips = new TextView[CHOICES.length];
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < CHOICES.length; i++) {
            final int n = CHOICES[i];
            TextView t = new TextView(ctx);
            t.setText(ctx.getString(R.string.sprite_video_frames_chip, n));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
            t.setGravity(android.view.Gravity.CENTER);
            t.setPadding(dp(ctx, 8), dp(ctx, 10), dp(ctx, 8), dp(ctx, 10));
            TooltipCompat.setTooltipText(t, ctx.getString(R.string.hover_sprite_video_frames, n));
            t.setContentDescription(ctx.getString(R.string.hover_sprite_video_frames, n));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = dp(ctx, 6);
            chips[i] = t;
            t.setOnClickListener(v -> { frames[0] = n; paint(chips, frames[0]); });
            row.addView(t, lp);
        }
        paint(chips, frames[0]);
        root.addView(row);

        final com.google.android.material.checkbox.MaterialCheckBox key = SheetKit.tickBox(ctx);
        key.setText(R.string.sprite_video_key);
        key.setChecked(true);
        TooltipCompat.setTooltipText(key, ctx.getString(R.string.hover_sprite_video_key));
        LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kLp.topMargin = dp(ctx, 14);
        root.addView(key, kLp);

        final boolean[] picked = {false};
        StudioDialog.builder(ctx).kind(DialogKind.YES_NO)
                .setTitle(R.string.sprite_video_title)
                .setView(root)
                .setPositiveButton(R.string.btn_import, (d, w) -> { picked[0] = true; done.go(frames[0], key.isChecked()); })
                .setNegativeButton(R.string.btn_cancel, null)
                .setOnDismissListener(d -> { if (!picked[0]) cancel.cancelled(); })
                .show();
    }

    private static void paint(TextView[] chips, int selected) {
        for (int i = 0; i < chips.length; i++) {
            boolean on = CHOICES[i] == selected;
            chips[i].setBackgroundColor(on ? SpriteTheme.LIVE : SpriteTheme.CONTROL);
            chips[i].setTextColor(on ? SpriteTheme.BG : SpriteTheme.INK);
        }
    }

    private static int dp(@NonNull Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
