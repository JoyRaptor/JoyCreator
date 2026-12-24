package com.fadcam.ui.livepage;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationManagerCompat;
import androidx.fragment.app.Fragment;

import com.fadcam.BuildConfig;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.NotificationSettingsFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/** The notice a phone shows while the camera films, standing at the top as it will look (FR1-f). */
public final class NoticePageFragment extends Fragment {
    private static final String[] STYLES = {SharedPreferencesManager.NOTIFICATION_PRESET_DEFAULT,
            SharedPreferencesManager.NOTIFICATION_PRESET_CUSTOM, SharedPreferencesManager.NOTIFICATION_PRESET_SYSTEM_UPDATE,
            SharedPreferencesManager.NOTIFICATION_PRESET_DOWNLOADING, SharedPreferencesManager.NOTIFICATION_PRESET_SYNCING};

    private SharedPreferencesManager prefs;
    private LivePage page;
    private TextView title, text, stop, off;
    private ImageView mark;
    private View card, allow;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        page = new LivePage(c, getString(R.string.notice_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.notice_page);
        picture(c);
        choices(c);
        return page;
    }

    @Override public void onResume() {
        super.onResume();
        show();
        page.refresh();
    }

    // ── the picture ─────────────────────────────────────────────────────────

    private void picture(Context c) {
        page.stage.setBackgroundColor(Studio.PANEL);
        LinearLayout all = new LinearLayout(c);
        all.setOrientation(LinearLayout.VERTICAL);
        all.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout n = new LinearLayout(c);
        n.setId(R.id.notice_page_card);
        n.setOrientation(LinearLayout.VERTICAL);
        n.setPadding(dp(16), dp(13), dp(16), dp(13));
        GradientDrawable g = new GradientDrawable();
        g.setColor(Studio.PRESSED);
        g.setCornerRadius(dp(22));
        n.setBackground(g);
        card = n;

        LinearLayout top = new LinearLayout(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        mark = new ImageView(c);
        mark.setImageTintList(android.content.res.ColorStateList.valueOf(Studio.INK));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        top.addView(mark, new LinearLayout.LayoutParams(dp(16), dp(16)));
        TextView who = words(c, 12, Studio.INK_DIM, Type.MEDIUM);
        who.setText(getString(R.string.notice_page_who, getString(R.string.app_name)));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(-2, -2);
        wp.setMarginStart(dp(8));
        top.addView(who, wp);
        n.addView(top);
        title = words(c, 15, Studio.INK, Type.BOLD);
        title.setId(R.id.notice_page_card_title);
        text = words(c, 13.5f, Studio.LABEL, Type.REGULAR);
        text.setId(R.id.notice_page_card_text);
        n.addView(title, under(9));
        n.addView(text, under(3));
        stop = words(c, 13.5f, Studio.ARMED, Type.BOLD);
        stop.setId(R.id.notice_page_card_stop);
        stop.setText(R.string.button_stop);
        n.addView(stop, under(13));
        all.addView(n, new LinearLayout.LayoutParams(-1, -2));

        off = LivePage.glass(c, getString(R.string.notice_page_off), false);
        off.setId(R.id.notice_page_off);
        all.addView(off, under(12));
        allow = SheetKit.pillButton(c, getString(R.string.notice_page_allow), true, v -> android());
        allow.setId(R.id.notice_page_allow);
        all.addView(allow, under(8));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        lp.setMargins(dp(14), dp(8), dp(14), dp(8));
        page.stage.addView(all, lp);
    }

    private int dp(float v) { return SheetKit.dp(requireContext(), v); }

    private LinearLayout.LayoutParams under(float gap) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(gap);
        return lp;
    }

    private static TextView words(Context c, float sp, int colour, int weight) {
        TextView t = new TextView(c);
        t.setTextSize(sp);
        t.setTextColor(colour);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        Type.body(t, weight);
        return t;
    }

