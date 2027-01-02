package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.capture.LensRule.Kind;
import com.fadcam.ui.capture.LensRule.Lens;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.util.ArrayList;
import java.util.List;

/**
 * A row of small camera icons, one per lens (ultra-wide, wide, tele, front), each its own drawing. Greys fade, colour
 * guides: the others are grey, the lit one is solid cyan with the icon cut out. Tap one to pick that lens.
 * Self-contained: it knows nothing about Capture, so the Remote and the screen-recorder helper use it as is.
 * Feed it {@link LensList#read}; {@code setEnabled(false)} greys it all while a take forbids switching. A lens the
 * recorder cannot open ({@link LensRule#canSwitch}: a physical sub-camera this phone refused, or one the engine in use
 * cannot route) is always dimmed and refuses taps; its hover label says why.
 * Switch with {@link Lenses#switchTo}.
 */
public class LensRow extends LinearLayout {

    public interface Listener {
        /** The user tapped a lens other than the lit one. */
        void onPick(@NonNull String cameraId);
    }

    /** The id that lights {@link #addBoth}'s choice. */
    public static final String BOTH = "both";

    private static final int CHIP_DP = 32, ICON_DP = 20, GAP_DP = 6;

    private final List<Lens> lenses = new ArrayList<>();
    private final List<View> items = new ArrayList<>();
    @Nullable private String activeId;
    @Nullable private Listener listener;
    private boolean onPicture, asWords;

    public LensRow(Context c) {
        this(c, null);
    }

    public LensRow(Context c, @Nullable AttributeSet attrs) {
        super(c, attrs);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
    }

    public void setOnPick(@Nullable Listener l) {
        listener = l;
    }

    /** The lenses, in the order shown (LensList.read already arranges them). */
    public void setLenses(@Nullable List<Lens> row) {
        lenses.clear();
        if (row != null) lenses.addAll(row);
        removeAllViews();
        items.clear();
        for (int i = 0; i < lenses.size(); i++) {
            View item = build(lenses.get(i), i);
            items.add(item);
            addView(item);
        }
        paint();
    }

    /** Two cameras at once, as the last choice in the row (Capture only). Lit with {@code setActive(BOTH)}. */
    public void addBoth(@NonNull Runnable onPick) {
        View item = item(R.drawable.capture_lens_both, getContext().getString(R.string.capture_both),
                getContext().getString(R.string.capture_both_hint), lenses.size());
        item.setId(R.id.capture_lens_both);
        item.setClickable(true);
        item.setOnClickListener(v -> {
            if (isEnabled() && !BOTH.equals(activeId)) onPick.run();
        });
        items.add(item);
        addView(item);
        paint();
    }

    @NonNull
    public List<Lens> lenses() {
        return new ArrayList<>(lenses);
    }

    /** Light the lens with this camera id (null: none lit). Cheap when nothing changed. */
    public void setActive(@Nullable String cameraId) {
        if (cameraId == null ? activeId == null : cameraId.equals(activeId)) return;
        activeId = cameraId;
        paint();
    }

    @Nullable
    public String active() {
        return activeId;
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (enabled == isEnabled()) return;
        super.setEnabled(enabled);
        paint();
    }

    /** Capture shows them as words alone ("1×", "3×", "Both"), standing on its wall. Before {@link #setLenses}. */
    public void setWords(boolean on) { asWords = on; }

    /** Over a picture the faint greys of a panel cannot be read: brighter ones there. */
    public void setOnPicture(boolean on) {
        if (onPicture == on) return;
        onPicture = on;
        paint();
    }

    // ── drawing ─────────────────────────────────────────────────────────────

