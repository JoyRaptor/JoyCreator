package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

/** What is on Detect's wall, line by line, and which cards are chosen. Plain Java: MomentWallTest runs it. */
final class MomentWall {

    enum Bands { DAY, MONTH, NONE }

    /** A heading (no card) or a card. */
    static final class Line {
        /** When the heading's day or month begins. */
        final long band;
        final MomentSieve.Card card;

        Line(long band, MomentSieve.Card card) {
            this.band = band;
            this.card = card;
        }
    }

    private List<Line> lines = new ArrayList<>();
    private Map<Long, List<String>> inBand = new HashMap<>();
    private final Set<String> chosen = new LinkedHashSet<>();
    private int cards;

    /** Shows these. What was chosen stays chosen as long as it is there. */
    void fill(List<MomentSieve.Card> now, Bands bands, TimeZone zone) {
        List<Line> next = new ArrayList<>(now.size() + 32);
        Map<Long, List<String>> of = new HashMap<>();
        Set<String> there = new LinkedHashSet<>();
        Calendar c = Calendar.getInstance(zone);
        long band = Long.MIN_VALUE;
        for (MomentSieve.Card card : now) {
            long b = bands == Bands.NONE ? 0 : begin(card.face.capturedEpochMs, bands, c);
            if (bands != Bands.NONE && b != band) next.add(new Line(b, null));
            band = b;
            next.add(new Line(b, card));
            String id = id(card);
            there.add(id);
            of.computeIfAbsent(b, k -> new ArrayList<>()).add(id);
        }
        lines = next;
        inBand = of;
        cards = now.size();
        chosen.retainAll(there);
    }

    private static long begin(long at, Bands bands, Calendar c) {
        c.setTimeInMillis(at);
        if (bands == Bands.MONTH) c.set(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    static String id(MomentSieve.Card card) {
        return MomentSieve.picture(card.face);
    }

    int size() {
        return lines.size();
    }

    int cards() {
        return cards;
    }

    Line at(int i) {
        return lines.get(i);
    }

    int in(long band) {
        List<String> ids = inBand.get(band);
        return ids == null ? 0 : ids.size();
    }

    // ---- choosing

    boolean choosing() {
        return !chosen.isEmpty();
    }

    boolean chosen(MomentSieve.Card card) {
        return chosen.contains(id(card));
    }

    int chosenCards() {
        return chosen.size();
    }

    boolean allChosen() {
        return cards > 0 && chosen.size() == cards;
    }

    boolean bandChosen(long band) {
        List<String> ids = inBand.get(band);
        return ids != null && chosen.containsAll(ids);
    }

    void toggle(MomentSieve.Card card) {
        String id = id(card);
        if (!chosen.remove(id)) chosen.add(id);
    }

    /** The whole day or month; once all of it is chosen, none of it. */
    void toggleBand(long band) {
        List<String> ids = inBand.get(band);
        if (ids == null) return;
        if (chosen.containsAll(ids)) chosen.removeAll(new LinkedHashSet<>(ids)); else chosen.addAll(ids);
    }

    void chooseAll() {
        for (List<String> ids : inBand.values()) chosen.addAll(ids);
    }

    void chooseNone() {
        chosen.clear();
    }

    /** After the screen was made again; {@link #fill} then drops what is no longer there. */
    void choose(Collection<String> ids) {
        chosen.addAll(ids);
    }

    ArrayList<String> chosenIds() {
        return new ArrayList<>(chosen);
    }

    /** The chosen pictures in the wall's order. A card that stands for a moment brings all of its pictures. */
    List<ForensicsSnapshotWithMedia> chosenPictures() {
        List<ForensicsSnapshotWithMedia> out = new ArrayList<>();
        if (chosen.isEmpty()) return out;
        for (Line l : lines) if (l.card != null && chosen(l.card)) out.addAll(l.card.pictures);
        return out;
    }
}
