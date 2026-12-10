package com.fadcam.ui.lobby;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * DOOR-2 DR2-c: the lobby's Recent work row. With one of each kind (the default) a sheet, character or look older
 * than ten recordings still gets a card; the old "newest ten" mode is unchanged; the row stays newest first and never
 * holds more than the cap. Run by run-recentslots.sh.
 */
public final class RecentSlotsTest {

    private static int failures = 0;

    /** "rec3" is kind "rec": the kind is the letters before the digits. */
    private static String kind(String s) { return s.replaceAll("[0-9]+$", ""); }

    private static List<String> l(String... s) { return new ArrayList<>(Arrays.asList(s)); }

    private static void eq(String what, Object want, Object got) {
        if (!want.equals(got)) { failures++; System.out.println("FAIL " + what + "\n  want " + want + "\n  got  " + got); }
        else System.out.println("ok   " + what);
    }

    public static void main(String[] a) {
        // twelve recordings, then a sheet, a character, a look: the newest first
        List<String> all = l("rec1", "rec2", "rec3", "rec4", "rec5", "rec6", "rec7", "rec8", "rec9", "rec10",
                "rec11", "rec12", "sheet1", "char1", "look1", "sheet2");

        eq("old mode: the ten newest of all kinds, as before",
                l("rec1", "rec2", "rec3", "rec4", "rec5", "rec6", "rec7", "rec8", "rec9", "rec10"),
                RecentSlots.pick(all, 10, RecentSlotsTest::kind, RecentSlots.Mode.NEWEST));

        eq("one of each kind: the newest sheet, character and look get a slot, newest first",
                l("rec1", "rec2", "rec3", "rec4", "rec5", "rec6", "rec7", "sheet1", "char1", "look1"),
                RecentSlots.pick(all, 10, RecentSlotsTest::kind, RecentSlots.Mode.PER_KIND));

        eq("a short list comes back whole in either mode",
                l("look1", "rec1", "sheet1"),
                RecentSlots.pick(l("look1", "rec1", "sheet1"), 10, RecentSlotsTest::kind, RecentSlots.Mode.PER_KIND));

        eq("more kinds than slots: the newest kinds win",
                l("a1", "b1", "c1"),
                RecentSlots.pick(l("a1", "a2", "b1", "c1", "d1", "e1"), 3, RecentSlotsTest::kind, RecentSlots.Mode.PER_KIND));

        eq("kinds already in the newest ten change nothing",
                l("rec1", "sheet1", "rec2", "char1", "rec3", "look1", "rec4", "rec5", "rec6", "rec7"),
                RecentSlots.pick(l("rec1", "sheet1", "rec2", "char1", "rec3", "look1", "rec4", "rec5", "rec6", "rec7",
                        "rec8", "sheet2"), 10, RecentSlotsTest::kind, RecentSlots.Mode.PER_KIND));

        eq("nothing at all", l(), RecentSlots.pick(l(), 10, RecentSlotsTest::kind, RecentSlots.Mode.PER_KIND));

        eq("a missing or unknown saved setting means one of each kind", RecentSlots.Mode.PER_KIND, RecentSlots.mode(null));
        eq("an unknown saved setting means one of each kind", RecentSlots.Mode.PER_KIND, RecentSlots.mode("SOMETHING"));
        eq("the old mode is remembered", RecentSlots.Mode.NEWEST, RecentSlots.mode("NEWEST"));

        System.out.println(failures == 0 ? "PASS RecentSlotsTest" : "FAILED " + failures);
        System.exit(failures == 0 ? 0 : 1);
    }
}
