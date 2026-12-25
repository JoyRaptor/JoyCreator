package cc.joycreator.settings;

import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;
import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/**
 * "Settings backup": the choices saved to a file, a file looked into and used, everything as new, and the way back. Nothing is
 * changed before the sheet has said how much would be, and what was there can be put back.
 */
public final class SettingsFileSheet extends BottomSheetDialogFragment {

    private static final String TYPE = "application/json", TAG = "SettingsFile";

    private LinearLayout body;

    private final ActivityResultLauncher<Intent> save = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                Uri to = picked(r.getResultCode(), r.getData());
                if (to != null) write(to);
            });
    private final ActivityResultLauncher<Intent> open = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), r -> {
                Uri from = picked(r.getResultCode(), r.getData());
                if (from != null) look(from);
            });

    @Nullable private static Uri picked(int result, @Nullable Intent data) {
        return result == Activity.RESULT_OK && data != null ? data.getData() : null;
    }

    @NonNull @Override public Dialog onCreateDialog(@Nullable Bundle state) {
        BottomSheetDialog d = new BottomSheetDialog(requireContext());
        SheetKit.install(d, null);
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        return d;
    }

    @Nullable @Override
    public View onCreateView(@NonNull LayoutInflater in, @Nullable ViewGroup parent, @Nullable Bundle state) {
        body = new LinearLayout(requireContext());
        body.setId(R.id.settings_file_sheet);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, dp(16));
        home();
        return SheetKit.fitNavBar(body);
    }

    private void home() {
        body.removeAllViews();
        body.addView(SheetKit.header(requireContext(), getString(R.string.settings_file_title), null)
                .addTrailing(SheetKit.closeButton(requireContext(), this::dismiss)).view);
        row("save", R.string.settings_file_save, getString(R.string.settings_file_save_about), R.id.settings_file_save, this::askWhere);
        row("folder_open", R.string.settings_file_open, getString(R.string.settings_file_open_about), R.id.settings_file_open, this::askWhich);
        row("restart_alt", R.string.settings_file_fresh, getString(R.string.settings_file_fresh_about), R.id.settings_file_fresh,
                () -> offer(SettingsFile.fresh(), getString(R.string.settings_file_fresh)));
        SettingsFile before = SettingsFile.before(requireContext());
        if (before != null && !before.changes(requireContext()).isEmpty()) {
            row("undo", R.string.settings_file_back, getString(R.string.settings_file_back_about, when(before.made)), R.id.settings_file_back,
                    () -> offer(before, getString(R.string.settings_file_back)));
        }
        say(getString(R.string.settings_file_not_in_it), 12f, Studio.INK_FAINT, 10);
    }

    private void row(String icon, int title, CharSequence about, int id, Runnable does) {
        Context c = requireContext();
        SheetKit.Row r = SheetKit.row(c, icon, getString(title), false, SheetKit.Trail.CHEVRON, v -> does.run());
        r.view.setId(id);
        LinearLayout two = new LinearLayout(c);
        two.setOrientation(LinearLayout.VERTICAL);
        int at = r.view.indexOfChild(r.label);
        ViewGroup.LayoutParams lp = r.label.getLayoutParams();
        r.view.removeView(r.label);
        two.addView(r.label, new LinearLayout.LayoutParams(-1, -2));
        TextView t = words(about, SheetKit.DESC_SP, SheetKit.ROW_DESC);
        two.addView(t, new LinearLayout.LayoutParams(-1, -2));
        r.view.addView(two, at, lp);
        r.view.setPadding(dp(16), dp(9), dp(12), dp(9));
        r.view.setBackground(SheetKit.pillBackground(c, Studio.RAISED));
        SheetKit.label(r.view, getString(title) + ". " + about);
        body.addView(r.view);
    }

    private TextView words(CharSequence s, float sp, int colour) {
        TextView t = new TextView(requireContext());
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(colour);
        Type.body(t, Type.REGULAR);
        return t;
    }

    private void say(CharSequence s, float sp, int colour, int above) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(dp(28), dp(above), dp(28), 0);
        body.addView(words(s, sp, colour), p);
    }

    /** What it would change, before anything is. */
    private void offer(@NonNull SettingsFile f, @NonNull CharSequence title) {
        Context c = requireContext();
        Map<SettingsFile.Room, Integer> changes = f.changes(c);
        body.removeAllViews();
        body.addView(SheetKit.header(c, title, null).addTrailing(SheetKit.closeButton(c, this::home)).view);
        if (f.made > 0) say(getString(R.string.settings_file_made, when(f.made)), 13f, Studio.INK_DIM, 0);
        if (changes.isEmpty()) {
            say(getString(R.string.settings_file_same), 15f, Studio.INK, 8);
            return;
        }
        int all = 0;
        for (int n : changes.values()) all += n;
        say(getResources().getQuantityString(R.plurals.settings_file_changes, all, all), 15f, Studio.INK, 8);
        for (Map.Entry<SettingsFile.Room, Integer> e : changes.entrySet()) {
            say(getString(R.string.settings_file_change_line, getString(room(e.getKey())), e.getValue()), 13f, Studio.INK_DIM, 4);
        }
        say(getString(R.string.settings_file_way_back), 12f, Studio.INK_FAINT, 12);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(46));
        p.setMargins(dp(20), dp(16), dp(20), dp(4));
        TextView go = SheetKit.pillButton(c, getString(R.string.settings_file_use), true, v -> use(f));
        go.setId(R.id.settings_file_use);
        go.setGravity(Gravity.CENTER);
        body.addView(go, p);
    }

    private static int room(SettingsFile.Room r) {
        switch (r) {
            case CAPTURE: return R.string.settings_file_room_capture;
            case HOVER: return R.string.settings_file_room_hover;
            case STUDIO: return R.string.settings_file_room_studio;
            case JOYBOT: return R.string.settings_file_room_joybot;
            case HOME: return R.string.settings_file_room_home;
            default: return R.string.settings_file_room_app;
        }
    }

    private String when(long at) {
        Date d = new Date(at);
        return DateFormat.getMediumDateFormat(requireContext()).format(d) + ", " + DateFormat.getTimeFormat(requireContext()).format(d);
    }

    // ── the files ───────────────────────────────────────────────────────

    private void askWhere() {
        String day = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        ask(save, new Intent(Intent.ACTION_CREATE_DOCUMENT).putExtra(Intent.EXTRA_TITLE, "Joy Creator settings " + day + ".json"));
    }

    private void askWhich() {
        // Some file apps call it plain text, or nothing at all: the sheet itself says when it is no settings file.
        ask(open, new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{TYPE, "text/*", "application/octet-stream"}));
    }

    private void ask(ActivityResultLauncher<Intent> by, Intent i) {
        try {
            by.launch(i.addCategory(Intent.CATEGORY_OPENABLE).setType(TYPE));
        } catch (ActivityNotFoundException e) {
            JoyToast.error(requireContext(), R.string.settings_file_no_picker, JoyToast.LENGTH_LONG).show();
        }
    }

    @VisibleForTesting void write(@NonNull Uri to) {
        Context c = requireContext();
        try (OutputStream out = c.getContentResolver().openOutputStream(to, "wt")) {
            if (out == null) throw new IOException("no way to write there");
            out.write(SettingsFile.now(c).bytes());
        } catch (IOException | RuntimeException e) {      // a file app may throw anything
            FLog.w(TAG, "The settings were not saved", e);
            JoyToast.error(c, R.string.settings_file_not_saved, JoyToast.LENGTH_LONG).show();
            return;
        }
        JoyToast.done(c, R.string.settings_file_saved, JoyToast.LENGTH_SHORT).show();
        dismissAllowingStateLoss();
    }

    @VisibleForTesting void look(@NonNull Uri from) {
        Context c = requireContext();
        SettingsFile f = null;
        try (InputStream in = c.getContentResolver().openInputStream(from)) {
            if (in != null) f = SettingsFile.read(c, in);
        } catch (IOException | RuntimeException e) {
            FLog.w(TAG, "The file could not be read", e);
        }
        if (f == null) JoyToast.error(c, R.string.settings_file_not_one, JoyToast.LENGTH_LONG).show();
        else offer(f, getString(R.string.settings_file_open));
    }

    private void use(SettingsFile f) {
        Context c = requireContext();
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        if (p.isRecordingInProgress() || p.isScreenRecordingInProgress()
                || p.sharedPreferences.getLong(com.fadcam.Constants.PREF_RECORDING_PAUSE_STARTED_AT, 0) > 0) {
            JoyToast.warn(c, R.string.settings_file_take, JoyToast.LENGTH_LONG).show();
            return;
        }
        try {
            f.use(c);
        } catch (IOException e) {
            FLog.w(TAG, "The settings were not changed", e);
            JoyToast.error(c, R.string.settings_file_not_used, JoyToast.LENGTH_LONG).show();
            return;
        }
        Activity a = requireActivity();
        dismissAllowingStateLoss();
        getParentFragmentManager().executePendingTransactions();
        a.recreate();
        JoyToast.done(c, R.string.settings_file_used, JoyToast.LENGTH_LONG).show();
    }

    private int dp(float v) {
        return SheetKit.dp(requireContext(), v);
    }
}
