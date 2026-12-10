package com.fadcam.ui.theme;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.AttributeSet;
import android.util.SparseArray;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.view.LayoutInflaterCompat;
import androidx.core.view.ViewCompat;
import androidx.core.widget.ImageViewCompat;

import java.lang.reflect.Constructor;
import java.util.HashMap;
import java.util.Map;

/**
 * Paints a theme pack's colours onto the theme-following screens (P094). Android themes are compiled styles, so a
 * colour set that arrives as a file cannot become a new style; instead the activity's layout inflater gets this
 * factory, which lets AppCompat make each view as usual and then, wherever the layout asked for a THEME colour
 * ({@code ?attr/colorHeading}, {@code ?android:attr/colorBackground} ...), sets the pack's colour for that attribute's
 * group (see {@link ThemeColors}). Views that name a fixed colour are left alone, exactly as a built-in theme leaves
 * them. Installed only while a pack theme is chosen; with a built-in theme nothing here runs.
 *
 * <p>Limits (honest): drawables that read a theme colour inside their own XML, dialogs and sheets (they inflate
 * through their own window) keep the base theme's colours, Joy Creator's.</p>
 */
public final class ThemePackSkin implements LayoutInflater.Factory2 {

    /** Attribute names per colour key; looked up by name so library attributes need no compile-time R class. */
    private static final String[][] GROUPS = {
            {ThemeColors.SURFACE, "colorTopBar", "colorBottomNav", "colorStatusBar", "homeRailBgStart", "homeRailBgEnd"},
            {ThemeColors.PANEL, "colorSurface", "colorDialog", "homeRailCardSurface", "homeRailSegmentedSurface", "homeRailTileSurface"},
            {ThemeColors.INK, "colorOnSurface", "colorOnBackground", "pickerTextPrimary", "homeRailTextPrimary"},
            {ThemeColors.INK_DIM, "pickerTextSecondary", "homeRailTextSecondary"},
            {ThemeColors.HEADING, "colorHeading", "sectionHeaderColor"},
            {ThemeColors.ACCENT, "colorPrimary", "colorAccent", "colorButton", "colorToggle", "pickerIconTint",
                    "pickerSliderActive", "pickerButtonBackground", "homeRailAccent", "homeRailSegmentActive"},
            {ThemeColors.ON_ACCENT, "colorOnPrimary", "pickerButtonText", "homeRailSegmentActiveText"},
    };

    private static final String[] PREFIXES = {"android.widget.", "android.view.", "android.webkit."};
    private static final Map<String, Constructor<? extends View>> MADE = new HashMap<>();

    private static volatile SparseArray<String> attrToKey;
    private static int appTint, appBackgroundTint, appCardBackground;

    private final AppCompatDelegate delegate;
    private final ThemeColors colours;

    private ThemePackSkin(AppCompatDelegate delegate, ThemeColors colours) {
        this.delegate = delegate;
        this.colours = colours;
    }

    /** Call before {@code super.onCreate}: AppCompat then finds this factory and works through it. */
    public static void install(@NonNull AppCompatActivity a, @NonNull ThemeColors colours) {
        map(a);
        LayoutInflater li = a.getLayoutInflater();
        if (li.getFactory() != null || li.getFactory2() != null) return;   // too late for this activity
        LayoutInflaterCompat.setFactory2(li, new ThemePackSkin(a.getDelegate(), colours));
    }

    /** The pack colour for a theme attribute, or null when the attribute is not one a theme colours. */
    @Nullable
    public static Integer colourFor(@NonNull Context c, @NonNull ThemeColors colours, int attr) {
        map(c);
        String key = attrToKey.get(attr);
        return key == null ? null : colours.get(key);
    }