    /** The same words, mark and button the recorder gives Android. */
    private void show() {
        String t = prefs.getNotificationTitle(), x = prefs.getNotificationText(false);
        title.setText(t != null ? t : getString(R.string.notification_video_recording));
        text.setText(x != null ? x : getString(R.string.notification_video_recording_progress_description));
        stop.setVisibility(prefs.isNotificationStopButtonHidden() ? View.GONE : View.VISIBLE);
        String style = prefs.getNotificationPreset();
        mark.setImageResource(SharedPreferencesManager.NOTIFICATION_PRESET_SYNCING.equals(style) ? android.R.drawable.stat_notify_sync
                : SharedPreferencesManager.NOTIFICATION_PRESET_SYSTEM_UPDATE.equals(style) || SharedPreferencesManager.NOTIFICATION_PRESET_DOWNLOADING.equals(style)
                ? android.R.drawable.stat_sys_download : R.drawable.ic_notification_icon);
        boolean shown = NotificationManagerCompat.from(requireContext()).areNotificationsEnabled();
        card.setAlpha(shown ? 1f : 0.35f);
        off.setVisibility(shown ? View.GONE : View.VISIBLE);
        allow.setVisibility(shown ? View.GONE : View.VISIBLE);
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private void choices(Context c) {
        if (!BuildConfig.PLAY_BUILD) {          // the Play build always shows the honest notice with its Stop button (11-15)
            Choice style = new Choice("notifications", getString(R.string.notice_page_style), () -> name(prefs.getNotificationPreset()), this::style)
                    .id(R.id.notice_page_style);
            page.row(style);
            page.row(Choice.tick("stop_circle", getString(R.string.notice_page_stop), "", () -> !prefs.isNotificationStopButtonHidden(), on -> {
                prefs.setNotificationStopButtonHidden(!on);
                show();
            }).id(R.id.notice_page_stop));
            page.open(style);
        }
        View more = SheetKit.pillButton(c, getString(R.string.notice_page_android), false, v -> android());
        more.setId(R.id.notice_page_android);
        page.foot(more);
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new NotificationSettingsFragment(), "NotificationSettingsFragment")));
    }

    private String name(String style) {
        return getString(SharedPreferencesManager.NOTIFICATION_PRESET_SYSTEM_UPDATE.equals(style) ? R.string.notification_preset_system_update
                : SharedPreferencesManager.NOTIFICATION_PRESET_DOWNLOADING.equals(style) ? R.string.notification_preset_downloading
                : SharedPreferencesManager.NOTIFICATION_PRESET_SYNCING.equals(style) ? R.string.notification_preset_syncing
                : SharedPreferencesManager.NOTIFICATION_PRESET_CUSTOM.equals(style) ? R.string.notice_page_own : R.string.notice_page_plain);
    }

    private void style(Body b) {
        String now = prefs.getNotificationPreset();
        List<String> names = new ArrayList<>();
        for (String s : STYLES) names.add(name(s));
        b.chips(names, Math.max(0, Arrays.asList(STYLES).indexOf(now)), i -> {
            prefs.setNotificationPreset(STYLES[i]);
            show();
        });
        if (SharedPreferencesManager.NOTIFICATION_PRESET_CUSTOM.equals(now)) {
            b.put(line(b.context(), R.id.notice_page_own_title, R.string.notice_page_own_title, prefs.getCustomNotificationTitle(),
                    words -> {
                        prefs.setCustomNotificationTitle(words);
                        show();
                    }));
            b.put(line(b.context(), R.id.notice_page_own_text, R.string.notice_page_own_text, prefs.getCustomNotificationText(),
                    words -> {
                        prefs.setCustomNotificationText(words);
                        show();
                    }));
        }
        b.say(getString(SharedPreferencesManager.NOTIFICATION_PRESET_DEFAULT.equals(now) ? R.string.notice_page_plain_hint : R.string.notice_page_other_hint));
    }

    /** A line to type in; {@code keep} hears every letter. */
    static EditText line(Context c, int id, int hint, @Nullable String now, Consumer<String> keep) {
        EditText t = new EditText(c);
        t.setId(id);
        t.setText(now);
        t.setHint(hint);
        t.setTextColor(Studio.INK);
        t.setHintTextColor(Studio.INK_FAINT);
        t.setTextSize(15);
        Type.body(t, Type.REGULAR);
        t.setSingleLine(true);
        t.setPadding(SheetKit.dp(c, 14), SheetKit.dp(c, 11), SheetKit.dp(c, 14), SheetKit.dp(c, 11));
        t.setBackground(SheetKit.pillBackground(c, Studio.SUNK));
        t.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int n, int m) { }
            @Override public void onTextChanged(CharSequence s, int a, int n, int m) { }
            @Override public void afterTextChanged(Editable e) {
                keep.accept(e.toString());
            }
        });
        return t;
    }

    /** Android's own page for this app's notices: allowed or not, sound, and the rest. */
    private void android() {
        Context c = requireContext();
        try {
            startActivity(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                    ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.getPackageName())
                    : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.getPackageName(), null)));
        } catch (RuntimeException e) {
            com.fadcam.FLog.w("NoticePage", "Android has no such page here", e);
        }
    }
}
