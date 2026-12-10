package com.fadcam.ui.faditor.project;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** DOOR-2 DR2-d (12-09): a project's cover is never the generated black spacer. Run by run-projectcover.sh. */
public final class ProjectCoverTest {
    private static int pass, fail;

    private static void eq(String what, String want, String got) {
        boolean ok = want == null ? got == null : want.equals(got);
        if (ok) pass++; else { fail++; System.out.println("FAIL " + what + ": want " + want + ", got " + got); }
    }

    public static void main(String[] a) {
        String gap = "file:///data/user/0/x/files/images/faditor_gap_black.png";
        String pic = "file:///data/user/0/x/files/faditor/projects/p/media/joy_test_pic.png";
        String vid = "file:///sdcard/DCIM/clip.mp4";
        List<String> none = Collections.emptyList();

        // the seeded project on the emulator (run 48425323231): spacer clip, picture layer
        eq("spacer clip + picture layer -> the picture", pic, ProjectCover.pick(Arrays.asList(gap), Arrays.asList(pic)));
        eq("real first clip wins", vid, ProjectCover.pick(Arrays.asList(vid), Arrays.asList(pic)));
        eq("spacer then a real clip -> the clip", vid, ProjectCover.pick(Arrays.asList(gap, vid), Arrays.asList(pic)));
        eq("only the spacer -> nothing (the stand-in shows)", null, ProjectCover.pick(Arrays.asList(gap), none));
        eq("no clips, a picture -> the picture", pic, ProjectCover.pick(none, Arrays.asList(pic)));
        eq("empty project -> nothing", null, ProjectCover.pick(none, none));
        eq("nulls tolerated", pic, ProjectCover.pick(Arrays.asList(null, "", gap), Arrays.asList(null, pic)));
        eq("null lists", null, ProjectCover.pick(null, null));
        eq("project:// spacer address is a spacer too", pic,
                ProjectCover.pick(Arrays.asList("project://images/faditor_gap_black.png"), Arrays.asList(pic)));

        System.out.println(fail == 0 ? "PASS " + pass + "/" + pass : "FAILED " + fail + " (passed " + pass + ")");
        System.exit(fail == 0 ? 0 : 1);
    }
}