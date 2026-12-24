package com.fadcam.ui.livepage;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.util.Size;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.shortcuts.HomeShortcut;
import com.fadcam.shortcuts.ShortcutsPreferences;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.fadcam.widgets.ClockWidgetProvider;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** A home screen with everything Joy Creator can put on one, as it will look there: the clock widget itself, and the buttons. */
@SuppressLint("ViewConstructor")
final class HomeLook extends LinearLayout {
    private static final int ACROSS = 5;

    private final Map<HomeShortcut, LinearLayout> buttons = new EnumMap<>(HomeShortcut.class);
    private final FrameLayout clock;
    private int clockWide;

    /** @param pick a tapped button; null for the clock */
    HomeLook(@NonNull Context c, @NonNull Consumer<HomeShortcut> pick) {
        super(c);
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER);
        setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable paper = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0xFF2A3F63, 0xFF4B3A66, 0xFF7A4A5C});
        setBackground(paper);
        LivePage.round(this);

        clock = new FrameLayout(c) {
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                return true;                    // on the home screen a tap opens the app; here it picks the clock
            }
        };
        clock.setId(R.id.home_page_clock);
        clock.setPadding(dp(4), dp(2), dp(4), dp(2));
        SheetKit.label(clock, c.getString(R.string.widget_clock_title));
        SheetKit.press(clock);
        clock.setOnClickListener(v -> pick.accept(null));
        clock.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != clockWide) v.post(this::clock);
        });
        addView(clock, new LayoutParams(LayoutParams.MATCH_PARENT, dp(86)));

        List<HomeShortcut> all = HomeShortcut.all();
        for (int i = 0; i < all.size(); i += ACROSS) {
            LinearLayout line = new LinearLayout(c);
            for (int k = i; k < i + ACROSS; k++) {
                LayoutParams lp = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
                line.addView(k < all.size() ? button(all.get(k), pick) : new View(c), lp);
            }
            LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(8);
            addView(line, lp);
        }
    }

    private int dp(float v) {
        return SheetKit.dp(getContext(), v);
    }

    private View button(HomeShortcut s, Consumer<HomeShortcut> pick) {
        Context c = getContext();
        LinearLayout b = new LinearLayout(c);
        b.setOrientation(VERTICAL);
        b.setGravity(Gravity.CENTER_HORIZONTAL);
        b.setPadding(dp(2), dp(8), dp(2), dp(7));
        b.addView(new ImageView(c), new LayoutParams(dp(46), dp(46)));
        TextView t = new TextView(c);
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(11);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setShadowLayer(dp(2), 0, dp(1), 0x99000000);
        Type.body(t, Type.MEDIUM);
        LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(4);
        b.addView(t, lp);
        b.setTag(s);
        SheetKit.press(b);
        b.setOnClickListener(v -> pick.accept(s));
        buttons.put(s, b);
        return b;
    }

    /** Read every name and picture again. {@code chosen} null for the clock. */
    void show(@Nullable HomeShortcut chosen) {
        Context c = getContext();
        ShortcutsPreferences own = new ShortcutsPreferences(c);
        buttons.forEach((s, b) -> {
            String name = name(own, s, c);
            picture(own, s, (ImageView) b.getChildAt(0));
            ((TextView) b.getChildAt(1)).setText(name);
            SheetKit.label(b, name);
            ring(b, s == chosen);
        });
        ring(clock, chosen == null);
        clock();
    }

    private void ring(View v, boolean on) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(14));
        g.setColor(on ? 0x3324D4F0 : 0);
        if (on) g.setStroke(dp(2), Studio.ARMED);
        v.setBackground(g);
        v.setSelected(on);
    }

    static String name(ShortcutsPreferences own, HomeShortcut s, Context c) {
        String n = own.getCustomLabel(s.id);
        return n != null ? n : c.getString(s.name);
    }

    static void picture(ShortcutsPreferences own, HomeShortcut s, ImageView into) {
        int res = own.getCustomIconRes(s.id);
        String path = res != 0 ? null : own.getCustomIconPath(s.id);
        Bitmap b = path == null ? null : BitmapFactory.decodeFile(path);
        if (b != null) {
            // Kept with a third of empty edge for the phone's own shape; the picture itself is what is seen.
            int in = Math.round(b.getWidth() * 0.167f);
            into.setImageBitmap(Bitmap.createBitmap(b, in, in, b.getWidth() - 2 * in, b.getHeight() - 2 * in));
        } else {
            into.setImageResource(res != 0 ? res : s.picture);
        }
        LivePage.round(into);
    }

    /** The widget itself, as the home screen gets it. */
    private void clock() {
        clockWide = clock.getWidth();
        if (clockWide == 0) return;
        float d = getResources().getDisplayMetrics().density;
        int w = Math.round((clockWide - clock.getPaddingLeft() - clock.getPaddingRight()) / d);
        clock.removeAllViews();
        clock.addView(ClockWidgetProvider.look(getContext(), new Size(w, 82), w).apply(getContext().getApplicationContext(), clock));
    }
}
