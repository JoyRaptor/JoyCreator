package com.fadcam.ui.settingshub;

import android.content.Context;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;

import java.util.ArrayList;
import java.util.List;

/**
 * The hub's rows for screens outside it (NAV_SPEC P6: rooms LINK, never copy). The lobby's search
 * palette and floor fan read the very rows the hub shows, in the user's language, and open one
 * exactly as the hub's own row does, so a setting found from the lobby can never go somewhere the
 * hub would not.
 */
public final class SettingsLinks {

    /** One row as another screen sees it. */
    public static final class Link {
        @NonNull public final SettingsKey key;
        @NonNull public final String title, summary, section, names, glyph;
        /** ICON-1: the drawable shown instead of the glyph (a room's art, Joybot's face), or 0. */
        @DrawableRes public final int art;

        Link(@NonNull SettingsKey key, @NonNull String title, @NonNull String summary,
             @NonNull String section, @NonNull String names, @NonNull String glyph, @DrawableRes int art) {
            this.key = key;
            this.title = title;
            this.summary = summary;
            this.section = section;
            this.names = names;
            this.glyph = glyph;
            this.art = art;
        }
    }

    private SettingsLinks() {}

    /** Every row the hub shows on this device, in its order (rows on the launch list are left out, as in the hub). */
    @NonNull
    public static List<Link> rows(@NonNull Context c) {
        List<List<SettingsKey>> shown = SettingsCatalog.shown(c);
        List<Link> out = new ArrayList<>();
        for (int s = 0; s < shown.size(); s++) {
            String section = c.getString(SettingsCatalog.SECTIONS.get(s).title);
            for (SettingsKey k : shown.get(s)) {
                SettingsCatalog.Row r = SettingsCatalog.row(k);
                out.add(new Link(k, c.getString(r.title), c.getString(r.summary), section,
                        c.getString(r.names), r.glyph, r.art));
            }
        }
        return out;
    }

    /** The row's title in the user's language. */
    @NonNull
    public static String title(@NonNull Context c, @NonNull SettingsKey key) {
        return c.getString(SettingsCatalog.row(key).title);
    }

    /** The row's glyph (a materialicons ligature). */
    @NonNull
    public static String glyph(@NonNull SettingsKey key) {
        return SettingsCatalog.row(key).glyph;
    }

    /** Open the row as the hub does; {@code host} is a fragment of the screen it opens over. */
    public static void open(@NonNull Fragment host, @NonNull SettingsKey key) {
        SettingsDestinations.open(host, key);
    }
}
