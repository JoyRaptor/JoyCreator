package com.fadcam.ui.faditor.text;

import com.fadcam.ui.faditor.Studio;

import android.content.Context;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import java.util.List;

public class TextStyleLibraryPanel extends LinearLayout {

    public interface Callback {
        void onTextStyleSelected(@NonNull TextStyle style);
    }

    private Callback callback;

    public TextStyleLibraryPanel(@NonNull Context context) {
        super(context);
        setOrientation(VERTICAL);
        rebuild();
    }

    public void setCallback(Callback callback) {
        this.callback = callback;
        rebuild();
    }

    private void rebuild() {
        removeAllViews();
        for (TextStyle style : TextStyleIO.loadBuiltIns(getContext())) {
            android.widget.TextView button = new android.widget.TextView(getContext());
            button.setText(style.getName());
            // A drawer list row — record 06 `.dr`: 46dp, single line, drawer ink (this panel is
            // drawer content, so it sits on the scrim). Padding was 24/18 raw PIXELS, which is a
            // different size on every screen density; it is dp now.
            button.setTextColor(Studio.DRAWER_INK);
            button.setTextSize(13f);
            float d = getResources().getDisplayMetrics().density;
            button.setPadding(Math.round(12 * d), 0, Math.round(12 * d), 0);
            button.setMinHeight(Math.round(46 * d));
            button.setGravity(android.view.Gravity.CENTER_VERTICAL);
            button.setSingleLine(true);
            button.setEllipsize(android.text.TextUtils.TruncateAt.END);
            // PREVIEW-1: the style drawn on "Aa", small, to the left of its name
            com.fadcam.ui.faditor.PartThumbs.startOf(button, "tstyle:" + style.getName(), () -> {
                android.graphics.Bitmap big = TextStyleRenderer.render(style, "Aa", 600, 600);
                return com.fadcam.ui.faditor.PartThumbs.square(big, new android.graphics.Rect(0, 0, big.getWidth(), big.getHeight()));
            });
            com.fadcam.ui.faditor.tools.TextOverlayDrawer.Kit.pressable(button);
            button.setTooltipText(button.getContext().getString(com.fadcam.R.string.hover_sweep_textstylelibrarypanel_button));
            button.setOnClickListener(v -> {
                if (callback != null) callback.onTextStyleSelected(style);
            });
            addView(button, new LayoutParams(
                    LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        }
    }

    @NonNull
    public List<TextStyle> styles() {
        return TextStyleIO.loadBuiltIns(getContext());
    }
}
