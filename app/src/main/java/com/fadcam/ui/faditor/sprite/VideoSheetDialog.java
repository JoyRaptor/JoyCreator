package com.fadcam.ui.faditor.sprite;

import android.content.Context;
import android.net.Uri;
import android.util.TypedValue;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * P059: what a video clip asks on its way to becoming a sprite sheet: which part of it (a strip with an end to drag on
 * either side), how many frames along that part, which of them to leave out (each is shown, tap it), and whether to
 * knock out the backdrop. No typing, one thumb, in the Lab's own colours. What it shows is what the sheet is made of
 * ({@link VideoPick}).
 */
public final class VideoSheetDialog {
    public interface Done { void go(@NonNull VideoPick pick, boolean keyBackdrop); }
    /** Called when the person backs out, so the caller can close a sheet that has no picture. */
    public interface Cancelled { void cancelled(); }

    private static final int[] CHOICES = {8, 12, 16, 24};

    private VideoSheetDialog() {}

    /** Shows it; returns the dialog (a test reaches into it). */
    public static AlertDialog show(@NonNull Context ctx, @NonNull Uri video, @NonNull Done done, @NonNull Cancelled cancel) {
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

        final VideoPick pick = new VideoPick();
        final long[] length = {0};
        final int[] asked = {0};
        final VideoThumbs[] thumbs = {null};
        TextView count = new TextView(ctx);                          // "10 frames, 1.2 seconds"
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        count.setTextColor(SpriteTheme.DIM);
        LinearLayout taken = new LinearLayout(ctx);                   // the frames themselves
        taken.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView takenScroll = new HorizontalScrollView(ctx);
        takenScroll.setHorizontalScrollBarEnabled(false);
        takenScroll.addView(taken);

        final Runnable say = () -> {
            long part = (pick.toMs <= pick.fromMs ? length[0] : pick.toMs) - pick.fromMs;
            String seconds = String.format(java.util.Locale.getDefault(), "%.1f", part / 1000f);
            count.setText(ctx.getResources().getQuantityString(R.plurals.sprite_video_taken, pick.kept(), pick.kept(), seconds));
        };
        final Runnable refill = () -> {
            final int now = ++asked[0];
            taken.removeAllViews();
            long[] at = pick.all(length[0]);
            for (int i = 0; i < at.length; i++) {
                final int n = i;
                ImageView v = new ImageView(ctx);
                v.setScaleType(ImageView.ScaleType.CENTER_CROP);
                int line = dp(ctx, 2);
                v.setPadding(line, line, line, line);
                paintFrame(v, pick, n);
                v.setOnClickListener(x -> {
                    if (!pick.flip(n)) return;
                    paintFrame(v, pick, n);
                    say.run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 56), dp(ctx, 56));
                lp.rightMargin = dp(ctx, 6);
                taken.addView(v, lp);
                thumbs[0].read(at[i], dp(ctx, 56), now, () -> asked[0], v::setImageBitmap);
            }
            say.run();
        };
        final ClipPartView part = new ClipPartView(ctx, (from, to, last) -> {
            boolean moved = from != pick.fromMs || to != (pick.toMs <= pick.fromMs ? length[0] : pick.toMs);
            if (moved) {
                pick.take(from, to, pick.frames);
                asked[0]++;                                           // (the pictures still being read are of the old part)
                say.run();
            }
            if (last) refill.run();
        });
        SheetKit.label(part, ctx.getString(R.string.hover_sprite_video_part));
        LinearLayout.LayoutParams partLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        partLp.bottomMargin = dp(ctx, 12);
        root.addView(part, partLp);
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
            t.setOnClickListener(v -> {
                pick.take(pick.fromMs, pick.toMs, n);
                paint(chips, n);
                if (length[0] > 0) refill.run();
            });
            row.addView(t, lp);
        }
        paint(chips, pick.frames);
        root.addView(row);
        LinearLayout.LayoutParams takenLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(ctx, 56));
        takenLp.topMargin = dp(ctx, 12);
        root.addView(takenScroll, takenLp);
        LinearLayout.LayoutParams countLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        countLp.topMargin = dp(ctx, 6);
        root.addView(count, countLp);

        final com.google.android.material.checkbox.MaterialCheckBox key = SheetKit.tickBox(ctx);
        key.setText(R.string.sprite_video_key);
        key.setChecked(true);
        TooltipCompat.setTooltipText(key, ctx.getString(R.string.hover_sprite_video_key));
        LinearLayout.LayoutParams kLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        kLp.topMargin = dp(ctx, 14);
        root.addView(key, kLp);

        final int seen = Math.round(ctx.getResources().getDisplayMetrics().widthPixels / (float) ClipPartView.PICTURES);
        thumbs[0] = new VideoThumbs(ctx.getApplicationContext(), video, ms -> {
            if (ms <= 0) return;                                      // (it cannot be read: making the sheet says so)
            length[0] = ms;
            part.clip(ms);
            long[] at = VideoFramePlan.timesUs(ms, ClipPartView.PICTURES);
            for (int i = 0; i < at.length; i++) {
                final int n = i;
                thumbs[0].read(at[i], Math.max(seen, dp(ctx, 48)), 0, () -> 0, b -> part.picture(n, b));
            }
            refill.run();
        });
        ScrollView scroll = new ScrollView(ctx);                      // (a phone on its side is lower than this)
        scroll.addView(root);

        final boolean[] picked = {false};
        return StudioDialog.builder(ctx).kind(DialogKind.YES_NO)
                .setTitle(R.string.sprite_video_title)
                .setView(scroll)
                .setPositiveButton(R.string.btn_import, (d, w) -> { picked[0] = true; done.go(pick.copy(), key.isChecked()); })
                .setNegativeButton(R.string.btn_cancel, null)
                .setOnDismissListener(d -> {
                    thumbs[0].close();
                    if (!picked[0]) cancel.cancelled();
                })
                .show();
    }

    /** A frame that is in has a line round it; one left out is faded. */
    private static void paintFrame(ImageView v, VideoPick pick, int i) {
        boolean out = pick.isOut(i);
        v.setBackgroundColor(out ? SpriteTheme.CONTROL : SpriteTheme.SELECTED);
        v.setAlpha(out ? 0.3f : 1f);
        SheetKit.label(v, v.getContext().getString(out ? R.string.hover_sprite_video_put_in : R.string.hover_sprite_video_leave_out, i + 1));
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
