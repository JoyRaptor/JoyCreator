import com.fadcam.ui.faditor.model.AddedAtEnd;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.SpineTail;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.model.Timeline;

import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * The automatic black clip under layers past the last clip (model/SpineTail). Found 12-05: a blank audio project
 * holding only a picture layer read 00:00 with no ruler, because a project with no clips never got the black clip,
 * so nothing gave the picture a length. A picture (or title, sprite, visualizer) with an end now gets black under
 * it; a sound-only project stays without picture, and so does one whose only layer is a grade or open-ended.
 */
public class SpineTailTest {
    static int pass = 0, fail = 0;
    static void check(boolean ok, String name) { if (ok) pass++; else { fail++; System.out.println("FAIL " + name); } }
    static void eq(long got, long want, String name) { check(got == want, name + "  (got " + got + ", want " + want + ")"); }

    static Clip clip(long durMs) {
        Clip c = new Clip(null, 600_000);
        c.setInPointMs(0);
        c.setOutPointMs(durMs);
        return c;
    }

    static Clip autoBlank(long durMs) {
        Clip c = clip(durMs);
        c.setDisplayName(SpineTail.AUTO_BLANK_NAME);
        return c;
    }

    static TextOverlayItem picture(long start, long end) {
        TextOverlayItem p = TextOverlayItem.createImage("project://images/pic.png", 0.5f, 0.5f, 0.3f);
        p.setTimeRange(start, end);
        return p;
    }

    static AudioClip song(long offset, long dur) {
        AudioClip a = new AudioClip(null, dur);
        a.setOffsetMs(offset);
        return a;
    }

