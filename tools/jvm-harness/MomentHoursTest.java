package com.fadcam.forensics.ui;

import com.fadcam.forensics.data.local.model.SeenAt;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TimeZone;

/** The activity summary's sums (FR1-d6). bash tools/jvm-harness/run-detectmoments.sh */
public final class MomentHoursTest {
    static final long HOUR = 3600_000L;
    static int bad;

    static void check(String what, Object want, Object got) {
        boolean ok = String.valueOf(want).equals(String.valueOf(got));
        System.out.println((ok ? "ok   " : "FAIL ") + what + (ok ? "" : ": wanted " + want + ", got " + got));
        if (!ok) bad++;
    }

    static SeenAt at(String type, double hour, float sure, String box) {
        SeenAt s = new SeenAt();
        s.type = type;
        s.at = (long) (hour * HOUR);
        s.sure = sure;
        s.box = box;
        return s;
    }

    public static void main(String[] a) {
        TimeZone utc = TimeZone.getTimeZone("UTC");
        List<SeenAt> seen = new ArrayList<>(Arrays.asList(
                at("PERSON", 14.2, 0.9f, "0.1,0.1,0.2,0.2"), at("PERSON", 14.99, 0.75f, "0.99,1.0,0.2,0.2"), at("PET", 38.5, 0.4f, "0.5,0.5,0.1,0.1"),
                at("VEHICLE", 9, 0.8f, null), at("BIRD", 20, 0.8f, "not a place")));
        MomentHours h = MomentHours.of(seen, MomentHours.ALL, utc);
        check("all are counted, an unknown kind too", "5 5", h.everything + " " + h.count);
        check("by kind", "[2, 1, 1, 0]", Arrays.toString(h.kinds));
        check("the same hour of another day is the same hour", 3, h.hours[14]);
        check("busiest", 14, h.busiest());
        check("sure from 75% on", 4, h.sure);
        check("first and last", "9.0 38.5", h.first / (double) HOUR + " " + h.last / (double) HOUR);
        check("places: a corner, the last corner, the middle; unknown ones nowhere", "[1, 0, 0, 0, 1, 0, 0, 0, 1]", Arrays.toString(h.places));
        check("quiet goes over midnight", "[21, 12]", Arrays.toString(h.quiet()));

        MomentHours people = MomentHours.of(seen, 0, utc);
        check("one kind alone", "2 2 14", people.count + " " + people.hours[14] + " " + people.busiest());
        check("the other kinds are still counted for their buttons", "[2, 1, 1, 0] 5", Arrays.toString(people.kinds) + " " + people.everything);
        check("one hour with something: quiet the other 23", "[15, 23]", Arrays.toString(people.quiet()));

        MomentHours none = MomentHours.of(new ArrayList<>(), MomentHours.ALL, utc);
        check("nothing seen", "0 -1 null", none.count + " " + none.busiest() + " " + Arrays.toString(none.quiet()));
        List<SeenAt> busy = new ArrayList<>();
        for (int i = 0; i < 24; i += 2) busy.add(at("OBJECT", i, 1, null));
        check("single empty hours are not quiet", "null", Arrays.toString(MomentHours.of(busy, MomentHours.ALL, utc).quiet()));
        check("the phone's own time zone counts", 16, MomentHours.of(seen.subList(0, 1), MomentHours.ALL, TimeZone.getTimeZone("GMT+2")).busiest());
        System.out.println(bad == 0 ? "MomentHoursTest: ok" : "MomentHoursTest: " + bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
