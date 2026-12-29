package com.fadcam.ui.settingshub;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import com.fadcam.Constants;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.ai.joybot.JoybotLanguage;
import com.fadcam.ui.faditor.ai.joybot.JoybotLanguageWords;
import com.fadcam.ui.lobby.RecentSlots;
import com.fadcam.ui.lobby.RecentsPrefs;
import com.fadcam.ui.lobby.hero.HeroPick;
import com.fadcam.ui.lobby.hero.HeroPrefs;

import cc.joycreator.ask.ChoiceSheet;
import cc.joycreator.handoff.Handoff;

/**
 * The rows that ask one thing on a sheet and need no page: on or off, or one of a few. The hub's own words beside each row follow by
 * themselves: it listens for preference changes.
 */
final class SettingsSwitchSheets {

    /** The classic screen's key for this switch (it has no constant of its own). */
    static final String KEY_AUTO_UPDATE = "auto_update_check_enabled";

    private SettingsSwitchSheets() {}

    static void showIntro(@NonNull Fragment host) {
        Context c = host.requireContext();
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(c);
        new ChoiceSheet(c, c.getString(R.string.setting_onboarding_title), c.getString(R.string.note_onboarding)).tick(prefs.isShowOnboarding(), on -> {
            // Turning it on also clears the first-install mark, so the intro really runs again.
            if (on) prefs.sharedPreferences.edit().putBoolean(Constants.FIRST_INSTALL_CHECKED_KEY, false).apply();
            prefs.setShowOnboarding(on);
        });
    }

    static void updateCheck(@NonNull Fragment host) {
        Context c = host.requireContext();
        SharedPreferences kept = SharedPreferencesManager.getInstance(c).sharedPreferences;
        new ChoiceSheet(c, c.getString(R.string.setting_auto_update_check_title), c.getString(R.string.note_auto_update_check))
                .tick(kept.getBoolean(KEY_AUTO_UPDATE, false), on -> kept.edit().putBoolean(KEY_AUTO_UPDATE, on).apply());
    }

    /** P074: the language Joybot's chat answers in. Automatic (the phone's) first, then every language it offers. */
    static void joybotLanguage(@NonNull Fragment host) {
        Context c = host.requireContext(), app = c.getApplicationContext();
        ChoiceSheet ask = new ChoiceSheet(c, c.getString(R.string.settingshub_joybot_language), c.getString(R.string.settingshub_joybot_language_desc))
                .now(JoybotLanguage.choice(app));
        for (String tag : JoybotLanguageWords.choices()) {
            ask.row(tag, joybotLanguageName(c, tag), JoybotLanguageWords.AUTO.equals(tag) ? c.getString(R.string.settingshub_joybot_language_auto_hint) : null);
        }
        ask.pick(tag -> JoybotLanguage.setChoice(app, tag));
    }

    /** A choice in words: the language's own name, or "Automatic (Español)" naming what the phone gives. */
    @NonNull
    static String joybotLanguageName(@NonNull Context c, @NonNull String tag) {
        if (!JoybotLanguageWords.AUTO.equals(tag)) {
            String own = JoybotLanguageWords.ownName(tag);
            if (own != null) return own;
        }
        String now = JoybotLanguageWords.resolve(
                JoybotLanguageWords.AUTO, java.util.Locale.getDefault().toLanguageTag());
        return c.getString(R.string.settingshub_joybot_language_auto,
                JoybotLanguageWords.ownName(now));
    }

    /** FX-1's switch: its own preference file, which the hub also listens to. */
    static void handoff(@NonNull Fragment host) {
        Context c = host.requireContext(), app = c.getApplicationContext();
        new ChoiceSheet(c, c.getString(R.string.settingshub_handoff), c.getString(R.string.settingshub_handoff_desc))
                .tick(Handoff.enabled(app), on -> Handoff.setEnabled(app, on));
    }

    /**
     * HERO-1: what the lobby's big card plays. Sharp (the default): each room's own clip at the card's real size; Classic:
     * the lobby as it was before 12-05 (the small moving sheets and the slow drift); Still: never moves.
     */
    static void lobbyPictures(@NonNull Fragment host) {
        Context c = host.requireContext(), app = c.getApplicationContext();
        ChoiceSheet ask = new ChoiceSheet(c, c.getString(R.string.settingshub_lobby_pictures), c.getString(R.string.settingshub_lobby_pictures_desc))
                .now(HeroPrefs.mode(app).name());
        for (HeroPick.Mode m : HeroPick.Mode.values()) ask.row(m.name(), c.getString(lobbyPicturesName(m)), c.getString(lobbyPicturesHint(m)));
        ask.pick(key -> HeroPrefs.setMode(app, HeroPick.mode(key)));
    }

    static int lobbyPicturesName(@NonNull HeroPick.Mode m) {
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
        Context c = host.requireContext(), app = c.getApplicationContext();
        ChoiceSheet ask = new ChoiceSheet(c, c.getString(R.string.settingshub_lobby_recents), c.getString(R.string.settingshub_lobby_recents_desc))
                .now(RecentsPrefs.mode(app).name());
        for (RecentSlots.Mode m : RecentSlots.Mode.values()) {
            ask.row(m.name(), c.getString(lobbyRecentsName(m)), c.getString(m == RecentSlots.Mode.NEWEST
                    ? R.string.settingshub_lobby_recents_newest_hint : R.string.settingshub_lobby_recents_per_kind_hint));
        }
        ask.pick(key -> RecentsPrefs.setMode(app, RecentSlots.mode(key)));
    }

    static int lobbyRecentsName(@NonNull RecentSlots.Mode m) {
        return m == RecentSlots.Mode.NEWEST
                ? R.string.settingshub_lobby_recents_newest : R.string.settingshub_lobby_recents_per_kind;
    }

    private static int lobbyPicturesHint(@NonNull HeroPick.Mode m) {
        switch (m) {
            case CLASSIC: return R.string.settingshub_lobby_pictures_classic_hint;
            case STILL: return R.string.settingshub_lobby_pictures_still_hint;
            default: return R.string.settingshub_lobby_pictures_sharp_hint;
        }
    }
}