    public static void main(String[] args) throws Exception {
        // 1. The reported case: no clips, one 5 s picture. Needs 5 s of black (it read 00:00).
        Timeline tl = new Timeline();
        tl.addTextOverlay(picture(0, 5_000));
        SpineTail.Plan p = SpineTail.plan(tl);
        eq(p.neededMs, 5_000, "picture-only project gets black under its picture");
        check(!p.hasAuto(), "no auto-blank yet");

        // 2. Picture placed later on the clock: the black runs from 0 to its end.
        tl = new Timeline();
        tl.addTextOverlay(picture(3_000, 8_000));
        eq(SpineTail.plan(tl).neededMs, 8_000, "black runs to the picture's end");

        // 3. Sound-only project: stays without picture (the audio project's own kind, STU-E1).
        tl = new Timeline();
        tl.addAudioClip(song(0, 30_000));
        eq(SpineTail.plan(tl).neededMs, 0, "a sound-only project gets no black");

        // 4. A song and a picture in an audio project: a music video, so the black covers the song.
        tl = new Timeline();
        tl.addAudioClip(song(0, 30_000));
        tl.addTextOverlay(picture(0, 5_000));
        eq(SpineTail.plan(tl).neededMs, 30_000, "picture over a song: black covers the song");

        // 5. Only a grade, or only an open-ended title: nothing to show, no black.
        tl = new Timeline();
        AdjustmentLayer grade = new AdjustmentLayer();
        grade.setStartMs(0);
        grade.setDurationMs(4_000);
        tl.addAdjustmentLayer(grade);
        eq(SpineTail.plan(tl).neededMs, 0, "a grade alone gets no black");
        tl = new Timeline();
        tl.addTextOverlay(picture(0, Long.MAX_VALUE));
        eq(SpineTail.plan(tl).neededMs, 0, "an open-ended layer alone gets no black");

        // 6. The auto-blank is the only clip and the picture is gone (Undo of the add): it is taken away.
        tl = new Timeline();
        tl.addClip(autoBlank(5_000));
        p = SpineTail.plan(tl);
        eq(p.autoIndex, 0, "the lone auto-blank is found");
        eq(p.neededMs, 0, "and asked to go when nothing needs it");

        // 7. Same project with the picture made longer: the auto-blank grows (measured without itself).
        tl.addTextOverlay(picture(0, 7_000));
        eq(SpineTail.plan(tl).neededMs, 7_000, "the lone auto-blank follows the picture");

        // 8. Unchanged for projects with clips: 10 s clip, title to 12 s needs 2 s; a sliver needs none.
        tl = new Timeline();
        tl.addClip(clip(10_000));
        tl.addTextOverlay(picture(8_000, 12_000));
        eq(SpineTail.plan(tl).neededMs, 2_000, "clip project: tail covers the overhang");
        tl = new Timeline();
        tl.addClip(clip(10_000));
        tl.addTextOverlay(picture(8_000, 10_050));
        eq(SpineTail.plan(tl).neededMs, 0, "a sub-100 ms overhang is not worth a clip");

        // 9. The cap still holds for pictures (not for songs).
        tl = new Timeline();
        tl.addTextOverlay(picture(0, 600_000));
        p = SpineTail.plan(tl);
        check(p.capped && p.neededMs == 60_000, "a runaway picture end is capped at a minute (got " + p.neededMs + ")");
        tl = new Timeline();
        tl.addAudioClip(song(0, 360_000));
        tl.addTextOverlay(picture(0, 5_000));
        eq(SpineTail.plan(tl).neededMs, 360_000, "a six-minute song is not capped");

        // 10. Source: the editor asks SpineTail, and no longer refuses a project with no clips on its own.
        String src = new String(Files.readAllBytes(Paths.get(
                "app/src/main/java/com/fadcam/ui/faditor/FaditorEditorActivity.java")), "UTF-8").replace("\r\n", "\n");
        int at = src.indexOf("private boolean syncTrailingBlankForOverhang()");
        String body = at < 0 ? "" : src.substring(at, src.indexOf("\n    }\n", at));
        check(body.contains("SpineTail.plan("), "the editor's tail sync asks SpineTail");
        check(!body.contains("if (n == 0) return false;"), "the editor no longer skips a project with no clips");

        // 11. STF-a: the film's end leaves out the song and the black it brought; new clips never go after that black.
        tl = new Timeline();
        tl.addClip(clip(8_000));
        tl.addClip(clip(6_000));
        tl.addAudioClip(song(0, 20_000));
        tl.addClip(autoBlank(6_000));
        eq(SpineTail.filmEndMs(tl), 14_000, "the film ends with its last clip, not with the song");
        eq(SpineTail.realClipCount(tl), 2, "the automatic black is not one of the user's clips");
        tl.addTextOverlay(picture(12_000, 16_000));
        eq(SpineTail.filmEndMs(tl), 16_000, "a title that stays longer is still the film");
        eq(SpineTail.filmEndMs(new Timeline()), 0, "nothing to see has no end");

        // 12. STU-endadd: a small video added at the end makes the film as long as it lasts; one that was there before does not.
        tl = new Timeline();
        tl.addClip(clip(2_000));
        Clip small = clip(3_000);
        small.setOverlayStartMs(2_000);
        tl.addOverlayClip(small);
        eq(SpineTail.plan(tl).neededMs, 0, "a small video without the mark asks for no black, as before");
        eq(SpineTail.filmEndMs(tl), 2_000, "and the film ends where it did");
        tl.removeOverlayClip(small);
        AddedAtEnd.video(tl, small);
        tl.addOverlayClip(small);
        check(small.isHoldsFilm(), "a small video that starts at the film's end is marked");
        eq(SpineTail.plan(tl).neededMs, 3_000, "black under all of it");
        eq(SpineTail.filmEndMs(tl), 5_000, "the film ends with it");
        check(new Clip(small, "a").isHoldsFilm(), "a copy keeps the mark");
        tl.addClip(autoBlank(3_000));
        eq(SpineTail.plan(tl).neededMs, 3_000, "asked again with its black there: the same");
        Clip next = clip(2_000);
        next.setOverlayStartMs(5_000);
        AddedAtEnd.video(tl, next);
        tl.addOverlayClip(next);
        eq(SpineTail.plan(tl).neededMs, 5_000, "a second one at the new end: the film grows again");
        tl.removeOverlayClip(next);
        small.setOutPointMs(1_000);
        eq(SpineTail.plan(tl).neededMs, 1_000, "cut shorter, the black follows");
        small.setOverlayStartMs(500);
        eq(SpineTail.plan(tl).neededMs, 0, "drawn into the middle, the black goes");
        Clip before = clip(3_000);
        before.setOverlayStartMs(1_500);
        AddedAtEnd.video(tl, before);
        check(!before.isHoldsFilm(), "one that starts before the end is not marked");
        tl = new Timeline();
        tl.addClip(clip(2_000));
        small = clip(300_000);
        small.setOverlayStartMs(2_000);
        AddedAtEnd.video(tl, small);
        tl.addOverlayClip(small);
        p = SpineTail.plan(tl);
        check(p.neededMs == 300_000 && !p.capped, "five minutes of video are not cut to one (got " + p.neededMs + ")");
        tl = new Timeline();
        small = clip(4_000);
        small.setOverlayStartMs(0);
        AddedAtEnd.video(tl, small);
        tl.addOverlayClip(small);
        eq(SpineTail.plan(tl).neededMs, 4_000, "in an empty project it is the film");

        // 13. A sprite of one picture: at the end a picture's length, anywhere else to the end of the project.
        tl = new Timeline();
        tl.addClip(clip(2_000));
        eq(AddedAtEnd.spriteEndMs(tl, 2_000, 5_000), 7_000, "a sprite at the end gets a picture's length");
        eq(AddedAtEnd.spriteEndMs(tl, 1_000, 5_000), Long.MAX_VALUE, "in the middle it stays to the end");
        tl.addAudioClip(song(0, 20_000));
        eq(AddedAtEnd.spriteEndMs(tl, 2_000, 5_000), Long.MAX_VALUE, "under a longer song there is still film to come");

        System.out.println("SpineTailTest: " + pass + " pass, " + fail + " fail");
        if (fail > 0) System.exit(1);
    }
}