    private static void map(Context c) {
        if (attrToKey != null) return;
        SparseArray<String> m = new SparseArray<>();
        String pkg = c.getPackageName();
        for (String[] g : GROUPS) {
            for (int i = 1; i < g.length; i++) {
                int id = c.getResources().getIdentifier(g[i], "attr", pkg);
                if (id != 0) m.put(id, g[0]);
            }
        }
        m.put(android.R.attr.colorBackground, ThemeColors.GROUND);
        m.put(android.R.attr.windowBackground, ThemeColors.GROUND);
        m.put(android.R.attr.textColorPrimary, ThemeColors.INK);
        m.put(android.R.attr.textColorSecondary, ThemeColors.INK_DIM);
        m.put(android.R.attr.colorPrimary, ThemeColors.ACCENT);
        m.put(android.R.attr.colorAccent, ThemeColors.ACCENT);
        appTint = c.getResources().getIdentifier("tint", "attr", pkg);
        appBackgroundTint = c.getResources().getIdentifier("backgroundTint", "attr", pkg);
        appCardBackground = c.getResources().getIdentifier("cardBackgroundColor", "attr", pkg);
        attrToKey = m;
    }

    @Override
    public View onCreateView(@Nullable View parent, @NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
        View v = delegate.createView(parent, name, context, attrs);
        if (!themed(attrs)) return v;
        if (v == null) v = make(name, context, attrs);
        if (v != null) paint(v, attrs);
        return v;
    }

    @Override
    public View onCreateView(@NonNull String name, @NonNull Context context, @NonNull AttributeSet attrs) {
        return onCreateView(null, name, context, attrs);
    }

    /** True when the tag asks for any theme colour this skin knows. */
    private boolean themed(AttributeSet attrs) {
        for (int i = 0, n = attrs.getAttributeCount(); i < n; i++) {
            if (keyOf(attrs.getAttributeValue(i)) != null) return true;
        }
        return false;
    }

    /** "?2130903345" (a theme attribute reference) to its colour key, or null. */
    @Nullable
    private static String keyOf(@Nullable String value) {
        if (value == null || value.length() < 2 || value.charAt(0) != '?') return null;
        try {
            return attrToKey.get(Integer.parseInt(value.substring(1)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void paint(View v, AttributeSet attrs) {
        for (int i = 0, n = attrs.getAttributeCount(); i < n; i++) {
            String key = keyOf(attrs.getAttributeValue(i));
            if (key == null) continue;
            int colour = colours.get(key);
            int what = attrs.getAttributeNameResource(i);
            try {
                if (what == android.R.attr.textColor && v instanceof TextView) {
                    ((TextView) v).setTextColor(colour);
                } else if (what == android.R.attr.textColorHint && v instanceof TextView) {
                    ((TextView) v).setHintTextColor(colour);
                } else if (what == android.R.attr.background) {
                    v.setBackgroundColor(colour);
                } else if (what == android.R.attr.backgroundTint || (what != 0 && what == appBackgroundTint)) {
                    ViewCompat.setBackgroundTintList(v, ColorStateList.valueOf(colour));
                } else if ((what == android.R.attr.tint || (what != 0 && what == appTint)) && v instanceof ImageView) {
                    ImageViewCompat.setImageTintList((ImageView) v, ColorStateList.valueOf(colour));
                } else if (what != 0 && what == appCardBackground && v instanceof androidx.cardview.widget.CardView) {
                    ((androidx.cardview.widget.CardView) v).setCardBackgroundColor(colour);
                }
            } catch (RuntimeException ignored) {
                // a view that refuses the colour keeps the base theme's
            }
        }
    }

    /** A framework view AppCompat left to the inflater (LinearLayout, FrameLayout ...), made the same way. */
    @Nullable
    private static View make(String name, Context context, AttributeSet attrs) {
        if (name.indexOf('.') >= 0 || "view".equals(name) || "fragment".equals(name) || "include".equals(name)
                || "merge".equals(name) || "blink".equals(name) || "requestFocus".equals(name) || "tag".equals(name)) {
            return null;   // custom and special tags: the inflater makes them; they keep the base theme's colours
        }
        for (String prefix : PREFIXES) {
            try {
                Constructor<? extends View> k;
                synchronized (MADE) {
                    k = MADE.get(prefix + name);
                    if (k == null) {
                        k = Class.forName(prefix + name, false, context.getClassLoader())
                                .asSubclass(View.class).getConstructor(Context.class, AttributeSet.class);
                        k.setAccessible(true);
                        MADE.put(prefix + name, k);
                    }
                }
                return k.newInstance(context, attrs);
            } catch (ClassNotFoundException e) {
                // next prefix
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }
}
