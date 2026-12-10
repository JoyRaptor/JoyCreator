package com.fadcam.ui.theme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The theme picker's list (P094): the two built-in themes first, then the themes of installed Joy packs (socket
 * {@code theme}) in pack order. Built-ins win an id clash: the pack's theme is kept too, under the pack's name in front
 * of its id ({@code <pack>-<id>}, then -2, -3 ...), the same rule as pack templates, so nothing anyone made is dropped.
 * A pack theme file that is refused is listed separately with its reason, so the picker can say why it is not offered.
 * Pure Java.
 */
public final class ThemeShelf {

    /** The built-in themes' ids on the shelf (a pack may not take them). */
    public static final String JOY_ID = "joy-creator", DARK_ID = "faded-night";

    /** One pack theme file as read from the Joy Creator folder. */
    public static final class Raw {
        public final String pack, label, text;

        public Raw(String pack, String label, String text) {
            this.pack = pack;
            this.label = label;
            this.text = text;
        }
    }

    /** A usable pack theme: its spec (id already made unique) and the pack it came from. */
    public static final class Item {
        public final ThemeSpec spec;
        public final String pack;

        public Item(ThemeSpec spec, String pack) {
            this.spec = spec;
            this.pack = pack;
        }

        /** What is saved as the chosen theme. */
        public String choice() {
            return ThemeChoices.PACK_PREFIX + spec.id;
        }
    }

    /** A pack theme file that could not be used, and why. */
    public static final class Refused {
        public final String pack, label;
        public final ThemeSpec.Bad why;

        Refused(String pack, String label, ThemeSpec.Bad why) {
            this.pack = pack;
            this.label = label;
            this.why = why;
        }
    }

    public final List<Item> themes;
    public final List<Refused> refused;

    private ThemeShelf(List<Item> themes, List<Refused> refused) {
        this.themes = Collections.unmodifiableList(themes);
        this.refused = Collections.unmodifiableList(refused);
    }

    /** Reads every pack theme file: the good ones on the shelf (ids made unique), the rest with their reason. */
    public static ThemeShelf build(List<Raw> files) {
        List<Item> ok = new ArrayList<>();
        List<Refused> no = new ArrayList<>();
        for (Raw r : files) {
            try {
                ok.add(new Item(ThemeSpec.parse(r.text), r.pack));
            } catch (ThemeSpec.Bad b) {
                no.add(new Refused(r.pack, r.label, b));
            }
        }
        return new ThemeShelf(merge(ok), no);
    }

    /** Pack themes with ids made unique against the built-ins and each other. */
    static List<Item> merge(List<Item> fromPacks) {
        List<Item> out = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        taken.add(JOY_ID);
        taken.add(DARK_ID);
        for (Item p : fromPacks) {
            String id = p.spec.id;
            if (taken.contains(id)) {
                String base = slug(p.pack) + "-" + id;
                id = base;
                for (int n = 2; taken.contains(id); n++) id = base + "-" + n;
            }
            taken.add(id);
            out.add(id.equals(p.spec.id) ? p : new Item(p.spec.withId(id), p.pack));
        }
        return out;
    }

    /** The pack theme saved as {@code choice} ("pack:<id>"), or null when no installed pack has it any more. */
    public Item find(String choice) {
        if (!ThemeChoices.isPack(choice)) return null;
        for (Item i : themes) if (i.choice().equals(choice)) return i;
        return null;
    }

    static String slug(String s) {
        String b = s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return b.isEmpty() ? "pack" : b;
    }
}
