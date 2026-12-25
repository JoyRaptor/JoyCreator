package com.fadcam.forensics.service;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * What is one moment in Detect, which of its pictures are kept, where in its own film it lies, and which film a moment belongs to
 * after a rename. Plain Java, tested off the phone (tools/jvm-harness/MomentRulesTest).
 */
final class MomentRules {
    private MomentRules() {}

    /**
     * Out of sight this long, and it is a new moment. The detector looks about every 1.6 s at best, so this forgives a few looks
     * that miss (1.8 s forgave none: a cat on a sofa was hundreds of moments a night).
     */
    static final long GONE_MS = 7000;
    /** The first pictures of a moment come quickly, later ones no closer together than this. */
    static final long FAST_MS = 900, STEADY_MS = 6000;
    static final int FAST_COUNT = 3;
    /** A moment that goes on and on (a cat all night): after this many pictures, this far apart. */
    static final int LONG_COUNT = 30;
    static final long LONG_MS = 30_000;
    /** Nothing changes: a picture now and then, further and further apart. */
    static final long STILL_MS = 12_000, STILLEST_MS = 300_000;

    // ── what is written down at all ──

    /** Less sure than this is a guess. */
    static final float GUESS = 0.28f;

    /** Everything is one of these four. */
    static String type(String said) {
        String t = said == null ? "" : said.trim().toUpperCase(Locale.US);
        return t.equals("PERSON") || t.equals("VEHICLE") || t.equals("PET") ? t : "OBJECT";
    }

    static String kind(String said) {
        String k = said == null ? "" : said.trim().toLowerCase(Locale.US);
        return k.isEmpty() ? "object" : k;
    }

    /**
     * @param scope  "people", "objects" or "both", as set
     * @param person how sure the detector is of the surest person in the same look
     */
    static boolean wanted(String type, String kind, float sure, String scope, float person) {
        if (!(sure >= GUESS)) return false;
        boolean isPerson = "PERSON".equals(type);
        if ("people".equals(scope)) return isPerson;
        if (!"objects".equals(scope)) return true;
        if (isPerson) return false;
        // Somebody who asked for no people must not get their faces as "cats": the detector mixes these up.
        boolean face = "PET".equals(type) && Arrays.asList("cat", "dog", "bird").contains(kind(kind));
        return !(face && person >= 0.30f && sure < 0.90f);
    }

    static int priority(float sure) { return sure >= 0.85f ? 3 : sure >= 0.65f ? 2 : sure >= 0.45f ? 1 : 0; }

    /** A link that opens the film at an instant. */
    static String instant(String film, long ms) { return film + "#t=" + (ms / 1000f); }

    /** What a film is called, from its (decoded) link. */
    static String nameOf(String link) {
        String tail = link.substring(link.lastIndexOf('/') + 1);
        int colon = tail.lastIndexOf(':');
        if (colon >= 0 && colon < tail.length() - 1) tail = tail.substring(colon + 1);
        return tail.isEmpty() ? link : tail;
    }

    // ── its picture ──

    /** How far the camera's picture is turned to stand as in the film. */
    static int turn(String filmed, int sensor, boolean front) {
        if (!"portrait".equalsIgnoreCase(filmed)) return 0;
        int s = (sensor % 360 + 360) % 360;
        return s != 0 ? s : front ? 270 : 90;
    }

    /** The thing's box in a picture of this size: left, top, width, height; always at least one point, always inside. */
    static int[] cut(Place p, int w, int h) {
        int left = Math.min(w - 1, Math.max(0, Math.round((p.x - p.w / 2) * w))), top = Math.min(h - 1, Math.max(0, Math.round((p.y - p.h / 2) * h)));
        int right = Math.min(w, Math.round((p.x + p.w / 2) * w)), bottom = Math.min(h, Math.round((p.y + p.h / 2) * h));
        return new int[]{left, top, Math.max(1, right - left), Math.max(1, bottom - top)};
    }

