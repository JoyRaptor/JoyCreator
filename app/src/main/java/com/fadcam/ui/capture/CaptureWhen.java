package com.fadcam.ui.capture;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.content.res.ResourcesCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.motion.domain.trigger.CaptureTrigger;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/**
 * D2, "When to record" as one pill: "Always ▾". A tap opens the three choices in its place (the chosen one solid
 * cyan); a pick closes them again. The pill lights magenta while a take is waiting for motion or sound. The choice
 * is the same two switches the classic screen keeps (CaptureTriggerRow), and applies when a take starts.
 */
final class CaptureWhen {

    private static final int[] NAMES = {R.string.capture_trigger_always, R.string.capture_trigger_motion,
            R.string.capture_trigger_sound};
    private static final int[] HINTS = {R.string.capture_trigger_always_hint, R.string.capture_trigger_motion_hint,
            R.string.capture_trigger_sound_hint};

    private final FrameLayout slot;
    private final SharedPreferencesManager prefs;
    private final TextView pill;
    private final LinearLayout choices;
    private final TextView[] chips = new TextView[3];
    private final Typeface icons;
    private boolean liveTake, waiting;

    CaptureWhen(@NonNull FrameLayout slot) {
        this.slot = slot;
        Context c = slot.getContext();
        prefs = SharedPreferencesManager.getInstance(c);
        icons = ResourcesCompat.getFont(c, R.font.materialicons);

        pill = new TextView(c);
        pill.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setSingleLine(true);
        pill.setPadding(dp(c, 12), 0, dp(c, 8), 0);
        pill.setMinWidth(dp(c, 150));
        pill.setClickable(true);
        pill.setFocusable(true);
        pill.setOnClickListener(v -> open(true));
        SheetKit.press(pill);
        slot.addView(pill, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(c, 34),
                Gravity.START));

        choices = new LinearLayout(c);
        choices.setOrientation(LinearLayout.HORIZONTAL);
        choices.setVisibility(View.GONE);
        for (CaptureTrigger t : CaptureTrigger.values()) {
            TextView chip = SheetKit.chip(c, c.getString(NAMES[t.ordinal()]));
            SheetKit.label(chip, c.getString(HINTS[t.ordinal()]));
            chip.setOnClickListener(v -> choose(t));
            chips[t.ordinal()] = chip;
            choices.addView(chip);
        }
        slot.addView(choices, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.START));
        paint();
    }

    CaptureTrigger chosen() {
        return CaptureTrigger.of(prefs.isMotionModeEnabled(), prefs.isSoundTriggerEnabled());
    }

    /** {@code liveTake}: a take is running (a change now says "next take"); {@code waiting}: light magenta. */
    void setTake(boolean liveTake, boolean waiting) {
        if (liveTake == this.liveTake && waiting == this.waiting) return;
        this.liveTake = liveTake;
        this.waiting = waiting;
        paint();
    }

    void open(boolean show) {
        choices.setVisibility(show ? View.VISIBLE : View.GONE);
        pill.setVisibility(show ? View.GONE : View.VISIBLE);
        if (show) chips[chosen().ordinal()].requestFocus();
    }

    private void choose(@NonNull CaptureTrigger t) {
        boolean changed = t != chosen();
        prefs.setMotionModeEnabled(t.motionSwitch());
        prefs.setSoundTriggerEnabled(t.soundSwitch());
        open(false);
        paint();
        if (changed && liveTake) {
            JoyToast.makeText(slot.getContext(), R.string.capture_trigger_next_take, Toast.LENGTH_SHORT).show();
        }
    }

    /** Re-read the choice (another screen may have changed it) and repaint. */
    void paint() {
        Context c = slot.getContext();
        CaptureTrigger now = chosen();
        String name = c.getString(NAMES[now.ordinal()]);
        SpannableStringBuilder s = new SpannableStringBuilder(name).append("  ");
        int at = s.length();
        s.append("expand_more");
        if (icons != null && android.os.Build.VERSION.SDK_INT >= 28) {
            s.setSpan(new android.text.style.TypefaceSpan(icons), at, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new android.text.style.AbsoluteSizeSpan(20, true), at, s.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        } else {
            s.replace(at, s.length(), "▾");
        }
        pill.setText(s);
        int fill = waiting ? ContextCompat.getColor(c, R.color.s_live) : Studio.RAISED;
        pill.setBackground(SheetKit.pillBackground(c, fill));
        pill.setTextColor(waiting ? ContextCompat.getColor(c, R.color.s_on_go) : ContextCompat.getColor(c, R.color.s_ink));
        SheetKit.label(pill, c.getString(R.string.capture_trigger_title) + ": " + name);
        for (CaptureTrigger t : CaptureTrigger.values()) {
            TextView chip = chips[t.ordinal()];
            boolean on = t == now;
            chip.setSelected(on);
            chip.setBackground(SheetKit.pillBackground(c, on ? Studio.ARMED : Studio.RAISED));
            chip.setTextColor(on ? ContextCompat.getColor(c, R.color.s_on_go) : Studio.INK_DIM);
        }
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
