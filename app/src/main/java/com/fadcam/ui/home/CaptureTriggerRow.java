package com.fadcam.ui.home;


import com.fadcam.ui.dialogkit.JoyToast;
import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.motion.domain.trigger.CaptureTrigger;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

/**
 * "When to record" on the camera screen (SHELL-51): Always, On motion or On sound, three flat pills
 * with the chosen one solid cyan. Adds itself under the quick tiles, upright and sideways alike.
 */
public final class CaptureTriggerRow extends LinearLayout {

    private final SharedPreferencesManager prefs;
    private final TextView[] pills = new TextView[CaptureTrigger.values().length];

    private CaptureTriggerRow(@NonNull Context c) {
        super(c);
        prefs = SharedPreferencesManager.getInstance(c);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setPadding(0, dp(6), 0, 0);
        setContentDescription(c.getString(R.string.capture_trigger_title));
        int[] names = {R.string.capture_trigger_always, R.string.capture_trigger_motion,
                R.string.capture_trigger_sound};
        int[] hints = {R.string.capture_trigger_always_hint, R.string.capture_trigger_motion_hint,
                R.string.capture_trigger_sound_hint};
        for (CaptureTrigger t : CaptureTrigger.values()) {
            TextView pill = SheetKit.chip(c, c.getString(names[t.ordinal()]));
            pill.setContentDescription(c.getString(hints[t.ordinal()]));
            pill.setTooltipText(c.getString(hints[t.ordinal()]));
            pill.setOnClickListener(v -> choose(t));
            pills[t.ordinal()] = pill;
            addView(pill);
        }
        paint();
    }

    /** Adds the row under the quick tiles of a camera screen, once; does nothing if there are none. */
    public static void attach(@Nullable View screen) {
        if (screen == null) return;
        View tiles = screen.findViewById(R.id.includeRecordingTiles);
        if (tiles == null || !(tiles.getParent() instanceof LinearLayout)) return;
        LinearLayout card = (LinearLayout) tiles.getParent();
        for (int i = 0; i < card.getChildCount(); i++) {
            if (card.getChildAt(i) instanceof CaptureTriggerRow) return;
        }
        card.addView(new CaptureTriggerRow(card.getContext()), card.indexOfChild(tiles) + 1,
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private CaptureTrigger chosen() {
        return CaptureTrigger.of(prefs.isMotionModeEnabled(), prefs.isSoundTriggerEnabled());
    }

    private void choose(@NonNull CaptureTrigger t) {
        if (t == chosen()) return;
        prefs.setMotionModeEnabled(t.motionSwitch());
        prefs.setSoundTriggerEnabled(t.soundSwitch());
        paint();
        if (prefs.isRecordingInProgress()) {
            JoyToast.makeText(getContext(), R.string.capture_trigger_next_take, Toast.LENGTH_SHORT).show();
        }
    }

    private void paint() {
        CaptureTrigger now = chosen();
        for (CaptureTrigger t : CaptureTrigger.values()) {
            TextView pill = pills[t.ordinal()];
            boolean on = t == now;
            pill.setSelected(on);
            pill.setBackground(SheetKit.pillBackground(getContext(), on ? Studio.ARMED : Studio.RAISED));
            pill.setTextColor(on ? ContextCompat.getColor(getContext(), R.color.s_on_go) : Studio.INK_DIM);
        }
    }

    private boolean squeezed;

    /**
     * UI1-c: the sideways camera screen puts this row in a narrow side card, where three pills at their
     * natural width ran off the edge ("On m"). When they do not fit, they share the width equally and
     * may take two lines; when they fit, they keep their natural width, centred, as before. The natural
     * width is worked out from the text, so nothing on the pills changes unless the choice flips (no
     * relayout loop).
     */
    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int avail = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED && avail > 0) {
            int need = 0;
            for (TextView pill : pills) {
                need += (int) Math.ceil(pill.getPaint().measureText(pill.getText().toString()))
                        + dp(13) * 2 + dp(6);
            }
            // Too narrow for a row: stack them, one whole word-line each (the Tab S8's side card is
            // about a third of what a row needs; sharing the width broke "Always" into "Alw / ays").
            boolean squeeze = need > avail;
            if (squeeze != squeezed) {
                squeezed = squeeze;
                setOrientation(squeeze ? VERTICAL : HORIZONTAL);
                for (TextView pill : pills) {
                    LayoutParams lp = (LayoutParams) pill.getLayoutParams();
                    lp.width = squeeze ? LayoutParams.MATCH_PARENT : LayoutParams.WRAP_CONTENT;
                    lp.setMarginEnd(squeeze ? 0 : dp(6));
                    lp.bottomMargin = squeeze ? dp(4) : 0;
                }
            }
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    /** Coming back from Smart Detection's own screen may have changed the choice. */
    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) paint();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && pills[0] != null) paint();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