    /** What the stamp may say, the best first; the first that fits is taken. */
    static List<List<String>> stamps(String who, String day, String time) {
        String when = day + " " + time;
        return Arrays.asList(Collections.singletonList(who + " - " + when), Arrays.asList(who, when), Collections.singletonList(when),
                Arrays.asList(day, time), Collections.singletonList(time));
    }

    /** It moved, grew, or looks different since its last picture. {@code look}: how many of the 64 places differ. */
    static boolean changed(Place was, Place now, float surer, int look) {
        return Math.abs(now.x - was.x) + Math.abs(now.y - was.y) > 0.04f
                || Math.abs(now.w - was.w) + Math.abs(now.h - was.h) > 0.06f
                || Math.abs(surer) > 0.10f
                || look > 4;
    }

    /** A place as it is remembered: in the picture, neither a point nor all of it. */
    static Place place(float x, float y, float w, float h) {
        return new Place(Math.max(0f, Math.min(1f, x)), Math.max(0f, Math.min(1f, y)), Math.max(0.02f, Math.min(0.90f, w)), Math.max(0.02f, Math.min(0.90f, h)));
    }

    /** A thing's place in the picture, 0..1. */
    static final class Place {
        final float x, y, w, h;

        Place(float x, float y, float w, float h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        float apart(Place o) { return (float) Math.hypot(x - o.x, y - o.y); }
    }

    /**
     * Which of these is the thing now seen at {@code now}: the nearest one it can have come from in that time, or -1 for something
     * new. {@code seen[i]} is null for one that cannot be it (another kind, or already found in this look).
     */
    static int sameThing(List<Place> seen, List<Long> sinceMs, Place now) {
        int best = -1;
        float nearest = Float.MAX_VALUE;
        for (int i = 0; i < seen.size(); i++) {
            Place p = seen.get(i);
            if (p == null) continue;
            float size = Math.max(Math.max(p.w, p.h), Math.max(now.w, now.h));
            float walked = 0.10f * Math.max(1f, sinceMs.get(i) / 1000f);     // a tenth of the picture in a second
            float apart = p.apart(now);
            if (apart <= Math.min(0.6f, size * 0.5f + walked) && apart < nearest) {
                nearest = apart;
                best = i;
            }
        }
        return best;
    }

    /**
     * Whether another picture of this moment is kept.
     *
     * @param taken   how many it has
     * @param sinceMs since the last one
     * @param still   how many in a row were kept with nothing changed
     */
    static boolean keepPicture(int taken, long sinceMs, boolean changed, int still) {
        if (taken == 0) return true;
        if (changed) return sinceMs >= (taken < FAST_COUNT ? FAST_MS : taken < LONG_COUNT ? STEADY_MS : LONG_MS);
        return sinceMs >= Math.min(STILLEST_MS, STILL_MS << Math.min(5, still));
    }

    /** Where in its own file a moment lies: a take that goes on in a next file goes on counting. */
    static final class FilmClock {
        private String film, before;
        private long began, beforeBegan, last;

        /**
         * A next file of the same take begins here. Answers where that is in the file before it: what was seen from there on came
         * with that file's name, as this one had none yet. Null when nothing was seen in the file before.
         */
        synchronized Spot nextFile(String film, long takeMs) {
            Spot cut = this.film == null || this.film.equals(film) ? null : new Spot(this.film, Math.max(0, takeMs - began));
            before = this.film;
            beforeBegan = began;
            this.film = film;
            began = Math.max(0, takeMs);
            last = Math.max(last, began);
            return cut;
        }

        synchronized Spot at(String film, long takeMs) {
            if (before != null && film.equals(before)) {                    // a look under way when the next file got its name
                return takeMs < began ? new Spot(before, Math.max(0, takeMs - beforeBegan)) : new Spot(this.film, takeMs - began);
            }
            if (this.film == null || takeMs < last - GONE_MS) {             // a new take
                takeEnded();
                this.film = film;
            } else if (!film.equals(this.film)) nextFile(film, last);      // not told: it began after what was last seen
            last = takeMs;
            return new Spot(this.film, Math.max(0, takeMs - began));
        }

