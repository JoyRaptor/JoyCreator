package com.fadcam.ui.settingshub;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.picker.PickerBottomSheetFragment;

import java.util.ArrayList;

/**
 * The rows that open a one-switch sheet rather than a screen (FX-1's Hand-off animation joined
 * the classic two). The classic rows that open a one-switch sheet rather than a screen: Show the intro and Check
 * for updates. The same sheet, keys, words and side effects as {@code SettingsHomeFragment}'s
 * {@code showOnboardingSwitchSheet} and {@code showAutoUpdateSwitchSheet}. The hub's row values
 * follow by themselves: it listens for preference changes. Both sheets show Joy Creator's
 * JoybotSwitch rather than FadCam's avatar (the hub is the first screen to carry it).
 */
final class SettingsSwitchSheets {

    /** The classic screen's key for this switch (it has no constant of its own). */
    static final String KEY_AUTO_UPDATE = "auto_update_check_enabled";

    private SettingsSwitchSheets() {}

    static void showIntro(@NonNull Fragment host) {
        final String resultKey = "picker_result_onboarding";
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(host.requireContext());
        host.getParentFragmentManager().setFragmentResultListener(resultKey, host, (k, b) -> {
            if (!b.containsKey(PickerBottomSheetFragment.BUNDLE_SWITCH_STATE)) return;
            boolean state = b.getBoolean(PickerBottomSheetFragment.BUNDLE_SWITCH_STATE);
            // Turning it on also clears the first-install mark, so the intro really runs again.
            if (state) prefs.sharedPreferences.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, false).apply();
            prefs.setShowOnboarding(state);
        });
        String title = host.getString(R.string.setting_onboarding_title);
        PickerBottomSheetFragment.newInstanceWithSwitch(title, new ArrayList<>(), null, resultKey,
                host.getString(R.string.note_onboarding), title, prefs.isShowOnboarding())
                .show(host.getParentFragmentManager(), "onboarding_switch_sheet");
    }

    static void updateCheck(@NonNull Fragment host) {
        final String resultKey = "picker_result_auto_update";
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(host.requireContext());
        host.getParentFragmentManager().setFragmentResultListener(resultKey, host, (k, b) -> {
            if (!b.containsKey(PickerBottomSheetFragment.BUNDLE_SWITCH_STATE)) return;
            prefs.sharedPreferences.edit()
                    .putBoolean(KEY_AUTO_UPDATE, b.getBoolean(PickerBottomSheetFragment.BUNDLE_SWITCH_STATE))
                    .apply();
        });
        String title = host.getString(R.string.setting_auto_update_check_title);
        PickerBottomSheetFragment.newInstanceWithSwitch(title, new ArrayList<>(), null, resultKey,
                host.getString(R.string.note_auto_update_check), title,
                prefs.sharedPreferences.getBoolean(KEY_AUTO_UPDATE, false))
                .show(host.getParentFragmentManager(), "auto_update_switch_sheet");
    }

    /** P074: the language Joybot's chat answers in. Automatic (the phone's) first, then every language it offers. */
    static void joybotLanguage(@NonNull Fragment host) {
        final String resultKey = "picker_result_joybot_language";
        android.content.Context app = host.requireContext().getApplicationContext();
        host.getParentFragmentManager().setFragmentResultListener(resultKey, host, (k, b) -> {
            String id = b.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (id != null) com.fadcam.ui.faditor.ai.joybot.JoybotLanguage.setChoice(app, id);
        });
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        for (String tag : com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords.choices()) {
            items.add(new com.fadcam.ui.picker.OptionItem(tag, joybotLanguageName(app, tag),
                    com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords.AUTO.equals(tag)
                            ? host.getString(R.string.settingshub_joybot_language_auto_hint) : null));
        }
        PickerBottomSheetFragment.newInstance(host.getString(R.string.settingshub_joybot_language), items,
                com.fadcam.ui.faditor.ai.joybot.JoybotLanguage.choice(app), resultKey,
                host.getString(R.string.settingshub_joybot_language_desc))
                .show(host.getParentFragmentManager(), "joybot_language_sheet");
    }

    /** A choice in words: the language's own name, or "Automatic (Español)" naming what the phone gives. */
    @NonNull
    static String joybotLanguageName(@NonNull android.content.Context c, @NonNull String tag) {
        if (!com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords.AUTO.equals(tag)) {
            String own = com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords.ownName(tag);
            if (own != null) return own;
        }
        String now = com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords.resolve(
                com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords.AUTO, java.util.Locale.getDefault().toLanguageTag());
        return c.getString(R.string.settingshub_joybot_language_auto,
                com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords.ownName(now));
    }

    /** FX-1's switch: its own preference file, which the hub also listens to. */
    static void handoff(@NonNull Fragment host) {
        final String resultKey = "picker_result_handoff";
        android.content.Context app = host.requireContext().getApplicationContext();
        host.getParentFragmentManager().setFragmentResultListener(resultKey, host, (k, b) -> {
            if (!b.containsKey(PickerBottomSheetFragment.BUNDLE_SWITCH_STATE)) return;
            cc.joycreator.handoff.Handoff.setEnabled(app, b.getBoolean(PickerBottomSheetFragment.BUNDLE_SWITCH_STATE));
        });
        String title = host.getString(R.string.settingshub_handoff);
        PickerBottomSheetFragment.newInstanceWithSwitch(title, new ArrayList<>(), null, resultKey,
                host.getString(R.string.settingshub_handoff_desc), title, cc.joycreator.handoff.Handoff.enabled(app))
                .show(host.getParentFragmentManager(), "handoff_switch_sheet");
    }

    /**
     * HERO-1: what the lobby's big card plays. Sharp (the default): each room's own clip at the card's real size; Classic:
     * the lobby as it was before 12-05 (the small moving sheets and the slow drift); Still: never moves.
     */
    static void lobbyPictures(@NonNull Fragment host) {
        final String resultKey = "picker_result_lobby_pictures";
        android.content.Context app = host.requireContext().getApplicationContext();
        host.getParentFragmentManager().setFragmentResultListener(resultKey, host, (k, b) -> {
            String id = b.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (id != null) com.fadcam.ui.lobby.hero.HeroPrefs.setMode(app, com.fadcam.ui.lobby.hero.HeroPick.mode(id));
        });
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        for (com.fadcam.ui.lobby.hero.HeroPick.Mode m : com.fadcam.ui.lobby.hero.HeroPick.Mode.values()) {
            items.add(new com.fadcam.ui.picker.OptionItem(m.name(), host.getString(lobbyPicturesName(m)),
                    host.getString(lobbyPicturesHint(m))));
        }
        PickerBottomSheetFragment.newInstance(host.getString(R.string.settingshub_lobby_pictures), items,
                com.fadcam.ui.lobby.hero.HeroPrefs.mode(app).name(), resultKey,
                host.getString(R.string.settingshub_lobby_pictures_desc))
                .show(host.getParentFragmentManager(), "lobby_pictures_sheet");
    }

    static int lobbyPicturesName(@NonNull com.fadcam.ui.lobby.hero.HeroPick.Mode m) {
        switch (m) {
            case CLASSIC: return R.string.settingshub_lobby_pictures_classic;
            case STILL: return R.string.settingshub_lobby_pictures_still;
            default: return R.string.settingshub_lobby_pictures_sharp;
        }
    }

    /**
     * DOOR-2 DR2-c: how the lobby's Recent work row is filled. One of each kind (the default) gives the newest sheet,
     * character, look, drawing and project a card; Newest ten is the row as it was before 12-09.
     */
    static void lobbyRecents(@NonNull Fragment host) {
        final String resultKey = "picker_result_lobby_recents";
        android.content.Context app = host.requireContext().getApplicationContext();
        host.getParentFragmentManager().setFragmentResultListener(resultKey, host, (k, b) -> {
            String id = b.getString(PickerBottomSheetFragment.BUNDLE_SELECTED_ID);
            if (id != null) com.fadcam.ui.lobby.RecentsPrefs.setMode(app, com.fadcam.ui.lobby.RecentSlots.mode(id));
        });
        ArrayList<com.fadcam.ui.picker.OptionItem> items = new ArrayList<>();
        for (com.fadcam.ui.lobby.RecentSlots.Mode m : com.fadcam.ui.lobby.RecentSlots.Mode.values()) {
            items.add(new com.fadcam.ui.picker.OptionItem(m.name(), host.getString(lobbyRecentsName(m)),
                    host.getString(m == com.fadcam.ui.lobby.RecentSlots.Mode.NEWEST
                            ? R.string.settingshub_lobby_recents_newest_hint : R.string.settingshub_lobby_recents_per_kind_hint)));
        }
        PickerBottomSheetFragment.newInstance(host.getString(R.string.settingshub_lobby_recents), items,
                com.fadcam.ui.lobby.RecentsPrefs.mode(app).name(), resultKey,
                host.getString(R.string.settingshub_lobby_recents_desc))
                .show(host.getParentFragmentManager(), "lobby_recents_sheet");
    }

    static int lobbyRecentsName(@NonNull com.fadcam.ui.lobby.RecentSlots.Mode m) {
        return m == com.fadcam.ui.lobby.RecentSlots.Mode.NEWEST
                ? R.string.settingshub_lobby_recents_newest : R.string.settingshub_lobby_recents_per_kind;
    }

    private static int lobbyPicturesHint(@NonNull com.fadcam.ui.lobby.hero.HeroPick.Mode m) {
        switch (m) {
            case CLASSIC: return R.string.settingshub_lobby_pictures_classic_hint;
            case STILL: return R.string.settingshub_lobby_pictures_still_hint;
            default: return R.string.settingshub_lobby_pictures_sharp_hint;
        }
    }
}
