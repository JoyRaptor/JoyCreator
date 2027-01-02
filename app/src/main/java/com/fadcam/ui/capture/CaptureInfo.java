package com.fadcam.ui.capture;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;

/**
 * What is filmed here, as one word at the start of the line ("Full HD"). It is the door to everything that can be set:
 * size, smoothness, which way up, when to record. The time left and the running time stand in the top line.
 */
final class CaptureInfo {
    private final TextView word;
    private final String name;

    CaptureInfo(@NonNull LinearLayout at, @NonNull Runnable settings) {
        Context c = at.getContext();
        name = c.getString(R.string.capture_ui_settings);
        word = new TextView(c);
        word.setId(R.id.capture_settings);
        CaptureSigns.word(word, 12);
        CaptureSigns.press(word, name);
        word.setOnClickListener(v -> settings.run());
        at.removeAllViews();
        at.addView(word, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** The size by its everyday name. */
    void show(int width, int height) {
        String q = CaptureRule.quality(width, height);
        if ("FHD".equals(q)) q = word.getContext().getString(R.string.capture_word_fhd);
        else if ("QHD".equals(q)) q = "2K";
        else if (q.isEmpty()) q = name;
        if (q.contentEquals(word.getText())) return;
        word.setText(q);
        com.fadcam.ui.faditor.SheetKit.label(word, q.equals(name) ? name : name + ": " + q);
    }
}
