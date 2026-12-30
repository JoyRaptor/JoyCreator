package com.fadcam.ui.picker;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.KitSheet;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.text.NumberFormat;

/**
 * Asks for a whole number between two others. The keyboard is up and the old number marked, so the new one is typed at once and the
 * keyboard's own tick answers; what cannot be saved says why in place of the limits. The answer
 * goes to whoever listens for the key.
 */
public class NumberInputBottomSheetFragment extends BottomSheetDialogFragment {
    public static final String RESULT_NUMBER = "number_value";
    /** A few words above the box. */
    public static final String ARG_DESCRIPTION = "description";
    /** With {@link #ARG_SHOW_RESET}: a button that puts this number in the box. */
    public static final String ARG_DEFAULT_VALUE = "default_value";
    public static final String ARG_SHOW_RESET = "show_reset";
    /** The number is minutes: say how many hours that is. */
    public static final String ARG_ENABLE_TIMER_CALC = "enable_timer_calc";

    private Bundle asked;
    private EditText box;
    private TextView says, ok;

    /** @param unit stands beside the box ("Mbps"); {@code low}/{@code high}: below or above these the words are said, 0 for never */
    public static NumberInputBottomSheetFragment newInstance(String title, int min, int max, int now, String unit, int low, int high,
            String lowWords, String highWords, String key) {
        Bundle b = new Bundle();
        b.putString("title", title);
        b.putInt("min", min);
        b.putInt("max", max);
        b.putInt("now", now);
        b.putString("unit", unit);
        b.putInt("low", low);
        b.putInt("high", high);
        b.putString("lowWords", lowWords);
        b.putString("highWords", highWords);
        b.putString("key", key);
        NumberInputBottomSheetFragment f = new NumberInputBottomSheetFragment();
        f.setArguments(b);
        return f;
    }

    @Override public int getTheme() {
        return R.style.CustomBottomSheetDialogTheme;
    }

    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        Dialog d = super.onCreateDialog(state);
        if (d.getWindow() != null) {
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        d.setOnShowListener(x -> KitSheet.perch(d.findViewById(com.google.android.material.R.id.design_bottom_sheet), DialogKind.NUMBER));
        return d;
    }

    @Nullable @Override public View onCreateView(@NonNull LayoutInflater from, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        asked = getArguments() == null ? new Bundle() : getArguments();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        root.addView(SheetKit.header(c, asked.getString("title", ""), null).view);
        String about = asked.getString(ARG_DESCRIPTION);
        if (about != null && !about.isEmpty()) root.addView(SheetKit.subtitle(c, about));

        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBackground(SheetKit.pillBackground(c, Studio.RAISED));
        line.setPadding(SheetKit.dp(c, 18), SheetKit.dp(c, 4), SheetKit.dp(c, 18), SheetKit.dp(c, 4));
        box = new EditText(c);
        box.setId(R.id.ask_number_box);
        box.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.setImeOptions(EditorInfo.IME_ACTION_DONE);
        box.setBackground(null);
        box.setTextColor(Studio.INK);
        box.setTextSize(26f);
        Type.display(box, Type.EXTRA);
        box.setSelectAllOnFocus(true);
        SheetKit.label(box, asked.getString("title", ""));
        line.addView(box, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String unit = asked.getString("unit", "");
        // Many askers put the limits here ("1 - 50"); the line below the box says those.
        if (!unit.isEmpty() && !Character.isDigit(unit.charAt(0))) line.addView(words(c, unit, 14f));
        root.addView(line, wide(c, 4));

        says = words(c, "", 12.5f);
        root.addView(says, wide(c, 10));

        LinearLayout answers = new LinearLayout(c);
        ok = SheetKit.pillButton(c, getString(android.R.string.ok), true, v -> answer());
        ok.setId(R.id.ask_number_ok);
        answers.addView(ok);
        answers.addView(SheetKit.pillButton(c, getString(android.R.string.cancel), false, v -> dismiss()), after(c));
        if (asked.getBoolean(ARG_SHOW_RESET)) {
            int usual = asked.getInt(ARG_DEFAULT_VALUE, asked.getInt("now"));
            answers.addView(SheetKit.pillButton(c, getString(R.string.ask_number_usual, usual), false, v -> put(usual)), after(c));
        }
        root.addView(answers, wide(c, 14));

        box.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) { }

            @Override public void onTextChanged(CharSequence s, int a, int b, int n) { }

            @Override public void afterTextChanged(Editable s) {
                look();
            }
        });
        box.setOnEditorActionListener((v, what, key) -> {
            answer();
            return true;            // the keyboard stays while the number will not do
        });
        if (state == null) put(asked.getInt("now"));
        look();
        box.requestFocus();
        return SheetKit.fitNavBar(root);
    }

    private void put(int n) {
        box.setText(String.valueOf(n));
        box.selectAll();
    }

    /** What is in the box, or null when it is no number or too long to be one. */
    @Nullable private Integer typed() {
        try {
            return Integer.valueOf(box.getText().toString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private boolean fits(@Nullable Integer n) {
        return n != null && n >= asked.getInt("min") && n <= asked.getInt("max", Integer.MAX_VALUE);
    }

    private void look() {
        Integer n = typed();
        int min = asked.getInt("min"), max = asked.getInt("max", Integer.MAX_VALUE), low = asked.getInt("low"), high = asked.getInt("high");
        boolean none = box.getText().toString().trim().isEmpty(), fits = fits(n);
        String say = getString(R.string.ask_number_between, min, max), warn = null;
        if (!none && !fits) {
            warn = n != null && n < min ? getString(R.string.ask_number_low, min) : getString(R.string.ask_number_high, max);
        } else if (fits && low > 0 && n < low) {
            warn = asked.getString("lowWords", "");
        } else if (fits && high > 0 && n > high) {
            warn = asked.getString("highWords", "");
        } else if (fits && n >= 60 && asked.getBoolean(ARG_ENABLE_TIMER_CALC)) {
            NumberFormat f = NumberFormat.getInstance();
            f.setMaximumFractionDigits(1);
            say = getResources().getString(R.string.ask_number_minutes, n, f.format(n / 60.0));
        }
        boolean careful = warn != null && !warn.isEmpty();
        says.setText(careful ? warn : say);
        says.setTextColor(careful ? Studio.CAREFUL : Studio.INK_DIM);
        ok.setEnabled(fits);
        ok.setAlpha(fits ? 1f : 0.45f);
    }

    private void answer() {
        Integer n = typed();
        if (!fits(n) || !isAdded() || getParentFragmentManager().isStateSaved()) return;
        Bundle b = new Bundle();
        b.putInt(RESULT_NUMBER, n);
        getParentFragmentManager().setFragmentResult(asked.getString("key", ""), b);
        dismiss();
    }

    private static TextView words(Context c, CharSequence s, float sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Studio.INK_DIM);
        Type.body(t, Type.REGULAR);
        return t;
    }

    private static LinearLayout.LayoutParams wide(Context c, float top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(SheetKit.dp(c, 13), SheetKit.dp(c, top), SheetKit.dp(c, 13), 0);
        return lp;
    }

    private static LinearLayout.LayoutParams after(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(SheetKit.dp(c, 8));
        return lp;
    }
}
