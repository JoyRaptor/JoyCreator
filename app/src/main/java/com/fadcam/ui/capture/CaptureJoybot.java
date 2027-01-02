package com.fadcam.ui.capture;

import android.content.Context;
import android.content.Intent;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.fadcam.R;

/**
 * BOT2-d: Joybot's orb at the right end of Capture's top bar (after the Camera | Screen | Audio toggle). It opens his
 * chat as from the lobby (how to record, the teleprompter, make something), beside the camera on a wide window. The
 * sleeping Joybot on the preview keeps his own tap. The rebuilt Capture (REB-CAM, {@link CaptureFragment}) replaced
 * the screen the first orb was on ({@code HomeFragment.addJoybotButton}), so it was never seen; this is the same orb.
 */
final class CaptureJoybot {


    private CaptureJoybot() { }

    /** Adds the orb to {@code top} once. */
    static void add(@NonNull Fragment f, @NonNull LinearLayout top) {
        if (top.findViewWithTag(com.fadcam.ui.lobby.arrival.JoybotOpen.BUTTON_TAG) != null) return;
        Context c = top.getContext();
        float d = c.getResources().getDisplayMetrics().density;
        ImageView joy = new ImageView(c);
        joy.setImageResource(R.drawable.joybot_neutral);
        joy.setImageTintList(android.content.res.ColorStateList.valueOf(com.fadcam.ui.faditor.Studio.INK));
        joy.setScaleType(ImageView.ScaleType.FIT_CENTER);
        int p = Math.round(2 * d);
        joy.setPadding(p, p, p, p);
        com.fadcam.ui.faditor.SheetKit.label(joy, c.getString(R.string.capture_joybot));
        com.fadcam.ui.faditor.SheetKit.press(joy);
        com.fadcam.ui.joybot.JoybotRecords.leave(joy);                 // here the big button is the red one; before he is marked
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joy);
        joy.setOnClickListener(v -> {
            if (!f.isAdded()) return;
            Intent i = new Intent(f.requireContext(), com.fadcam.ui.faditor.ai.ChatAssistantActivity.class);
            i.putExtra(com.fadcam.ui.faditor.ai.ChatAssistantActivity.EXTRA_ROOM, "LOBBY");
            com.fadcam.ui.faditor.ai.RoomChat.open(f.requireActivity(), v, i);
        });
        int s = Math.round(40 * d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(s, s);
        lp.setMarginStart(Math.round(4 * d));
        top.addView(joy, lp);
    }
}
