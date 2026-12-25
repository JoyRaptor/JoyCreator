package com.fadcam.forensics.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/** What is one moment in Detect, which pictures are kept, where it lies in its film, and which film it belongs to after a rename. */
public final class MomentRulesTest {
    static int pass, fail;

    static void check(String what, boolean ok) {
        if (ok) pass++;
        else fail++;
        System.out.println((ok ? "  ok   " : "  FAIL ") + what);
    }

    static MomentRules.Place at(double x, double y, double w, double h) {
        return new MomentRules.Place((float) x, (float) y, (float) w, (float) h);
    }

    public static void main(String[] a) {
        System.out.println("one thing is one moment");
        check("nothing before: a new moment", MomentRules.sameThing(new ArrayList<>(), new ArrayList<>(), at(.5, .5, .2, .2)) == -1);
        check("a small stir is the same thing", MomentRules.sameThing(Arrays.asList(at(.5, .5, .2, .2)), Arrays.asList(1600L), at(.54, .47, .25, .18)) == 0);
        check("a cup across the picture is another cup", MomentRules.sameThing(Arrays.asList(at(.1, .1, .05, .05)), Arrays.asList(1600L), at(.9, .9, .05, .05)) == -1);
        check("the nearest of two", MomentRules.sameThing(Arrays.asList(at(.3, .5, .2, .4), at(.6, .5, .2, .4)), Arrays.asList(1600L, 1600L), at(.55, .5, .2, .4)) == 1);
        check("one already found in this look is not found twice", MomentRules.sameThing(Arrays.asList(null, at(.6, .5, .2, .4)), Arrays.asList(0L, 1600L), at(.52, .5, .2, .4)) == 1);
        Random dice = new Random(3);
        MomentRules.Place cat = at(.7, .7, .2, .25);
        boolean one = true;
        for (int i = 0; i < 5000; i++) {
            MomentRules.Place now = at(.7 + (dice.nextDouble() - .5) * .1, .7 + (dice.nextDouble() - .5) * .1, .2, .25);
            one &= MomentRules.sameThing(Arrays.asList(cat), Arrays.asList(1600L), now) == 0;
            cat = now;
        }
        check("a cat stirring for hours is one thing", one);

        System.out.println("which pictures are kept");
        check("the first, always", MomentRules.keepPicture(0, 0, false, 0));
        check("a second one not at once", !MomentRules.keepPicture(1, 500, true, 0) && MomentRules.keepPicture(1, 1000, true, 0));
        check("after three, six seconds apart however much it moves", !MomentRules.keepPicture(3, 5000, true, 0) && MomentRules.keepPicture(3, 6000, true, 0));
        int moving = kept(true), still = kept(false);
        check("eight hours of moving: at most a thousand (" + moving + ")", moving > 300 && moving <= 1000);
        check("eight hours of nothing: about a hundred (" + still + ")", still >= 90 && still <= 110);

        System.out.println("where a moment lies in its own file");
        MomentRules.FilmClock c = new MomentRules.FilmClock();
        check("the first file counts from the take's start", c.at("a", 5000).ms == 5000 && c.at("a", 59_000).ms == 59_000);
        c.nextFile("b", 60_000);
        check("the next file counts from its own start", c.at("b", 75_000).ms == 15_000);
        check("not told of a third: from what was last seen", c.at("c", 80_000).ms == 5000 && c.at("c", 90_000).ms == 15_000);
        c.takeEnded();
        check("a new take starts again, first seen late", c.at("d", 95_000).ms == 95_000);
        check("...and when the end was not told", c.at("e", 1000).ms == 1000);
        check("the next file has its name late: the cut's place in the file before", c.at("e", 61_000).ms == 61_000 && "e 60000".equals(spot(c.nextFile("f", 60_000))));
        check("a look under way then goes to the file it was in", "f 1200".equals(spot(c.at("e", 61_200))) && "e 59900".equals(spot(c.at("e", 59_900))) && "f 2000".equals(spot(c.at("f", 62_000))));
        check("the cut after that", "f 60000".equals(spot(c.nextFile("g", 120_000))) && "g 500".equals(spot(c.at("f", 120_500))));
        c.takeEnded();
        check("nothing seen before the cut: nothing to put right", c.nextFile("i", 60_000) == null && "i 100".equals(spot(c.at("i", 60_100))));

        System.out.println("a film found again");
        MomentRules.Film gone = new MomentRules.Film("gone", 1000, 6000, false), there = new MomentRules.Film("there", 1000, 6000, true);
        check("renamed: the one that is gone", "gone".equals(MomentRules.renamed(Arrays.asList(there, gone), 1000, 6000)));
        check("a film that is still there keeps its moments", MomentRules.renamed(Arrays.asList(there), 1000, 6000) == null);
        check("nearly the same size is another film", MomentRules.renamed(Arrays.asList(gone), 1001, 6000) == null);
        check("two that fit: neither is guessed", MomentRules.renamed(Arrays.asList(gone, gone), 1000, 6000) == null);
        check("nothing known of the film: no guess", MomentRules.renamed(Arrays.asList(new MomentRules.Film("x", 0, 0, false)), 0, 0) == null);

        long at = 1_770_000_000_000L;
        MomentRules.Film cut = new MomentRules.Film("cut", 300, 0, false, "d", at, 5000);
        check("renamed before its size was known: by when it began", "cut".equals(MomentRules.renamedUnmeasured(Arrays.asList(cut, there), "d", at + 7200, 6000)));
        check("...not one begun a minute later", MomentRules.renamedUnmeasured(Arrays.asList(cut), "d", at + 66_000, 6000) == null);
        check("...not one in another folder", MomentRules.renamedUnmeasured(Arrays.asList(cut), "e", at + 6000, 6000) == null);
        check("...not one shorter than what was seen in it", MomentRules.renamedUnmeasured(Arrays.asList(cut), "d", at + 2000, 2000) == null);
        check("...not when the film is still there", MomentRules.renamedUnmeasured(Arrays.asList(new MomentRules.Film("y", 300, 0, true, "d", at, 5000)), "d", at + 6000, 6000) == null);
        check("...and two that fit are not guessed at", MomentRules.renamedUnmeasured(Arrays.asList(cut, cut), "d", at + 6000, 6000) == null);
        check("a link's folder, file or document", MomentRules.folderOf("file:///a/b/c.mp4").equals("file:///a/b")
                && MomentRules.folderOf("content://x/tree/p%3AJ/document/p%3AJ%2Fcam%2Fc.mp4").equals(MomentRules.folderOf("content://x/tree/p%3AJ/document/p%3AJ%2Fcam%2Fd%20e.mp4")));

        System.out.println("what is written down at all");
        check("a guess is not", !MomentRules.wanted("PET", "cat", 0.27f, "both", 0) && MomentRules.wanted("PET", "cat", 0.28f, "both", 0)
                && !MomentRules.wanted("PET", "cat", Float.NaN, "both", 0));
        check("only people", MomentRules.wanted("PERSON", "person", 0.5f, "people", 0.5f) && !MomentRules.wanted("VEHICLE", "car", 0.9f, "people", 0));
        check("everything but people", !MomentRules.wanted("PERSON", "person", 0.9f, "objects", 0.9f) && MomentRules.wanted("VEHICLE", "car", 0.5f, "objects", 0.9f));
        check("...and no face taken for a cat", !MomentRules.wanted("PET", "Cat", 0.6f, "objects", 0.4f) && MomentRules.wanted("PET", "cat", 0.6f, "objects", 0.1f)
                && MomentRules.wanted("PET", "cat", 0.95f, "objects", 0.9f) && MomentRules.wanted("PET", "horse", 0.6f, "objects", 0.9f)
                && MomentRules.wanted("PET", "cat", 0.6f, "both", 0.9f));
        check("four types, whatever is said", "PET".equals(MomentRules.type(" pet")) && "OBJECT".equals(MomentRules.type("sofa")) && "OBJECT".equals(MomentRules.type(null)));
        check("a film's name from its link", "take 1.mp4".equals(MomentRules.nameOf("file:///a/b/take 1.mp4")) && "c.mp4".equals(MomentRules.nameOf("content://x/tree/p:J/document/p:c.mp4"))
                && "c.mp4".equals(MomentRules.nameOf("content://x/tree/p:J/document/p:J/c.mp4")));

        System.out.println("its picture");
        check("turned as the film is", MomentRules.turn("portrait", 90, false) == 90 && MomentRules.turn("portrait", 270, true) == 270 && MomentRules.turn("landscape", 90, false) == 0
                && MomentRules.turn("portrait", 0, false) == 90 && MomentRules.turn("portrait", 0, true) == 270 && MomentRules.turn(null, 90, false) == 0);
        check("cut out where it is", Arrays.equals(new int[]{80, 30, 160, 120}, MomentRules.cut(new MomentRules.Place(0.5f, 0.5f, 0.5f, 2 / 3f), 320, 180)));
        boolean inside = true;
        for (float x : new float[]{-0.3f, 0f, 0.5f, 1f, 1.4f}) for (float s : new float[]{0f, 0.01f, 0.5f, 3f}) {
            int[] b = MomentRules.cut(new MomentRules.Place(x, 1 - x, s, s), 320, 180);
            inside &= b[0] >= 0 && b[1] >= 0 && b[2] > 0 && b[3] > 0 && b[0] + b[2] <= 320 && b[1] + b[3] <= 180;
        }
        check("never outside the picture", inside);
        boolean time = true;
        for (java.util.List<String> l : MomentRules.stamps("Me", "24/Dec/2026", "11:59:00 PM")) time &= l.get(l.size() - 1).endsWith("11:59:00 PM");
        check("whatever fits, the time is on it", time);

        System.out.println("a picture's name");
        MomentRules.PictureName n = MomentRules.PictureName.read(MomentRules.PictureName.of("ev-1", 1234, "pic-2"));
        check("says its moment, time and own name", n != null && n.moment.equals("ev-1") && n.ms == 1234 && n.picture.equals("pic-2"));
        check("other files say nothing", MomentRules.PictureName.read("evidence_12.jpg") == null && MomentRules.PictureName.read("a_b_c.jpg") == null
                && MomentRules.PictureName.read("a_1_c.jpg.part") == null && MomentRules.PictureName.read("a_1_c (1).jpg") == null);
        byte[] whole = {(byte) 0xFF, (byte) 0xD8, 1, 2, (byte) 0xFF, (byte) 0xD9};
        check("a cut-off picture is not whole", MomentRules.wholeJpeg(whole) && !MomentRules.wholeJpeg(Arrays.copyOf(whole, 5)) && !MomentRules.wholeJpeg(new byte[0]));

        System.out.println(fail == 0 ? "MomentRulesTest: all " + pass + " passed" : "MomentRulesTest: " + fail + " FAILED of " + (pass + fail));
        System.exit(fail == 0 ? 0 : 1);
    }

    /** Pictures kept in eight hours of looks. */
    private static String spot(MomentRules.Spot s) { return s == null ? null : s.film + " " + s.ms; }

    static int kept(boolean changing) {
        int taken = 0, still = 0;
        long last = 0;
        for (long t = 0; t < 8 * 3_600_000L; t += 1600) {
            if (!MomentRules.keepPicture(taken, t - last, changing, still)) continue;
            taken++;
            still = changing ? 0 : still + 1;
            last = t;
        }
        return taken;
    }
}