    @NonNull
    private LinearLayout item(@DrawableRes int drawing, @NonNull String name, @NonNull String hint, int i) {
        Context c = getContext();
        LinearLayout item = new LinearLayout(c);
        item.setOrientation(VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        LayoutParams lp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        if (i > 0) lp.setMarginStart(dp(GAP_DP));
        item.setLayoutParams(lp);

        FrameLayout chip = new FrameLayout(c);
        ImageView icon = new ImageView(c);
        icon.setImageResource(drawing);
        icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        chip.addView(icon, new FrameLayout.LayoutParams(dp(ICON_DP), dp(ICON_DP), Gravity.CENTER));
        item.addView(chip, new LayoutParams(dp(CHIP_DP), dp(CHIP_DP)));

        TextView word = new TextView(c);
        word.setText(name);
        word.setTextSize(9);
        word.setGravity(Gravity.CENTER);
        word.setIncludeFontPadding(false);
        word.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        LayoutParams wp = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        wp.topMargin = dp(2);
        item.addView(word, wp);
        if (asWords) {
            chip.setVisibility(GONE);
            lp.setMarginStart(0);
            item.setGravity(Gravity.CENTER);
            CaptureSigns.word(word, 10);
            wp.topMargin = 0;
            wp.height = dp(48);
            SheetKit.press(item);
        }
        item.setContentDescription(hint);
        TooltipCompat.setTooltipText(item, hint);
        item.setFocusable(true);
        return item;
    }

    @NonNull
    private View build(@NonNull Lens l, int i) {
        Context c = getContext();
        String times = LensRule.multiplier(l);
        String hint = l.kind == Kind.PLAIN ? c.getString(R.string.capture_lens_plain_hint, l.id) : c.getString(hint(l.kind));
        if (!times.isEmpty()) hint = c.getString(R.string.capture_lens_hint_times, hint, times);
        boolean reachable = LensRule.canSwitch(l);
        // A lens that cannot be opened here: shown, dimmed, and the label says why it will not switch.
        if (!reachable) hint = c.getString(R.string.capture_lens_physical_hint, hint);
        View item = item(icon(l.kind), times.isEmpty() ? c.getString(word(l.kind)) : times, hint, i);
        if (reachable) {
            item.setClickable(true);
            item.setOnClickListener(v -> {
                com.fadcam.FLog.i("LensRow", "tap " + l + " (row enabled " + isEnabled() + ", lit " + activeId + ")");
                if (!isEnabled() || listener == null || l.id.equals(activeId)) return;
                listener.onPick(l.id);
            });
        } else {
            item.setClickable(false);        // the hover / long-press label still shows (TooltipCompat)
        }
        return item;
    }

    private void paint() {
        boolean on = isEnabled();
        for (int i = 0; i < items.size(); i++) {
            LinearLayout item = (LinearLayout) items.get(i);
            FrameLayout chip = (FrameLayout) item.getChildAt(0);
            ImageView icon = (ImageView) chip.getChildAt(0);
            TextView word = (TextView) item.getChildAt(1);
            Lens l = i < lenses.size() ? lenses.get(i) : null;       // null: both at once
            boolean lit = (l == null ? BOTH : l.id).equals(activeId);
            boolean dim = l == null ? !on : LensRule.dimmed(l, on);
            item.setSelected(lit);
            item.setEnabled(on);
            if (asWords) {
                CaptureSigns.lit(word, lit, !dim);
                continue;
            }
            int chipColor, iconColor, wordColor;
            if (l != null && !LensRule.canSwitch(l)) {                // cannot be opened at all: faintest grey, never lit
                chipColor = 0;
                iconColor = Studio.INK_OFF;
                wordColor = iconColor;
            } else if (lit) {                            // ON: solid cyan, the icon cut out; grey while locked
                chipColor = on ? Studio.ARMED : Studio.OFF;
                iconColor = on ? Studio.ON_GO : Studio.INK_FAINT;
                wordColor = on ? Studio.ARMED : Studio.INK_FAINT;
            } else {
                chipColor = 0;
                iconColor = onPicture ? (dim ? Studio.INK_FAINT : Studio.INK) : dim ? Studio.INK_OFF : Studio.INK_FAINT;
                wordColor = onPicture && !dim ? Studio.INK_DIM : iconColor;
            }
            chip.setBackground(chipColor == 0 ? null : oval(chipColor));
            icon.setColorFilter(iconColor);
            word.setTextColor(wordColor);
        }
    }

    @DrawableRes
    private static int icon(@NonNull Kind k) {
        switch (k) {
            case ULTRA: return R.drawable.capture_lens_ultra;
            case WIDE: return R.drawable.capture_lens_wide;
            case TELE: return R.drawable.capture_lens_tele;
            case FRONT: return R.drawable.capture_lens_front;
            default: return R.drawable.capture_lens_plain;
        }
    }

    @StringRes
    private static int word(@NonNull Kind k) {
        switch (k) {
            case ULTRA: return R.string.capture_lens_ultra;
            case WIDE: return R.string.capture_lens_wide;
            case TELE: return R.string.capture_lens_tele;
            case FRONT: return R.string.capture_lens_front;
            default: return R.string.capture_lens_plain;
        }
    }

    @StringRes
    private static int hint(@NonNull Kind k) {
        switch (k) {
            case ULTRA: return R.string.capture_lens_ultra_hint;
            case WIDE: return R.string.capture_lens_wide_hint;
            case TELE: return R.string.capture_lens_tele_hint;
            case FRONT: return R.string.capture_lens_front_hint;
            default: return R.string.capture_lens_plain_hint;
        }
    }

    @NonNull
    private static GradientDrawable oval(int color) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        return g;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
