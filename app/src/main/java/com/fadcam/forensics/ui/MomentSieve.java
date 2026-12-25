package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Which of Detect's pictures the gallery shows, in what order, and whether a moment is one card or one card for each
 * of its pictures. Took over what only the old list of events could do (FR1-d9). Plain Java: MomentSieveTest runs it.
 */
public final class MomentSieve {

    public enum Order { NEWEST, OLDEST, SUREST, MOST_PICTURES }

    public enum Film { ANY, HERE, GONE }

    /** From here a detection counts as sure (the old list's line). */
    public static final float SURE = 0.75f;

    /** One card: the picture on it, and every picture it stands for (in the order they were taken). */
    public static final class Card {
        public final ForensicsSnapshotWithMedia face;
        public final List<ForensicsSnapshotWithMedia> pictures;

        Card(ForensicsSnapshotWithMedia face, List<ForensicsSnapshotWithMedia> pictures) {
            this.face = face;
            this.pictures = pictures;
        }
    }

    public Order order = Order.NEWEST;
    public Film film = Film.ANY;
    public boolean oneCardPerMoment;
    public boolean onlySure;
    /** PERSON, VEHICLE, PET, OBJECT, or null for all. */
    public String type;
    /** Names of things ("dog"); empty for all. */
    public final Set<String> kinds = new LinkedHashSet<>();

    /** Something in the sheet holds pictures back (the chips on the wall say so themselves). */
    public boolean holdsBack() {
        return film != Film.ANY || onlySure || !kinds.isEmpty();
    }

    /** Show everything again; the order and the kind of card stay. */
    public void showAll() {
        film = Film.ANY;
        onlySure = false;
        kinds.clear();
    }

    /** By month only while the order goes by time: otherwise the same month would come back again and again. */
    public boolean byMonth() {
        return order == Order.NEWEST || order == Order.OLDEST;
    }

    public List<Card> cards(List<ForensicsSnapshotWithMedia> rows) {
        Map<String, List<ForensicsSnapshotWithMedia>> moments = new LinkedHashMap<>();
        for (ForensicsSnapshotWithMedia r : rows) {
            if (passes(r)) moments.computeIfAbsent(moment(r), k -> new ArrayList<>()).add(r);
        }
        List<Card> out = new ArrayList<>();
        Map<Card, List<ForensicsSnapshotWithMedia>> of = new IdentityHashMap<>();
        for (List<ForensicsSnapshotWithMedia> pictures : moments.values()) {
            pictures.sort(Comparator.comparingLong(r -> r.capturedEpochMs));
            if (oneCardPerMoment) {
                ForensicsSnapshotWithMedia best = pictures.get(0);
                for (ForensicsSnapshotWithMedia r : pictures) if (r.confidence > best.confidence) best = r;
                if (onlySure && best.confidence < SURE) continue;
                Card card = new Card(best, pictures);
                out.add(card);
                of.put(card, pictures);
            } else {
                for (ForensicsSnapshotWithMedia r : pictures) {
                    if (onlySure && r.confidence < SURE) continue;
                    Card card = new Card(r, Collections.singletonList(r));
                    out.add(card);
                    of.put(card, pictures);
                }
            }
        }
        Comparator<Card> newest = (a, b) -> Long.compare(b.face.capturedEpochMs, a.face.capturedEpochMs);
        Comparator<Card> by = newest;
        if (order == Order.OLDEST) {
            by = newest.reversed();
        } else if (order == Order.SUREST) {
            by = (a, b) -> Float.compare(b.face.confidence, a.face.confidence);
            by = by.thenComparing(newest);
        } else if (order == Order.MOST_PICTURES) {
            // A moment's pictures stay side by side, also when two moments have as many.
            by = (a, b) -> Integer.compare(of.get(b).size(), of.get(a).size());
            by = by.thenComparing((a, b) -> Long.compare(last(of.get(b)), last(of.get(a))))
                    .thenComparing((a, b) -> moment(a.face).compareTo(moment(b.face)))
                    .thenComparing(newest);
        }
        out.sort(by);
        return out;
    }

    /** The kinds of thing there are under the chosen type, most seen first, with how many cards each would give. */
    public Map<String, Integer> kindsIn(List<ForensicsSnapshotWithMedia> rows) {
        Map<String, Set<String>> seen = new LinkedHashMap<>();
        for (ForensicsSnapshotWithMedia r : rows) {
            if (!ofType(r) || kind(r).isEmpty()) continue;
            seen.computeIfAbsent(kind(r), k -> new LinkedHashSet<>()).add(oneCardPerMoment ? moment(r) : picture(r));
        }
        List<String> names = new ArrayList<>(seen.keySet());
        Comparator<String> most = (a, b) -> Integer.compare(seen.get(b).size(), seen.get(a).size());
        names.sort(most.thenComparing(Comparator.naturalOrder()));
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String n : names) out.put(n, seen.get(n).size());
        return out;
    }

    private boolean passes(ForensicsSnapshotWithMedia r) {
        if (!ofType(r)) return false;
        if (!kinds.isEmpty() && !kinds.contains(kind(r))) return false;
        return film == Film.ANY || (film == Film.GONE) == filmGone(r);
    }

    private boolean ofType(ForensicsSnapshotWithMedia r) {
        return type == null || type.equalsIgnoreCase(r.eventType);
    }

    public static boolean filmGone(ForensicsSnapshotWithMedia r) {
        return r.mediaMissing || r.mediaUri == null || r.mediaUri.isEmpty();
    }

    public static String kind(ForensicsSnapshotWithMedia r) {
        return r.className == null ? "" : r.className.trim().toLowerCase(Locale.US);
    }

    private static long last(List<ForensicsSnapshotWithMedia> pictures) {
        return pictures.get(pictures.size() - 1).capturedEpochMs;
    }

    /** A picture that belongs to no moment is a moment of its own. */
    private static String moment(ForensicsSnapshotWithMedia r) {
        return r.eventUid == null || r.eventUid.isEmpty() ? "alone:" + picture(r) : r.eventUid;
    }

    private static String picture(ForensicsSnapshotWithMedia r) {
        return r.snapshotUid != null && !r.snapshotUid.isEmpty() ? r.snapshotUid : String.valueOf(r.imageUri);
    }
}
