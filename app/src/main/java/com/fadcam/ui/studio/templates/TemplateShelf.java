package com.fadcam.ui.studio.templates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The gallery's list: the built-in templates first, in their own order, then templates from installed Joy packs (socket
 * {@code template}) in pack order. Built-ins win on an id clash: the built-in keeps its id and place, and the pack's
 * template is kept too, under the pack's name in front of its id (the same rule VisLab's pack looks follow), so
 * nothing anyone made is dropped. Pure Java.
 */
public final class TemplateShelf {

    /** A template and where it lives. */
    public static final class Item {
        public final TemplateSpec spec;
        /** The pack's name, or null for a built-in. */
        public final String pack;
        /** The template's home: the asset root for a built-in, the pack's folder (relative to the Joy Creator folder). */
        public final String home;

        public Item(TemplateSpec spec, String pack, String home) {
            this.spec = spec;
            this.pack = pack;
            this.home = home;
        }

        public boolean builtIn() {
            return pack == null;
        }
    }

    private TemplateShelf() {}

    /** Built-ins, then pack templates; a pack id already taken gets the pack's name in front (and -2, -3 ... if needed). */
    public static List<Item> merge(List<Item> builtIns, List<Item> fromPacks) {
        List<Item> out = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        for (Item b : builtIns) {
            if (taken.add(b.spec.id)) out.add(b);
        }
        for (Item p : fromPacks) {
            String id = p.spec.id;
            if (taken.contains(id)) {
                String base = slug(p.pack) + "-" + id;
                id = base;
                for (int n = 2; taken.contains(id); n++) id = base + "-" + n;
            }
            taken.add(id);
            out.add(id.equals(p.spec.id) ? p : new Item(p.spec.withId(id), p.pack, p.home));
        }
        return Collections.unmodifiableList(out);
    }

    static String slug(String s) {
        String b = s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return b.isEmpty() ? "pack" : b;
    }
}
