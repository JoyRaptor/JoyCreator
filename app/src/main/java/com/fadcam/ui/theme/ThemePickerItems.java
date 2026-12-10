package com.fadcam.ui.theme;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.picker.OptionItem;

import java.util.ArrayList;

/**
 * The theme picker's rows (P101 + P094): the two built-in themes, then installed theme packs' themes beside them,
 * each with a preview swatch drawn from its own colours; a pack theme that was refused is listed greyed out with the
 * plain reason (tapping it says it again), never a technical error.
 */
public final class ThemePickerItems {

    /** Ids of refused rows start with this (they cannot be chosen). */
    public static final String REFUSED_PREFIX = "refused:";

    private ThemePickerItems() {}

    @NonNull
    public static ArrayList<OptionItem> build(@NonNull Context c, @Nullable ThemeShelf shelf) {
        ArrayList<OptionItem> items = new ArrayList<>();
        items.add(new OptionItem(ThemeChoices.JOY, c.getString(R.string.theme_joycreator),
                c.getString(R.string.theme_joycreator_sub)).withSwatch(ThemeSwatchDrawable.of(ThemeColors.JOY)));
        items.add(new OptionItem(ThemeChoices.DARK, c.getString(R.string.theme_fadednight),
                c.getString(R.string.theme_fadednight_sub)).withSwatch(ThemeSwatchDrawable.of(ThemeColors.DARK)));
        if (shelf == null) return items;
        for (ThemeShelf.Item t : shelf.themes) {
            items.add(new OptionItem(t.choice(), t.spec.name, c.getString(R.string.theme_pack_from, t.pack))
                    .withSwatch(ThemeSwatchDrawable.of(t.spec.colors)));
        }
        int n = 0;
        for (ThemeShelf.Refused r : shelf.refused) {
            String why = reason(c, r.why);
            items.add(new OptionItem(REFUSED_PREFIX + (n++), c.getString(R.string.theme_refused_title, r.label, r.pack),
                    why, null, null, null, null, null, null, why, null, true));
        }
        return items;
    }

    /** A refused theme file's reason, in plain words. */
    @NonNull
    public static String reason(@NonNull Context c, @NonNull ThemeSpec.Bad b) {
        switch (b.why) {
            case NO_ID: return c.getString(R.string.theme_refused_no_id);
            case MISSING_COLOUR: return c.getString(R.string.theme_refused_missing, word(c, b.key));
            case BAD_COLOUR: return c.getString(R.string.theme_refused_bad_colour, word(c, b.key));
            case SEE_THROUGH: return c.getString(R.string.theme_refused_see_through, word(c, b.key));
            case LOW_CONTRAST: return c.getString(R.string.theme_refused_contrast, word(c, b.key), word(c, b.on));
            case UNREADABLE:
            default: return c.getString(R.string.theme_refused_unreadable);
        }
    }

    /** A colour key in plain words ("text", "background" ...). */
    @NonNull
    static String word(@NonNull Context c, @Nullable String key) {
        if (key == null) return "";
        switch (key) {
            case ThemeColors.GROUND: return c.getString(R.string.theme_key_ground);
            case ThemeColors.SURFACE: return c.getString(R.string.theme_key_surface);
            case ThemeColors.PANEL: return c.getString(R.string.theme_key_panel);
            case ThemeColors.INK: return c.getString(R.string.theme_key_ink);
            case ThemeColors.INK_DIM: return c.getString(R.string.theme_key_ink_dim);
            case ThemeColors.HEADING: return c.getString(R.string.theme_key_heading);
            case ThemeColors.ACCENT: return c.getString(R.string.theme_key_accent);
            case ThemeColors.ON_ACCENT: return c.getString(R.string.theme_key_on_accent);
            default: return key;
        }
    }
}
