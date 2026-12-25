package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.ForensicsSnapshotWithMedia;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;

/** Detect's wall: its headings, and that choosing never reaches a picture that was not chosen (FR1-d4). */
public class MomentWallTest {
    private static int bad;

    private static void is(String what, Object want, Object got) {
        boolean ok = want.equals(got);
        if (!ok) bad++;
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
    }

    private static final TimeZone ZONE = TimeZone.getTimeZone("America/New_York");
    private static final long H = 3600_000L;
    /** 2026-11-01 00:30 in New York: that night the clocks go back, so the day has 25 hours. */
    private static final long LONG_DAY = 1793507400000L;

    private static MomentSieve.Card card(String id, long at, int pictures) {
        List<ForensicsSnapshotWithMedia> all = new ArrayList<>();
        for (int i = 0; i < pictures; i++) {
            ForensicsSnapshotWithMedia r = new ForensicsSnapshotWithMedia();
            r.snapshotUid = id + (i == 0 ? "" : "." + i);
            r.eventUid = "e" + id;
            r.imageUri = "file:///p/" + r.snapshotUid + ".jpg";
            r.capturedEpochMs = at;
            r.eventType = "PERSON";
            all.add(r);
        }
        return new MomentSieve.Card(all.get(0), all);
    }

    private static String shape(MomentWall w) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < w.size(); i++) b.append(w.at(i).card == null ? "|" + w.in(w.at(i).band) : "c");
        return b.toString();
    }

    public static void main(String[] a) {
        MomentSieve.Card d2 = card("d", LONG_DAY + 24 * H, 1), d1 = card("c", LONG_DAY + H, 3), d0 = card("b", LONG_DAY - H, 1), old = card("a", LONG_DAY - 40 * 24 * H, 1);
        List<MomentSieve.Card> all = Arrays.asList(d2, d1, d0, old);
        MomentWall w = new MomentWall();
        w.fill(all, MomentWall.Bands.DAY, ZONE);
        // 23:30 on the 25-hour day is still that day
        is("days, over the night the clocks change", "|2cc|1c|1c", shape(w));
        w.fill(all, MomentWall.Bands.MONTH, ZONE);
        is("months", "|2cc|1c|1c", shape(w));
        w.fill(all, MomentWall.Bands.NONE, ZONE);
        is("no headings out of the order of time", "cccc", shape(w));
        w.fill(Collections.emptyList(), MomentWall.Bands.DAY, ZONE);
        is("nothing", "", shape(w));
        is("nothing is not all of it", false, w.allChosen());

        w.fill(all, MomentWall.Bands.DAY, ZONE);
        long day = w.at(0).band;
        w.toggle(d1);
        is("a card that stands for three brings three", 3, w.chosenPictures().size());
        is("half a day is not the day", false, w.bandChosen(day));
        w.toggleBand(day);
        is("the rest of the day joins", 2, w.chosenCards());
        is("now it is the day", true, w.bandChosen(day));
        w.toggleBand(day);
        is("and none of it again", false, w.choosing());

        w.chooseAll();
        is("all", true, w.allChosen());
        w.fill(Arrays.asList(d1, old), MomentWall.Bands.DAY, ZONE);
        is("what left the wall is not chosen any more", 2, w.chosenCards());
        Set<String> ids = new HashSet<>();
        for (ForensicsSnapshotWithMedia r : w.chosenPictures()) ids.add(r.snapshotUid);
        is("only pictures one can see", new HashSet<>(Arrays.asList("c", "c.1", "c.2", "a")), ids);
        w.fill(all, MomentWall.Bands.DAY, ZONE);
        is("what comes back is not chosen by itself", 2, w.chosenCards());

        MomentWall again = new MomentWall();                    // the phone was turned
        again.choose(w.chosenIds());
        again.choose(Collections.singletonList("one that is gone"));
        again.fill(all, MomentWall.Bands.DAY, ZONE);
        is("kept over a turn of the phone", w.chosenPictures().size(), again.chosenPictures().size());

        System.out.println(bad == 0 ? "MomentWallTest: ok" : "MomentWallTest: " + bad + " failed");
        if (bad > 0) System.exit(1);
    }
}
