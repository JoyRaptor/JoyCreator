package com.fadcam.ui.faditor.links;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.ItemLabel;
import com.fadcam.ui.faditor.model.LinkFollower;
import com.fadcam.ui.faditor.model.LinkPose;
import com.fadcam.ui.faditor.model.MeshPinLink;
import com.fadcam.ui.faditor.model.SpaceLink;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.WaveformOverlayInstance;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * NAME-2: everything in a project that can follow or be followed, by name: each object with its pins under it, two of the
 * same name told apart, and the one a person means by "Bob's left hand". Pure Java, so the harness pins the rule.
 */
public final class LinkNames {

    /** The words that belong to the phone's language, and the one name that is not on the object itself. */
    public interface Words {
        /** "Picture", "Title", "Sprite", "Visualiser", "Proxy". */
        @NonNull String kind(@NonNull LinkPose object);
        /** A sprite sheet's name, or null. */
        @Nullable String sheet(@NonNull String sheetId);
        /** "Pin 3", for a pin nobody has named. */
        @NonNull String pin(int number);
        /** "Bob, left hand". */
        @NonNull String pinOf(@NonNull String owner, @NonNull String pin);
        /** "Hat (2)": the second of two with one name. */
        @NonNull String numbered(@NonNull String name, int number);
    }

    /** One line of the list. */
    public static final class Entry {
        /** What a link stores: the object's id, or the pin's. */
        @NonNull public final String id;
        @NonNull public final LinkPose pose;
        /** The object this pin is on, or null for an object. */
        @Nullable public final Entry owner;
        /** The pin's place in the picture, from 0; -1 for an object. */
        public final int pin;
        /** True when it has a name to go by; false for "Picture" or "Pin 3". */
        public final boolean named;
        /** Its own name, told apart from others: "Hat (2)", or for a pin "left hand". */
        @NonNull public String name;
        /** The whole name in a sentence: "Bob, left hand". */
        @NonNull public String label;
        /** The kind of object it is, or is on. */
        @NonNull public final String kind;
        /** What it follows from the start, or null: an id for {@link LinkNames#byId}. */
        @Nullable public final String follows;
        @NonNull public final List<Entry> pins = new ArrayList<>();

        Entry(@NonNull LinkPose pose, @Nullable Entry owner, int pin, @NonNull String name, boolean named,
              @NonNull String kind) {
            this.id = pose.getId();
            this.pose = pose;
            this.owner = owner;
            this.pin = pin;
            this.name = name;
            this.label = name;
            this.named = named;
            this.kind = kind;
            SpaceLink l = pose instanceof LinkFollower ? ((LinkFollower) pose).getSpaceLink() : null;
            this.follows = l == null || l.parentId.isEmpty() ? null : l.parentId;
        }
    }

    private static final int MAX = 28;

    private final Words words;
    private final List<Entry> objects = new ArrayList<>();

    public LinkNames(@NonNull Timeline tl, @NonNull Words words) {
        this.words = words;
        for (LinkFollower f : tl.linkFollowers()) {
            String own = ownName(f, words), kind = words.kind(f);
            Entry e = new Entry(f, null, -1, own != null ? own : kind, own != null, kind);
            objects.add(e);
            for (int i = 0; i < PinNames.count(f); i++) {
                LinkPose p = tl.linkPoseById(f.getId() + MeshPinLink.MARK + i);
                if (p == null) break;
                String pn = PinNames.of(f, i);
                e.pins.add(new Entry(p, e, i, pn != null ? pn : words.pin(i + 1), pn != null, kind));
            }
        }
        objects.sort((a, b) -> Long.compare(startOf(a), startOf(b)));   // (stable: together = the project's own order)
        tellApart(objects);
        for (Entry e : objects) {
            tellApart(e.pins);
            for (Entry p : e.pins) p.label = words.pinOf(e.name, p.name);
        }
    }

    private static long startOf(Entry e) { return ((LinkFollower) e.pose).getStartMs(); }

    /** The objects, by when they come in, each with its pins. */
    @NonNull public List<Entry> objects() { return objects; }

    /** Every object, and under each its pins. */
    @NonNull
    public List<Entry> all() {
        List<Entry> out = new ArrayList<>();
        for (Entry e : objects) { out.add(e); out.addAll(e.pins); }
        return out;
    }

    @Nullable
    public Entry byId(@Nullable String id) {
        for (Entry e : all()) if (e.id.equals(id)) return e;
        return null;
    }

