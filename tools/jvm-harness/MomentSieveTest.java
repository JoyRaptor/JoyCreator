package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** What Detect's gallery shows (FR1-d9). bash tools/jvm-harness/run-detectmoments.sh */
public final class MomentSieveTest {
    static int bad, n;

    static void check(String what, Object want, Object got) {
        n++;
        boolean ok = String.valueOf(want).equals(String.valueOf(got));
        if (!ok) bad++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    static ForensicsSnapshotWithMedia pic(String uid, String event, String type, String kind, float sure, long at, boolean gone) {
        ForensicsSnapshotWithMedia r = new ForensicsSnapshotWithMedia();
        r.snapshotUid = uid;
        r.eventUid = event;
        r.eventType = type;
        r.className = kind;
        r.confidence = sure;
        r.capturedEpochMs = at;
        r.imageUri = "file:///" + uid;
        r.mediaUri = "file:///film";
        r.mediaMissing = gone;
        return r;
    }

    static String show(MomentSieve s, List<ForensicsSnapshotWithMedia> rows) {
        StringBuilder b = new StringBuilder();
        for (MomentSieve.Card c : s.cards(rows)) {
            b.append(b.length() == 0 ? "" : " ").append(c.face.snapshotUid);
            if (c.pictures.size() > 1) {
                b.append('[');
                for (ForensicsSnapshotWithMedia p : c.pictures) b.append(p.snapshotUid);
                b.append(']');
            }
        }
        return b.toString();
    }

    public static void main(String[] a) {
        List<ForensicsSnapshotWithMedia> rows = new ArrayList<>(Arrays.asList(
                pic("a", "dog1", "PET", "Dog", 0.60f, 100, false),
                pic("b", "dog1", "PET", "dog", 0.90f, 101, false),
                pic("c", "dog1", "PET", "dog", 0.70f, 102, false),
                pic("d", "car1", "VEHICLE", "car", 0.80f, 200, true),
                pic("e", "man1", "PERSON", "person", 0.50f, 300, false),
                pic("f", "man1", "PERSON", "person", 0.65f, 301, false),
                pic("g", null, "PET", "cat", 0.95f, 50, false),
                pic("h", null, "PET", "cat", 0.40f, 51, false)));

        MomentSieve s = new MomentSieve();
        check("as before: every picture, newest first", "f e d c b a h g", show(s, rows));
        s.order = MomentSieve.Order.OLDEST;
        check("oldest first", "g h a b c d e f", show(s, rows));
        s.order = MomentSieve.Order.SUREST;
        check("surest first", "g b d c f a e h", show(s, rows));
        check("no months when the order is not by time", false, s.byMonth());
        s.order = MomentSieve.Order.MOST_PICTURES;
        check("most pictures first, a moment's side by side", "c b a f e d h g", show(s, rows));

        s.order = MomentSieve.Order.NEWEST;
        s.oneCardPerMoment = true;
        check("one card for each moment, its surest picture on it", "f[ef] d b[abc] h g", show(s, rows));
        s.order = MomentSieve.Order.MOST_PICTURES;
        check("moments with most pictures first", "b[abc] f[ef] d h g", show(s, rows));

        s.order = MomentSieve.Order.NEWEST;
        s.onlySure = true;
        check("only sure moments, with all their pictures", "d b[abc] g", show(s, rows));
        s.oneCardPerMoment = false;
        check("only sure pictures", "d b g", show(s, rows));
        check("something is held back", true, s.holdsBack());
        s.showAll();
        check("nothing is held back", false, s.holdsBack());

        s.film = MomentSieve.Film.GONE;
        check("film gone", "d", show(s, rows));
        s.film = MomentSieve.Film.HERE;
        check("film still here", "f e c b a h g", show(s, rows));
        s.film = MomentSieve.Film.ANY;

        check("kinds, most seen first", "{dog=3, cat=2, person=2, car=1}", s.kindsIn(rows));
        s.oneCardPerMoment = true;
        check("kinds counted by moment", "{cat=2, car=1, dog=1, person=1}", s.kindsIn(rows));
        s.oneCardPerMoment = false;
        s.type = "PET";
        check("kinds under the chosen type", "{dog=3, cat=2}", s.kindsIn(rows));
        s.kinds.add("cat");
        check("one kind", "h g", show(s, rows));
        s.type = null;
        s.kinds.add("car");
        check("two kinds", "d h g", show(s, rows));

        MomentSieve many = new MomentSieve();
        many.oneCardPerMoment = true;
        many.order = MomentSieve.Order.MOST_PICTURES;
        List<ForensicsSnapshotWithMedia> lots = new ArrayList<>();
        for (int i = 0; i < 20000; i++) lots.add(pic("p" + i, "m" + i / 4, "PET", "dog", (i % 100) / 100f, i, false));
        long t = System.nanoTime();
        check("20,000 pictures", 5000, many.cards(lots).size());
        check("quickly", true, System.nanoTime() - t < 1_000_000_000L);

        System.out.println(n - bad + "/" + n);
        if (bad > 0) System.exit(1);
    }
}
