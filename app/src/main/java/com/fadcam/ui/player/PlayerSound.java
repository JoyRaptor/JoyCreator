package com.fadcam.ui.player;

import android.content.res.ColorStateList;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

/**
 * LIB-v3 (owner 12-17: a sound opens "directly in our player"): a sound has no picture, so the black where one would be
 * gets a large faint sound-wave mark; the wave seek bar, play and Joybot are the same as for a video.
 */
final class PlayerSound {
    private PlayerSound() {}

    static void dress(@NonNull PlayerActivity a) {
        FrameLayout root = a.findViewById(R.id.player_root);
        ImageView mark = new ImageView(a);
        mark.setImageResource(R.drawable.ic_waveform_bars);
        mark.setImageTintList(ColorStateList.valueOf(Studio.INK_FAINT));
        mark.setImportantForAccessibility(ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int side = Math.round(140 * a.getResources().getDisplayMetrics().density);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(side, side, Gravity.CENTER);
        mark.setTranslationY(-1.6f * side);   // well above the play button, never behind it
        root.addView(mark, 1, lp);   // above the (empty) picture, under the touch layer and the controls
    }
}