        synchronized void takeEnded() {
            film = before = null;
            began = beforeBegan = last = 0;
        }
    }

    /** A file and a place in it. */
    static final class Spot {
        final String film;
        final long ms;

        Spot(String film, long ms) {
            this.film = film;
            this.ms = ms;
        }
    }

    /** A film the index knows, as far as finding it again goes. */
    static final class Film {
        final String id;
        final long bytes, ms;
        /** Its file is still where it was. */
        final boolean there;
        /** Its folder; when it began by the clock; how far into it something was still seen. */
        final String folder;
        final long beganAt, lastMs;

        Film(String id, long bytes, long ms, boolean there) { this(id, bytes, ms, there, "", 0, 0); }

        Film(String id, long bytes, long ms, boolean there, String folder, long beganAt, long lastMs) {
            this.id = id;
            this.bytes = bytes;
            this.ms = ms;
            this.there = there;
            this.folder = folder;
            this.beganAt = beganAt;
            this.lastMs = lastMs;
        }
    }

    /** A take's file is finished within this of the camera stopping. */
    static final long FINISH_MS = 5000;

    /**
     * Renamed before its finished size was ever known (the app was killed, or an earlier version did not look): the one film that is
     * gone from this very folder and began when this one did. A renamed file keeps the time it was finished.
     */
    static String renamedUnmeasured(List<Film> known, String folder, long finishedAt, long ms) {
        String one = null;
        if (finishedAt <= 0 || ms <= 0) return null;
        for (Film f : known) {
            long late = finishedAt - ms - f.beganAt;
            if (f.there || f.beganAt <= 0 || !f.folder.equals(folder) || late < -2000 || late > FINISH_MS || f.lastMs > ms + 2000) continue;
            if (one != null) return null;
            one = f.id;
        }
        return one;
    }

    /** The folder a link points into, for files and for documents in a chosen folder. */
    static String folderOf(String link) {
        String l = link == null ? "" : link.replace("%2F", "/").replace("%2f", "/");
        int end = l.lastIndexOf('/');
        return end < 0 ? "" : l.substring(0, end);
    }

    /**
     * A film nobody knows: is it one that was renamed or moved? Only when the old file is gone, its size is the same to the byte and
     * no second one fits. (Within 1.5 MB was enough before, gone or not: of two files of a split take, one took the other's moments.)
     */
    static String renamed(List<Film> known, long bytes, long ms) {
        String one = null;
        if (bytes <= 0 || ms <= 0) return null;
        for (Film f : known) {
            if (f.there || f.bytes != bytes || Math.abs(f.ms - ms) > 100) continue;
            if (one != null) return null;
            one = f.id;
        }
        return one;
    }

    /** {@code <moment>_<ms into the film>_<picture>.jpg}: what the name of a moment's picture says. Null for any other file. */
    static final class PictureName {
        final String moment, picture;
        final long ms;

        private PictureName(String moment, long ms, String picture) {
            this.moment = moment;
            this.ms = ms;
            this.picture = picture;
        }

        static String of(String moment, long ms, String picture) { return moment + "_" + ms + "_" + picture + ".jpg"; }

        static PictureName read(String name) {
            if (name == null || !name.endsWith(".jpg")) return null;
            String[] p = name.substring(0, name.length() - 4).split("_");
            if (p.length != 3 || p[0].isEmpty() || p[2].isEmpty() || p[2].contains(" ")) return null;
            try {
                return new PictureName(p[0], Math.max(0, Long.parseLong(p[1])), p[2]);
            } catch (NumberFormatException e) {
                return null;
            }
        }
    }

    /** A JPEG written to its end. */
    static boolean wholeJpeg(byte[] b) {
        int n = b.length;
        return n > 4 && (b[n - 2] & 0xFF) == 0xFF && (b[n - 1] & 0xFF) == 0xD9;
    }
}
