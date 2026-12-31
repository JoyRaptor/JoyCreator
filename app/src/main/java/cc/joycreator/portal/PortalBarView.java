package cc.joycreator.portal;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;

/** How the live screen's bar and its More list look (portal/LOOK.md). When they show is {@link PortalBar}'s. */
final class PortalBarView {

    private PortalBarView() { }

    /** One line along the top: back, the computer's name, and signs. It takes every touch that lands on it. */
    static final class Top extends LinearLayout {
        final TextView name, word;
        private LinearLayout words;
        private final Runnable touched;

        Top(Context c, Runnable touched) {
            super(c);
            this.touched = touched;
            setGravity(Gravity.CENTER_VERTICAL);
            setClickable(true);
            ground(Ground.CLOCK);
            name = line(c, PortalSkin.INK, 16);
            name.setTypeface(ResourcesCompat.getFont(c, R.font.archivo_variable));
            if (Build.VERSION.SDK_INT >= 26) name.setFontVariationSettings("'wdth' 120, 'wght' 600");
            word = line(c, PortalSkin.DIM, 13);
            word.setTypeface(PortalSkin.plex(c));
            word.setPadding(PortalSkin.dp(c, 8), 0, 0, 0);
            word.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        }

        enum Ground { CLOCK, BAND, NONE }

        private Ground ground;

        /** What its signs stand on: at the top the black behind the clock goes on; at the foot the wall itself, or a soft band over a picture. */
        void ground(Ground now) {
            if (now == ground) return;
            ground = now;
            setBackground(now == Ground.NONE ? null : new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, now == Ground.CLOCK
                    ? new int[]{Color.BLACK, Color.TRANSPARENT} : new int[]{0x0005030F, 0xC805030F, 0xC805030F, 0x0005030F}));
        }

        /** The name and its word, between the back sign and the others; a long name gives way first. */
        void title() {
            words = new LinearLayout(getContext());
            words.setMinimumHeight(PortalSkin.dp(getContext(), 48));
            words.setGravity(Gravity.CENTER_VERTICAL);
            words.addView(name, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            words.addView(word);
            FrameLayout middle = new FrameLayout(getContext());
            middle.addView(words, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL | Gravity.START));
            addView(middle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }

        /** What a tap on the name does, and how that is said; null: the name is only a name. */
        void named(String says, OnClickListener act) {
            words.setOnClickListener(act);
            words.setClickable(act != null);
            words.setContentDescription(act == null ? null : says);
        }

        ImageButton sign(int picture, int label, OnClickListener act) {
            Context c = getContext();
            ImageButton b = new ImageButton(c);
            b.setImageResource(picture);
            b.setScaleType(ImageButton.ScaleType.CENTER);
            b.setContentDescription(c.getString(label));
            TooltipCompat.setTooltipText(b, c.getString(label));
            TypedValue ripple = new TypedValue();
            c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true);
            b.setBackgroundResource(ripple.resourceId);
            b.setOnClickListener(act);
            addView(b, new LinearLayout.LayoutParams(PortalSkin.dp(c, 48), PortalSkin.dp(c, 48)));
            return b;
        }

        @Override public boolean dispatchTouchEvent(MotionEvent e) {
            touched.run();
            return super.dispatchTouchEvent(e);
        }
    }

    /** The plain list under More: rows of 50 on near black, a thin line between. */
    static final class Menu extends ScrollView {
        private final LinearLayout rows;

        Menu(Context c) {
            super(c);
            GradientDrawable ground = new GradientDrawable();
            ground.setColor(0xFF171322);            // stands off the wall behind it
            ground.setCornerRadius(PortalSkin.dp(c, 24));
            setBackground(ground);
            setClipToOutline(true);
            rows = new LinearLayout(c);
            rows.setOrientation(LinearLayout.VERTICAL);
            GradientDrawable thin = new GradientDrawable();
            thin.setColor(0x22FFFFFF);
            thin.setSize(1, Math.max(1, PortalSkin.dp(c, 1)));
            rows.setDividerDrawable(thin);
            rows.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
            addView(rows, new FrameLayout.LayoutParams(PortalSkin.dp(c, 264), ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        /** A row; a switch passes its On or Off view to stand at the right. */
        LinearLayout row(String words, TextView right, OnClickListener act) {
            Context c = getContext();
            LinearLayout row = new LinearLayout(c);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(PortalSkin.dp(c, 50));
            row.setPadding(PortalSkin.dp(c, 20), 0, PortalSkin.dp(c, 20), 0);
            TypedValue ripple = new TypedValue();
            c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, ripple, true);
            row.setBackgroundResource(ripple.resourceId);
            row.setFocusable(true);
            row.setOnClickListener(act);
            TooltipCompat.setTooltipText(row, words);
            TextView text = line(c, PortalSkin.INK, 15);
            text.setTypeface(ResourcesCompat.getFont(c, R.font.archivo_variable));
            text.setText(words);
            row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            if (right != null) row.addView(right);
            rows.addView(row);
            return row;
        }

        static TextView onOff(Context c) {
            TextView v = line(c, PortalSkin.DIM, 14);
            v.setTypeface(ResourcesCompat.getFont(c, R.font.archivo_variable));
            v.setPadding(PortalSkin.dp(c, 8), 0, 0, 0);
            return v;
        }
    }

    /** The dim line that says how to get the bar back; touches go through it. */
    static TextView hint(Context c) {
        TextView v = line(c, PortalSkin.DIM, 13);
        v.setTypeface(PortalSkin.plex(c));
        v.setText(c.getString(R.string.portal_live_hint));
        v.setShadowLayer(PortalSkin.dp(c, 3), 0, 0, Color.BLACK);
        v.setVisibility(View.GONE);
        return v;
    }

    @NonNull
    private static TextView line(Context c, int colour, int sp) {
        TextView v = new TextView(c);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setTextColor(colour);
        v.setTextSize(sp);
        return v;
    }
}
