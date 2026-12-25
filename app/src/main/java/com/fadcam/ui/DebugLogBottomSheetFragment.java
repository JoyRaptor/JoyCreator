package com.fadcam.ui;

import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.TooltipCompat;
import androidx.core.content.ContextCompat;

import com.fadcam.Constants;
import com.fadcam.Log;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.dialogkit.KitSheet;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.joybot.JoybotSwitch;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.util.List;
import java.util.Map;
import java.util.Set;

import cc.joycreator.log.LogRows;
import cc.joycreator.log.LogView;

/** The debug log: look through it, switch it on or off, send it, delete it or open it in another app. */
public class DebugLogBottomSheetFragment extends BottomSheetDialogFragment {
    private static final int ROWS = 1000;

    private LogView log;
    private View send, delete, open;

    public static DebugLogBottomSheetFragment newInstance() { return new DebugLogBottomSheetFragment(); }

    @Override public int getTheme() { return R.style.CustomBottomSheetDialogTheme; }

    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle saved) {
        Dialog d = super.onCreateDialog(saved);
        d.setOnShowListener(x -> {
            View sheet = d.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) KitSheet.skin(sheet);
        });
        return d;
    }

    @Override public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle saved) {
        return inflater.inflate(R.layout.picker_bottom_sheet, parent, false);
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle saved) {
        super.onViewCreated(v, saved);
        ((TextView) v.findViewById(R.id.picker_title)).setText(R.string.debug_log_tools_title);
        TextView about = v.findViewById(R.id.picker_helper);
        about.setText(getString(R.string.debug_log_tools_helper) + "\n\n" + getString(R.string.debug_log_older));
        about.setVisibility(View.VISIBLE);
        View close = v.findViewById(R.id.picker_close_btn);
        TooltipCompat.setTooltipText(close, getString(R.string.close));
        close.setOnClickListener(x -> dismiss());

        log = new LogView(requireContext(), accent());
        ViewGroup list = v.findViewById(R.id.picker_list_container);
        list.removeAllViews();
        list.addView(log);

        LinearLayout card = new LinearLayout(requireContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.settings_group_card_bg);
        card.setPadding(dp(12), dp(4), dp(12), dp(4));
        card.addView(switchRow());
        send = row(card, android.R.drawable.ic_menu_share, R.string.debug_log_share_title, R.string.debug_log_share_subtitle, this::share);
        delete = row(card, R.drawable.ic_delete, R.string.debug_log_delete_title, R.string.debug_log_delete_subtitle, this::askDelete);
        open = row(card, R.drawable.ic_info, R.string.debug_log_open_title, R.string.debug_log_open_subtitle, this::open);
        for (View r : new View[]{send, delete, open}) enable(r, false);
        View first = v.findViewById(R.id.picker_card_container);
        ViewGroup page = (ViewGroup) first.getParent();
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        at.topMargin = dp(12);
        page.addView(card, page.indexOfChild(first) + 1, at);
        // The words go under the buttons, into the part that scrolls: below it a full sheet has no room, and cut them off.
        ((ViewGroup) about.getParent()).removeView(about);
        page.addView(about, page.indexOfChild(card) + 1);
        read();
    }

    private void read() {
        Context app = requireContext().getApplicationContext();
        aside(() -> {
            List<CharSequence> rows = LogView.read(LogRows.split(Log.readLogAsHtml(app), ROWS));
            boolean left = Log.oldLogLeft(app), any = !Log.ownLogs(app).isEmpty();
            return () -> {
                String why = getString(R.string.debug_log_not_clean, getString(R.string.debug_log_delete_title));
                if (left && rows.isEmpty()) log.say(why);        // Share is off then, and this is why
                else if (left) ((TextView) requireView().findViewById(R.id.picker_helper)).append("\n\n" + why);
                log.show(rows);
                enable(send, !rows.isEmpty());
                enable(open, !rows.isEmpty());
                enable(delete, any);                      // also one that could not be cleaned
            };
        });
    }

    /** The log's file is not for the main thread: the work goes aside, and what it gives back is done here if the page still stands. */
    private void aside(Work work) {
        new Thread(() -> {
            Runnable then = work.run();
            View v = getView();
            if (v != null) v.post(() -> { if (isAdded() && getView() != null) then.run(); });
        }, "LogPage").start();
    }

    private interface Work { Runnable run(); }

    // ---- what one can do with it

    private void share() {
        send(R.string.debug_log_share_fail, log -> Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, log)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), getString(R.string.debug_log_share_title)));
    }

    private void open() {
        send(R.string.debug_log_open_fail, log -> new Intent(Intent.ACTION_VIEW).setDataAndType(log, "text/html").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
    }

    private interface To { Intent with(Uri log); }

    private void send(int failed, To how) {
        Context app = requireContext().getApplicationContext();
        aside(() -> {
            Uri at = Log.getSharableLogUri(app);
            return () -> {
                if (at == null) {
                    JoyToast.warn(requireContext(), R.string.debug_log_empty, Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    startActivity(how.with(at));
                } catch (RuntimeException e) {           // no app for it
                    JoyToast.error(requireContext(), getString(failed), Toast.LENGTH_LONG).show();
                }
            };
        });
    }

    /** Names each file, and what it named is what goes. */
    private void askDelete() {
        Context app = requireContext().getApplicationContext();
        aside(() -> {
            Map<String, String> logs = Log.ownLogs(app);
            return () -> {
                if (logs.isEmpty()) {
                    JoyToast.warn(requireContext(), R.string.debug_log_empty, Toast.LENGTH_SHORT).show();
                    return;
                }
                StudioDialog.danger(requireContext()).kind(DialogKind.DELETE).setTitle(R.string.debug_log_delete_title)
                        .setMessage(getString(R.string.debug_log_delete_ask, TextUtils.join("\n", logs.values())))
                        .setPositiveButton(R.string.universal_delete, (d, which) -> delete(logs.keySet()))
                        .setNegativeButton(R.string.universal_cancel, (d, which) -> d.dismiss()).show();
            };
        });
    }

    private void delete(Set<String> logs) {
        Context app = requireContext().getApplicationContext();
        aside(() -> {
            boolean gone = Log.deleteLogs(app, logs);
            return () -> {
                if (gone) {
                    JoyToast.done(requireContext(), R.string.universal_deleted, Toast.LENGTH_SHORT).show();
                    dismiss();
                } else {
                    JoyToast.error(requireContext(), R.string.universal_delete_failed, Toast.LENGTH_SHORT).show();
                }
            };
        });
    }

    // ---- rows

    private View switchRow() {
        LinearLayout row = line(ViewGroup.LayoutParams.WRAP_CONTENT, 10);
        TextView name = words(R.string.setting_debug_title, 15, R.color.colorHeading, true);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(requireContext());
        JoybotSwitch on = new JoybotSwitch(requireContext());
        on.setContentDescription(name.getText());
        on.setChecked(prefs.isDebugLoggingEnabled());
        on.setOnCheckedChangeListener((b, now) -> {
            prefs.sharedPreferences.edit().putBoolean(Constants.PREF_DEBUG_DATA, now).apply();
            Log.setDebugEnabled(now);
        });
        row.addView(on);
        row.setFocusable(true);
        TooltipCompat.setTooltipText(row, getString(R.string.hover_sweep_debuglogbottomsheetfragment_row));
        row.setOnClickListener(v -> on.performClick());
        return row;
    }

    private View row(LinearLayout card, int picture, int title, int about, Runnable what) {
        View rule = new View(requireContext());
        rule.setBackgroundColor(0xFF262626);
        LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        thin.setMargins(dp(14), dp(2), dp(12), dp(2));
        card.addView(rule, thin);

        LinearLayout row = line(dp(48), 6), text = new LinearLayout(requireContext());
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(dp(24), dp(24));
        at.setMarginEnd(dp(16));
        row.addView(icon(picture), at);
        text.setOrientation(LinearLayout.VERTICAL);
        text.addView(words(title, 15, R.color.colorHeading, true));
        text.addView(words(about, 12, android.R.color.darker_gray, false));
        row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        at = new LinearLayout.LayoutParams(dp(14), dp(14));
        at.setMarginStart(dp(12));
        row.addView(icon(R.drawable.ic_arrow_right), at);
        row.setOnClickListener(v -> what.run());
        card.addView(row);
        return row;
    }

    private LinearLayout line(int height, int above) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundResource(R.drawable.settings_home_row_bg);
        row.setPadding(dp(14), dp(above), dp(12), dp(above));
        row.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, height));
        return row;
    }

    private TextView words(int text, int size, int colour, boolean bold) {
        TextView t = new TextView(requireContext());
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(ContextCompat.getColor(requireContext(), colour));
        if (bold) t.setTypeface(t.getTypeface(), Typeface.BOLD);
        return t;
    }

    private ImageView icon(int picture) {
        ImageView i = new ImageView(requireContext());
        i.setImageResource(picture);
        i.setImageTintList(ColorStateList.valueOf(ContextCompat.getColor(requireContext(), android.R.color.darker_gray)));
        return i;
    }

    /** Pale without a log to use it on; its arrow stays. */
    private static void enable(View row, boolean on) {
        row.setEnabled(on);
        for (int i = 0; i < 2; i++) ((ViewGroup) row).getChildAt(i).setAlpha(on ? 1 : 0.45f);
    }

    private int accent() {
        TypedValue v = new TypedValue();
        for (int attr : new int[]{com.google.android.material.R.attr.colorSecondary, androidx.appcompat.R.attr.colorAccent}) {
            if (requireContext().getTheme().resolveAttribute(attr, v, true)) return v.data;
        }
        return 0xFF33B5E5;
    }

    private int dp(int v) { return Math.round(v * getResources().getDisplayMetrics().density); }
}
