package com.fadcam.ui.faditor.ai.bridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.R;
import com.fadcam.ui.faditor.Studio;

/**
 * The parts of the pairing screen in the owner's picks (BOT6-e, 12-10; drawn as on
 * tasks/design/UI-Joybot-pairing-flight-sends-options.html, phone A, every value in dp as drawn):
 * the AI tabs (A3), the big code in the Studio gradient (A1), the line to paste with its Copy pill and the
 * sentence to say (A4), the QR (A2/A6, drawn by {@link BridgeQr}) and the grey note cards. Views only;
 * {@link BridgeActivity} decides what goes where.
 */
final class BridgePairViews {

    /** The page's colours: ground, the control grey, selected cyan and the ink that sits on it. */
    static final int GROUND = 0xFF050507;
    static final int S2 = Studio.RAISED;          // #1C1C22
    static final int SEL = Studio.ARMED;          // #22D3EE
    static final int ON_SEL = 0xFF04161A;
    static final int INK = 0xFFF4F4F6;

    private final Context c;

    BridgePairViews(@NonNull Context c) {
        this.c = c;
    }

    /** A3: a row of tabs, one per AI; the chosen one solid cyan. Scrolls sideways if large text pushes it wide. */
    @NonNull
    View tabs(@NonNull ComputerAi.Kind chosen, @NonNull java.util.function.Consumer<ComputerAi.Kind> pick) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (ComputerAi.Kind k : BridgeWords.TABS) {
            boolean on = k == chosen;
            TextView t = text(k.shown, 12.5f, on ? ON_SEL : Studio.INK_DIM, on);
            t.setBackground(round(on ? SEL : S2, 999));
            t.setPadding(dp(11), dp(6), dp(11), dp(6));
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setSelected(on);
            label(t, c.getString(R.string.bridge_pair_tab_hover, k.shown));
            t.setOnClickListener(v -> pick.accept(k));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(6));
            row.addView(t, lp);
        }
        HorizontalScrollView sc = new HorizontalScrollView(c);
        sc.setHorizontalScrollBarEnabled(false);
        sc.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sc.addView(row);
        sc.setLayoutParams(margins(0, 0, 0, 12));
        return sc;
    }

    /** A1: the six digits, 40 sp, heavy, spaced, in the Studio gradient (#35F6BF to #97FE8B) across the glyphs. */
    @NonNull
    TextView code(@NonNull String code) {
        TextView t = text(BridgeAuth.spaced(code), 40, Studio.GO, false);
        t.setTypeface(Typeface.create("sans-serif-black", Typeface.NORMAL));
        t.setLetterSpacing(0.08f);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setLineSpacing(0, 1f);
        t.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> {
            float w = t.getPaint().measureText(t.getText().toString());
            float x0 = Math.max(0, (t.getWidth() - w) / 2f);
            t.getPaint().setShader(new LinearGradient(x0, 0, x0 + w, 0, Studio.GO, Studio.GO_END, Shader.TileMode.CLAMP));
            t.invalidate();
        });
        t.setLayoutParams(margins(0, 6, 0, 6));
        return t;
    }

    /** A4, the command: one mono line in a grey well, cut off with an ellipsis, and a cyan Copy pill. */
    @NonNull
    View line(@NonNull String paste, @NonNull View.OnClickListener copy) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(round(S2, 12));
        row.setPadding(dp(10), dp(9), dp(10), dp(9));
        TextView t = text(paste.replace('\n', ' '), 12, INK, false);
        t.setTypeface(Typeface.MONOSPACE);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setLineSpacing(0, 1f);
        t.setContentDescription(paste);
        row.addView(t, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView pill = text(c.getString(R.string.bridge_pair_copy), 12, ON_SEL, true);
        pill.setBackground(round(SEL, 999));
        pill.setPadding(dp(10), dp(4), dp(10), dp(4));
        pill.setGravity(Gravity.CENTER);
        label(pill, c.getString(R.string.bridge_pair_copy_hover));
        pill.setOnClickListener(copy);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        plp.setMarginStart(dp(8));
        row.addView(pill, plp);
        row.setLayoutParams(margins(0, 6, 0, 6));
        return row;
    }

    /** The small faint words under the line: where it goes for the chosen AI. */
    @NonNull
    TextView where(@NonNull String s) {
        TextView t = text(s, 11.5f, Studio.INK_FAINT, false);
        t.setLayoutParams(margins(2, 0, 0, 4));
        return t;
    }

    /** A4, the sentence: "Or tell your AI:" in grey and the words in white; a tap copies the full sentence. */
    @NonNull
    TextView tell(@NonNull String shown, @NonNull View.OnClickListener copy) {
        SpannableStringBuilder sb = new SpannableStringBuilder(c.getString(R.string.bridge_pair_tell_lead)).append(' ');
        int at = sb.length();
        sb.append('“').append(shown).append('”');
        sb.setSpan(new ForegroundColorSpan(INK), at, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new StyleSpan(Typeface.BOLD), at, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView t = text("", 12.5f, Studio.INK_DIM, false);
        t.setText(sb);
        TooltipCompat.setTooltipText(t, c.getString(R.string.bridge_pair_tell_hover));
        t.setContentDescription(sb + ". " + c.getString(R.string.bridge_pair_tell_hover));
        t.setOnClickListener(copy);
        t.setLayoutParams(margins(0, 4, 0, 4));
        return t;
    }

    /** A2 + A6: the round-dot gradient QR ({@link BridgeQr}: Joybot's face punched into its middle), centred; a tap resizes it. */
    @NonNull
    View qr(@androidx.annotation.Nullable Bitmap b, int sizeDp, boolean big, @NonNull View.OnClickListener resize) {
        ImageView iv = new ImageView(c);
        if (b != null) iv.setImageBitmap(b);
        iv.setContentDescription(c.getString(R.string.bridge_qr_description));
        TooltipCompat.setTooltipText(iv, c.getString(big ? R.string.bridge_pair_qr_smaller : R.string.bridge_pair_qr_bigger));
        iv.setOnClickListener(resize);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.setMargins(0, dp(8), 0, dp(8));
        iv.setLayoutParams(lp);
        return iv;
    }

    /** A grey card of dim words (the tablet note). */
    @NonNull
    TextView card(@NonNull CharSequence s) {
        TextView t = text("", 12.5f, Studio.INK_DIM, false);
        t.setText(s);
        t.setBackground(round(S2, 14));
        t.setPadding(dp(11), dp(9), dp(11), dp(9));
        t.setLayoutParams(margins(0, 8, 0, 0));
        return t;
    }

    // ── small helpers ──

    @NonNull
    TextView text(@NonNull String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.15f);
        return t;
    }

    @NonNull
    GradientDrawable round(int color, int radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    static void label(@NonNull View v, @NonNull CharSequence what) {
        TooltipCompat.setTooltipText(v, what);
        v.setContentDescription(what);
    }

    @NonNull
    LinearLayout.LayoutParams margins(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    int dp(float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }
}
