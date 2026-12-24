package com.fadcam.ui.livepage;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.fadcam.BuildConfig;
import com.fadcam.Constants;
import com.fadcam.FLog;
import com.fadcam.MainActivity;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.shortcuts.AppIcon;
import com.fadcam.ui.AppearanceSettingsFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.theme.ThemeChoices;
import com.fadcam.ui.theme.ThemeColors;
import com.fadcam.ui.theme.ThemeLibrary;
import com.fadcam.ui.theme.ThemePackRuntime;
import com.fadcam.ui.theme.ThemePickerItems;
import com.fadcam.ui.theme.ThemeShelf;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** "Appearance": the app in the theme's colours and its icon on the home screen, over what sets them (FR1-pages). */
public final class LookPageFragment extends Fragment {
    /** The app's languages, as they are saved. Each is named in itself: whoever is lost in another one can read their own. */
    private static final String[] LANGUAGES = {"en", "zh", "ar", "fr", "tr", "ps", "in", "it", "el", "de", "es", "et", "ru"};
    /** {@link MainActivity} shows this page again after the restart a theme or language needs. */
    private static final String AGAIN = "reopen_appearance_after_theme", OPEN = "look_page_open";

    private LivePage page;
    private ThemeLook look;
    private SharedPreferences prefs;
    @Nullable private ThemeShelf packs;
    private Choice theme, language, icon;
    /** Which choice stood open, for after the restart. */
    private String open = "theme";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c).sharedPreferences;
        if (state != null) open = state.getString(OPEN, open);
        page = new LivePage(c, getString(R.string.settings_appearance_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.look_page);
        look = new ThemeLook(c, false);
        look.setId(R.id.look_page_look);
        page.stage.addView(look);
        choices(c);
        packs(c.getApplicationContext());
        return page;
    }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(OPEN, open);
    }

    @Override public void onResume() {
        super.onResume();
        show();
    }

    private void show() {
        if (page == null || !isAdded()) return;
        look.show(colours());
        AppIcon i = AppIcon.now(requireContext());
        CharSequence under = i.label(requireContext());
        look.home(i.picture, under);
        SheetKit.label(look, getString(R.string.look_page_look, themeName(), under.toString().trim().isEmpty() ? getString(i.name) : under));
        page.refresh();
    }

    /** Theme packs are read from the Joy Creator folder, away from the screen. */
    private void packs(Context app) {
        View root = page;
        new Thread(() -> {
            try {
                ThemeShelf got = ThemeLibrary.load(app);
                root.post(() -> {
                    packs = got;
                    show();
                });
            } catch (RuntimeException e) {
                FLog.w("LookPage", "theme packs not read", e);
            }
        }, "ThemePacks").start();
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private void choices(Context c) {
        theme = new Choice("palette", getString(R.string.look_page_theme), this::themeName, b -> {
            open = "theme";
            themes(b);
        }).id(R.id.look_page_theme);
        icon = new Choice("apps", getString(R.string.look_page_icon), () -> getString(AppIcon.now(requireContext()).name), b -> {
            open = "icon";
            icons(b);
        }).id(R.id.look_page_icon).shown(() -> !BuildConfig.PLAY_BUILD);     // the Play build has no disguises (SHOW-1)
        language = new Choice("language", getString(R.string.look_page_language), () -> own(language()), b -> {
            open = "language";
            languages(b);
        }).id(R.id.look_page_language);
        page.row(theme);
        page.row(icon);
        page.row(language);
        page.open("language".equals(open) ? language : "icon".equals(open) && !BuildConfig.PLAY_BUILD ? icon : theme);
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new AppearanceSettingsFragment(), "AppearanceSettingsFragment")));
    }

    private String saved() {
        return ThemeChoices.migrate(prefs.getString(Constants.PREF_APP_THEME, Constants.DEFAULT_APP_THEME));
    }

    private String themeName() {
        return AppearanceSettingsFragment.themeLabel(requireContext(), saved());
    }

    private ThemeColors colours() {
        String now = saved();
        ThemeColors pack = ThemeChoices.isPack(now) ? ThemePackRuntime.active() : null;
        return pack != null ? pack : ThemeChoices.DARK.equals(now) ? ThemeColors.DARK : ThemeColors.JOY;
    }

    private void themes(Body b) {
        Context c = b.context();
        String now = saved();
        LinearLayout line = new LinearLayout(c);
        line.addView(card(c, ThemeColors.JOY, getString(R.string.theme_joycreator), ThemeChoices.JOY.equals(now), () -> theme(ThemeChoices.JOY)));
        line.addView(card(c, ThemeColors.DARK, getString(R.string.theme_fadednight), ThemeChoices.DARK.equals(now), () -> theme(ThemeChoices.DARK)));
        if (packs != null) {
            for (ThemeShelf.Item t : packs.themes) {
                line.addView(card(c, t.spec.colors, t.spec.name, t.choice().equals(now), () -> {
                    ThemePackRuntime.choose(requireContext(), t);       // its colours are kept beside the choice
                    theme(t.choice());
                }));
            }
        }
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(line);
        b.put(scroll);
        b.say(getString(R.string.look_page_theme_hint));
        if (packs == null) return;
        for (ThemeShelf.Refused r : packs.refused) {
            b.say(getString(R.string.theme_refused_title, r.label, r.pack) + ". " + ThemePickerItems.reason(c, r.why));
        }
    }

    private View card(Context c, ThemeColors colours, CharSequence name, boolean on, Runnable pick) {
        ThemeLook small = new ThemeLook(c, true);
        small.show(colours);
        return card(c, small, 62, 96, name, on, pick);
    }

    /** A picture over its name; the chosen one ringed. */
    private View card(Context c, View picture, int wide, int tall, CharSequence name, boolean on, Runnable pick) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        int p = SheetKit.dp(c, 8);
        box.setPadding(p, p, p, p);
        box.addView(picture, new LinearLayout.LayoutParams(SheetKit.dp(c, wide), SheetKit.dp(c, tall)));
        TextView t = new TextView(c);
        t.setText(name);
        t.setTextSize(11.5f);
        t.setTextColor(on ? Studio.ARMED : Studio.INK_DIM);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setMaxWidth(SheetKit.dp(c, 96));
        Type.body(t, on ? Type.BOLD : Type.MEDIUM);
        t.setPadding(0, SheetKit.dp(c, 5), 0, 0);
        box.addView(t, new LinearLayout.LayoutParams(-2, -2));
        LivePage.chosen(box, on);
        SheetKit.label(box, name);
        SheetKit.press(box);
        box.setOnClickListener(v -> {
            if (!on) pick.run();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginEnd(SheetKit.dp(c, 6));
        box.setLayoutParams(lp);
        return box;
    }

    /** A theme needs the screens made anew: the app does that, and comes back here. */
    private void theme(String id) {
        prefs.edit().putString(Constants.PREF_APP_THEME, id).putBoolean(AGAIN, true).apply();
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).applyThemeFromSettings(id);
    }

    private void icons(Body b) {
        Context c = b.context();
        AppIcon now = AppIcon.now(c);
        LinearLayout line = new LinearLayout(c);
        for (AppIcon i : AppIcon.offered(c)) {
            ImageView v = new ImageView(c);
            v.setImageResource(i.picture);
            LivePage.round(v);
            line.addView(card(c, v, 52, 52, getString(i.name), i == now, () -> {
                i.use(c);
                show();
            }));
        }
        HorizontalScrollView scroll = new HorizontalScrollView(c);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(line);
        b.put(scroll);
        b.say(getString(R.string.look_page_icon_hint));
    }

    private String language() {
        String now = SharedPreferencesManager.getInstance(requireContext()).getLanguage();
        return Arrays.asList(LANGUAGES).contains(now) ? now : "en";
    }

    private static String own(String code) {
        Locale l = new Locale(code);
        String n = l.getDisplayLanguage(l);
        return n.isEmpty() ? code : n.substring(0, 1).toUpperCase(l) + n.substring(1);
    }

    private void languages(Body b) {
        List<String> names = new ArrayList<>();
        for (String l : LANGUAGES) names.add(own(l));
        b.chips(names, Arrays.asList(LANGUAGES).indexOf(language()), i -> {
            if (LANGUAGES[i].equals(language())) return;
            prefs.edit().putString(Constants.LANGUAGE_KEY, LANGUAGES[i]).putBoolean(AGAIN, true).apply();
            // After this touch is over: the screen it is on goes away.
            page.post(() -> {
                if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).applyLanguage(LANGUAGES[i]);
            });
        });
        b.say(getString(R.string.look_page_language_hint));
    }
}