    /** What this is called in a sentence, also when it has just left the project. */
    @NonNull
    public String label(@NonNull LinkPose p) {
        Entry e = byId(p.getId());
        if (e != null) return e.label;
        if (p instanceof MeshPinLink) {
            MeshPinLink m = (MeshPinLink) p;
            String pn = PinNames.of(m.owner(), m.pin());
            return words.pinOf(label(m.owner()), pn != null ? pn : words.pin(m.pin() + 1));
        }
        String own = ownName(p, words);
        return own != null ? own : words.kind(p);
    }

    /** The person's name, else what tells it best: a title's words, a sprite's sheet; null when there is only its kind. */
    @Nullable
    private static String ownName(@NonNull LinkPose p, @NonNull Words w) {
        String n = null;
        if (p instanceof TextOverlayItem) {
            TextOverlayItem o = (TextOverlayItem) p;
            n = ItemLabel.clean(o.getName());
            if (n == null && !o.isImage()) n = ItemLabel.clean(o.getText());
        } else if (p instanceof SpriteOverlayItem) {
            SpriteOverlayItem s = (SpriteOverlayItem) p;
            n = ItemLabel.clean(s.getName());
            if (n == null && s.getSheetId() != null) n = ItemLabel.clean(w.sheet(s.getSheetId()));
        } else if (p instanceof WaveformOverlayInstance) {
            n = ItemLabel.clean(((WaveformOverlayInstance) p).getName());
        }
        return n == null ? null : ItemLabel.cut(n.replaceAll("\\s+", " "), MAX);
    }

    private void tellApart(List<Entry> list) {
        Map<String, Integer> many = new HashMap<>(), given = new HashMap<>();
        Set<String> taken = new HashSet<>();
        for (Entry e : list) {
            many.merge(key(e.name), 1, Integer::sum);
            taken.add(key(e.name));
        }
        for (Entry e : list) {
            String k = key(e.name), next;
            if (many.get(k) < 2) continue;
            int n = given.getOrDefault(k, 0);
            do next = words.numbered(e.name, ++n); while (taken.contains(key(next)));   // someone may be called "Hat (2)"
            given.put(k, n);
            e.name = next;
            e.label = next;
        }
    }

    private static String key(String s) { return s.trim().toLowerCase(Locale.ROOT); }

    // ── the one a person means ───────────────────────────────────────────────────────────────

    private static final Set<String> SMALL =
            new HashSet<>(Arrays.asList("the", "a", "an", "of", "on", "my", "this", "that"));

    /**
     * What {@code said} means: one entry when it is clear, several when it could be more than one (ask which), none when
     * nothing is called that. An id is taken as it is. The name that says least beyond what was said wins, so "Bob" is Bob
     * and not his hand, while "left hand" is the hand when only one thing has one.
     */
    @NonNull
    public List<Entry> find(@Nullable String said) {
        List<Entry> out = new ArrayList<>();
        if (said == null) return out;
        Entry id = byId(said.trim());
        if (id != null) { out.add(id); return out; }
        for (Entry e : all()) if (key(e.label).equals(key(said))) out.add(e);
        if (out.size() == 1) return out;
        out.clear();
        Set<String> want = tokens(said);
        if (want.isEmpty()) return out;
        best(want, false, out);
        if (out.isEmpty()) best(want, true, out);       // "the picture Bob", "Bob's hand pin"
        return out;
    }

    private void best(Set<String> want, boolean kinds, List<Entry> out) {
        int least = Integer.MAX_VALUE;
        for (Entry e : all()) {
            Set<String> have = tokens(e.label), asked = want;
            if (e.owner == null && e.pose instanceof TextOverlayItem && !((TextOverlayItem) e.pose).isImage()
                    && !have.containsAll(want)) {
                have = tokens(((TextOverlayItem) e.pose).getText());   // a title goes by its words as well as its name
            }
            if (kinds) {
                asked = new LinkedHashSet<>(want);
                asked.removeAll(tokens(e.kind));
                if (e.owner != null) asked.remove("pin");
                if (asked.isEmpty()) continue;
            }
            if (!have.containsAll(asked)) continue;
            int extra = have.size() - asked.size();
            if (extra < least) { least = extra; out.clear(); }
            if (extra == least) out.add(e);
        }
    }

    /** "Bob's L.Hand" and "bob left hand" come to the same words. */
    private static Set<String> tokens(@Nullable String s) {
        Set<String> out = new LinkedHashSet<>();
        if (s == null) return out;
        String plain = s.toLowerCase(Locale.ROOT).replace('\u2019', '\'').replaceAll("'s(?![\\p{L}\\p{N}])", " ");
        for (String t : plain.split("[^\\p{L}\\p{N}]+")) {
            if (t.isEmpty() || SMALL.contains(t)) continue;
            out.add("l".equals(t) ? "left" : "r".equals(t) ? "right" : t);
        }
        return out;
    }
}
