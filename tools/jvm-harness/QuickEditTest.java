import com.fadcam.ui.player.edit.CopyNames;
import com.fadcam.ui.player.edit.EditRecipe;
import com.fadcam.ui.player.edit.EditTrail;
import com.fadcam.ui.player.edit.FrameMath;
import com.fadcam.ui.player.edit.KeepCut;
import com.fadcam.ui.player.edit.LookFilters;
import com.fadcam.ui.player.edit.MediaFacts;
import com.fadcam.ui.player.edit.QuickEdit;
import com.fadcam.ui.player.edit.QuickEditWords;
import com.fadcam.ui.player.edit.QuickEdits;
import com.fadcam.ui.player.edit.SteadyPath;
import com.fadcam.ui.player.edit.FacePath;
import com.fadcam.ui.player.edit.AutoFix;
import com.fadcam.ui.player.edit.CaptionCues;
import com.fadcam.ui.player.edit.FaceBlur;
import com.fadcam.ui.player.edit.LookOver;
import com.fadcam.ui.player.edit.MusicBed;
import com.fadcam.ui.player.edit.Steer;
import com.fadcam.ui.player.edit.TitleCard;
import com.fadcam.ui.player.edit.EditStack;
import com.fadcam.ui.player.edit.LiveLook;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PTK-1 (owner 12-17): the player toolkit's pure half. Every edit is a new copy with a logical name; the recipes
 * refuse what makes no sense in plain words; the cleanup offer only ever names copies the toolkit made. Before
 * 12-17 none of this existed (the test does not compile on older code).
 */
public final class QuickEditTest {
    private static int passed, failed;

    public static void main(String[] args) {
        names();
        catalogue();
        crops();
        straighten();
        shrink();
        keepCut();
        picky();
        looks();
        recipes();
        trail();
        words();
        liveLook();
        autoFix();
        captions();
        blurFaces();
        evenAndMute();
        musicAndTitle();
        looksOver();
        System.out.println("QuickEditTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void names() {
        eq(CopyNames.of("holiday.mp4", "trimmed", "mp4"), "holiday - trimmed.mp4", "trimmed copy");
        eq(CopyNames.of("holiday - trimmed.mp4", "B&W", "mp4"), "holiday - trimmed - B&W.mp4", "steps add up");
        eq(CopyNames.of("holiday - trimmed.mp4", "trimmed", "mp4"), "holiday - trimmed.mp4", "the same step twice says it once (the folder adds 2)");
        eq(CopyNames.of("voice note.m4a", "clean voice", "m4a"), "voice note - clean voice.m4a", "a sound keeps its kind");
        eq(CopyNames.of("clip.mp4", "GIF", "gif"), "clip - GIF.gif", "a GIF is a .gif");
        eq(CopyNames.of("v1.2 final", "small", "mp4"), "v1.2 final - small.mp4", "a dot inside a name is not an ending");
        String longName = CopyNames.of(repeat("a", 200) + ".mp4", "B&W", "mp4");
        check(longName.endsWith(" - B&W.mp4") && longName.length() <= 95, "a long name keeps its start and newest step: " + longName.length());
        eq(CopyNames.of("", "cut", "mp4"), "Video - cut.mp4", "no name still names it");
    }

    static void catalogue() {
        Set<String> ids = new HashSet<>();
        for (QuickEdit e : QuickEdits.all()) {
            check(ids.add(e.id), "one id each: " + e.id);
            check(!e.label.isEmpty() && !e.icon.isEmpty() && !e.hint.isEmpty() && !e.tag.isEmpty(), "words for " + e.id);
            check(e.tag.indexOf(':') < 0 && e.tag.indexOf('/') < 0, "a file name can hold the tag of " + e.id);
        }
        String[] batch1 = {"clean_voice", "cut_before", "cut_after", "cut_bit", "silences", "turn_right", "straighten",
                "crop_tall", "crop_square", "crop_wide", "look_bw", "look_warm", "look_cool", "look_film", "look_punchy",
                "look_faded", "shrink", "gif", "loop", "speed_fast", "slow_mo", "timelapse"};
        for (String id : batch1) check(QuickEdits.byId(id) != null, "batch 1 has " + id);
        int sound = QuickEdits.forFile(false).size();
        check(sound >= 7 && sound < QuickEdits.all().size(), "a sound file gets the sound tools only (" + sound + ")");
        for (QuickEdit e : QuickEdits.forFile(false)) check(!e.needsPicture, "no picture tool for a sound: " + e.id);
        QuickEdit cut = QuickEdits.byId(QuickEdits.CUT_BIT);
        check(cut.asks() && cut.values.size() == 2, "cut out a bit asks for two points");
        eq(String.valueOf(cut.value("from").start(12.0, 60.0)), "12.0", "from starts at the playhead");
        eq(String.valueOf(cut.value("to").start(12.0, 60.0)), "15.0", "to starts three seconds on");
        eq(String.valueOf(cut.value("to").start(59.0, 60.0)), "60.0", "never past the end");
        eq(String.valueOf(cut.value("to").top(60.0)), "60.0", "a time slider ends at the video's end");
        check(QuickEdits.byId(QuickEdits.CUT_BEFORE).atPlayhead() && QuickEdits.byId(QuickEdits.CUT_AFTER).atPlayhead(),
                "the flags act at the playhead from a player button");
        check(!cut.atPlayhead() && !QuickEdits.byId("look_bw").atPlayhead() && !QuickEdits.byId("turn_right").atPlayhead(),
                "only the flags skip the slider");
        QuickEdit lockE = QuickEdits.byId(QuickEdits.LOCK_EYES);
        check(lockE != null && lockE.needsPicture && lockE.asks() && QuickEdits.chatRow(true).contains(QuickEdits.LOCK_EYES),
                "Lock on my eyes: a picture tool in Joybot's first row, with room to move");
        check(QuickEdits.group("crop", true).size() == 5 && QuickEdits.group("crop", true).get(3).id.equals(QuickEdits.FOLLOW_TALL),
                "the crop group offers the two face-following crops after the plain ones");
        // eyes that never move need no correction; eyes that wander are put back
        double[][] stillE = new double[40][], wand = new double[40][];
        for (int i = 0; i < 40; i++) { stillE[i] = new double[]{600, 300, 0}; wand[i] = new double[]{600 + (i % 2 == 0 ? 30 : -30), 300, 0}; }
        double[][] ls = FacePath.lock(stillE, 1280, 720, 1.375), lw = FacePath.lock(wand, 1280, 720, 1.375);
        check(Math.abs(ls[10][0]) < 1e-9 && Math.abs(ls[10][1]) < 1e-9 && Math.abs(ls[10][2]) < 1e-9, "still eyes: no move");
        check(Math.abs(lw[10][0] - lw[11][0]) > 60, "wandering eyes are moved back each frame: " + lw[10][0] + " / " + lw[11][0]);
        check(Math.abs(FacePath.lock(new double[][]{{0, 0, 0}, {1280, 720, 0}, {640, 360, 0}}, 1280, 720, 1.2)[1][0]) <= 0.2 * 1280 / 2 + 1e-6,
                "the lock never moves past the zoom's edge");
        double[][] fe = new double[60][];
        for (int i = 0; i < 60; i++) fe[i] = new double[]{i < 30 ? 50 : 1250, 360, 0};
        int[][] fxy = FacePath.follow(fe, 1280, 720, 404, 720, 0.4, 30);
        boolean inside = true;
        for (int[] q : fxy) inside &= q[0] >= 0 && q[0] <= 1280 - 404 && q[1] == 0;
        check(inside && fxy[0][0] == 0 && fxy[59][0] == 876, "the follow crop stays inside the picture and reaches each side");
        check(Math.abs(fxy[30][0] - fxy[29][0]) < 200, "the follow crop glides, it doesn't jump: " + fxy[29][0] + " -> " + fxy[30][0]);
        java.util.List<FacePath.Sample> fs = new java.util.ArrayList<>();
        fs.add(new FacePath.Sample(0, null)); fs.add(new FacePath.Sample(1, new double[]{100, 100, 200, 100})); fs.add(new FacePath.Sample(2, null));
        fs.add(new FacePath.Sample(3, new double[]{300, 100, 400, 100}));
        double[][] ea = FacePath.eyesAt(fs, new double[]{0, 1, 2, 3, 4}, 0);
        check(ea[0][0] == 150 && ea[2][0] == 250 && ea[4][0] == 350, "missed faces are filled in between and held at the ends");
        check(FacePath.eyesAt(java.util.Collections.singletonList(new FacePath.Sample(0, null)), new double[]{0}, 0) == null, "no face at all says so");
        QuickEdit steady = QuickEdits.byId(QuickEdits.STEADY);
        check(steady != null && steady.needsPicture && steady.asks() && !steady.atPlayhead(), "Steady it: a picture tool with a strength");
        check(QuickEdits.chatRow(true).contains(QuickEdits.STEADY) && !QuickEdits.chatRow(false).contains(QuickEdits.STEADY),
                "Steady it sits in Joybot's first row for a video, not for a sound");
        String sv = SteadyPath.filter("/c/steady.txt", 1280, 720, 1.08);
        check(sv.equals("scale=1382:776,sendcmd=f='/c/steady.txt',rotate@st=a=0:c=black,crop@st=w=1280:h=720:x=51:y=28"), "steady filter: " + sv);
        check(Math.abs(EditRecipe.steadyAmount(map("amount", 60.0)) - 0.6) < 1e-9 && EditRecipe.steadyAmount(new HashMap<>()) == 0.6, "steady strength from the slider");
        // a still camera needs no correction; a steady pan is kept (only the shake goes)
        java.util.List<double[]> still = new java.util.ArrayList<>(), pan = new java.util.ArrayList<>(), shake = new java.util.ArrayList<>();
        for (int i = 0; i < 300; i++) { still.add(new double[3]); pan.add(new double[]{i == 0 ? 0 : 2, 0, 0}); shake.add(new double[]{i == 0 ? 0 : (i % 2 == 0 ? 6 : -6), 0, 0}); }
        double[][] cs = SteadyPath.corrections(still, 0.6, 30, 20, 0.01), cp = SteadyPath.corrections(pan, 0.6, 30, 20, 0.01), ck = SteadyPath.corrections(shake, 0.6, 30, 20, 0.01);
        check(Math.abs(cs[150][0]) < 1e-9 && Math.abs(cp[150][0]) < 0.01, "a still camera and a steady pan are left as they are");
        check(Math.abs(ck[150][0]) > 2 && Math.abs(ck[151][0]) > 2 && Math.signum(ck[150][0]) != Math.signum(ck[151][0]), "a shake is moved back each frame");
        double[] tt = SteadyPath.times("0.0667\n0.0000\n0.0333,\n");
        check(tt.length == 3 && tt[0] == 0 && tt[2] == 0.0667, "frame times sorted into display order");
        String cmd = SteadyPath.commands(new double[]{0, 0.0333}, new double[][]{{0, 0, 0}, {5, -2, 0.001}}, 4, 51, 29);
        check(cmd.startsWith("0.0000 rotate@st a 0.00000, crop@st x 51, crop@st y 29") && cmd.contains("0.0167 rotate@st a 0.00100, crop@st x 31, crop@st y 37"), "per-frame commands: " + cmd);
        // the phone's FFmpeg 6.0 files "crop@st" under "st" alone, newer ones under the whole name: say it to both
        check(cmd.contains("crop@st y 29, st a 0.00000, st x 51, st y 29;"), "commands reach the phone's FFmpeg too: " + cmd);
        eq(Steer.both("0.1 crop@a x 1;\n0.2 volume@bed volume 0.5000;\n"), "0.1 crop@a x 1, a x 1;\n0.2 volume@bed volume 0.5000, bed volume 0.5000;\n", "every steered filter is named both ways");
        check(Math.abs(FrameMath.steadyZoom(0) - 1.04) < 1e-9 && Math.abs(FrameMath.steadyZoom(1) - 1.12) < 1e-9, "steady trims 4% to 12%");
        eq(QuickEdits.byId("look_bw").action(), "player_edit_look_bw", "the action's name");
    }

    static void crops() {
        eq(Arrays.toString(FrameMath.crop(1920, 1080, 9, 16)), "[606, 1080, 656, 0]", "9:16 out of a wide video, centred");
        eq(Arrays.toString(FrameMath.crop(1080, 1920, 1, 1)), "[1080, 1080, 0, 420]", "square out of an upright video");
        eq(Arrays.toString(FrameMath.crop(1080, 1920, 16, 9)), "[1080, 606, 0, 656]", "16:9 out of an upright video");
        check(FrameMath.hasShape(1920, 1080, 16, 9), "1920x1080 is 16:9");
        check(!FrameMath.hasShape(1440, 1080, 16, 9), "4:3 is not");
        for (int[] s : new int[][]{{1918, 1078}, {720, 1280}, {641, 359}})
            for (int[] r : new int[][]{{9, 16}, {1, 1}, {16, 9}}) {
                int[] c = FrameMath.crop(s[0], s[1], r[0], r[1]);
                check(c[0] % 2 == 0 && c[1] % 2 == 0 && c[0] + c[2] <= s[0] && c[1] + c[3] <= s[1],
                        "even and inside: " + Arrays.toString(s) + " " + Arrays.toString(c));
            }
    }

    static void straighten() {
        near(FrameMath.straightenZoom(1920, 1080, 0), 1.0, 1e-9, "level needs no zoom");
        near(FrameMath.straightenZoom(1920, 1080, 5), Math.cos(Math.toRadians(5)) + Math.sin(Math.toRadians(5)) * 16 / 9.0, 1e-9, "5 degrees");
        near(FrameMath.straightenZoom(1920, 1080, -5), FrameMath.straightenZoom(1920, 1080, 5), 1e-12, "left as much as right");
    }

    static void shrink() {
        MediaFacts long1080 = new MediaFacts(120_000, 1920, 1080, 30, true, true, 16_000_000, "aac", 245_000_000, "mp4");
        FrameMath.Shrink s = FrameMath.shrink(long1080, 25);
        check(s.refusal == null, "two minutes fit under 25 MB");
        long total = (s.videoBitrate + s.audioBitrate) * 120 / 8;
        check(total <= 25_000_000 * 0.95 && total >= 25_000_000 * 0.85, "aims just under 25 MB: " + total);
        check(s.longSide > 0 && s.longSide < 1920, "a smaller picture at 1.4 Mbit/s: " + s.longSide);
        FrameMath.Shrink hour = FrameMath.shrink(new MediaFacts(3_600_000, 1920, 1080, 30, true, true, 0, "aac", 0, "mp4"), 25);
        check(hour.refusal != null, "an hour cannot fit under 25 MB");
        FrameMath.Shrink small = FrameMath.shrink(new MediaFacts(10_000, 640, 360, 30, true, true, 800_000, "aac", 1_000_000, "mp4"), 50);
        check(small.longSide == 0 && small.videoBitrate <= 800_000, "never bigger, never more bits than it had");
        Map<String, Double> v = new HashMap<>();
        v.put("mb", 25.0);
        refused(() -> EditRecipe.plan(QuickEdits.byId("shrink"), v, 0, new MediaFacts(10_000, 1920, 1080, 30, true, true, 0, "aac", 5_000_000, "mp4"), "in", "out"),
                "already", "already under the size says so");
    }

    static void keepCut() {
        List<double[]> k = KeepCut.without(10, 20, 60);
        eq(str(k), "[0.0-10.0, 20.0-60.0]", "cut 10..20 out of 60 s keeps the two ends");
        near(KeepCut.kept(k), 50, 1e-9, "50 s kept");
        eq(str(KeepCut.without(0, 5, 60)), "[5.0-60.0]", "cutting the start keeps the rest");
        eq(str(KeepCut.tidy(Arrays.asList(new double[]{5, 8}, new double[]{1, 3}, new double[]{2.5, 4}, new double[]{9, 9.01}), 60)),
                "[1.0-4.0, 5.0-8.0]", "sorted, merged, slivers dropped");
        String vf = KeepCut.video(KeepCut.without(10, 20, 60));
        eq(vf, "select='between(t,0.000,10.000)+between(t,20.000,60.000)',setpts='PTS-STARTPTS-(10.000*gte(T,20.000))/TB'",
                "each kept frame moves back by the gaps before it");
        check(KeepCut.audio(k).startsWith("aselect='") && KeepCut.audio(k).contains("asetpts='"), "the sound is cut the same way");
    }

    /** 12-22: a clip with no sound, a bit picked at the very end, a bit too long, a fast or tall clip. */
    static void picky() {
        java.util.Set<String> silent = new java.util.HashSet<>();
        for (QuickEdit e : QuickEdits.forFile(true)) if (!QuickEdits.forFile(true, false).contains(e)) silent.add(e.id);
        eq(new java.util.TreeSet<>(silent).toString(), "[captions, clean_voice, even_sound, mute, silences]", "what a silent clip isn't offered");
        MediaFacts quiet = new MediaFacts(20_000, 720, 1280, 30, true, false, 8_000_000, "", 20_000_000, "mp4");
        for (QuickEdit e : QuickEdits.forFile(true, false)) {
            if (!e.texts.isEmpty()) continue;
            Map<String, Double> v = new HashMap<>();
            v.put("angle", 5.0);
            try { EditRecipe.plan(e, v, 10, quiet, "in", "out"); }
            catch (EditRecipe.Refused r) { check(!r.getMessage().contains("sound"), e.id + " on a silent clip never talks of sound: " + r.getMessage()); }
            catch (IllegalStateException twoPass) { /* made by the runner */ }
        }
        check(!QuickEdits.chatRow(true, false).contains(QuickEdits.CLEAN_VOICE) && QuickEdits.chatRow(true, false).contains(QuickEdits.CUT_BIT)
                && QuickEdits.chatRow(true, false).contains("group:sound"), "the chat's first row for a silent clip");
        eq(QuickEdits.group("sound", true, false).size() + "", "1", "its sound row is Add music alone");
        QuickEdit gif = QuickEdits.byId(QuickEdits.GIF), loop = QuickEdits.byId(QuickEdits.LOOP), bit = QuickEdits.byId(QuickEdits.CUT_BIT);
        eq(gif.start(gif.value("from"), 20, 20) + " " + gif.start(gif.value("to"), 20, 20), "17.0 20.0", "a bit at the very end keeps its three seconds");
        eq(gif.start(gif.value("from"), 5, 20) + " " + gif.start(gif.value("to"), 5, 20), "5.0 8.0", "elsewhere it starts at the playhead");
        eq(bit.start(bit.value("from"), 1, 2) + " " + bit.start(bit.value("to"), 1, 2), "0.0 2.0", "a very short clip");
        Map<String, Double> none = new HashMap<>(), far = new HashMap<>();
        for (QuickEdit e : new QuickEdit[]{gif, loop, bit}) check(!EditRecipe.plan(e, none, 20, quiet, "in", "out").tries.isEmpty(), e.id + " at the very end works");
        far.put("from", 0.0); far.put("to", 20.0);
        check(EditRecipe.shortened(gif, far, 0, quiet).contains("first 15 s") && EditRecipe.shortened(loop, far, 0, quiet).contains("first 6 s"),
                "a bit cut short says so");
        check(EditRecipe.shortened(gif, none, 0, quiet) == null && EditRecipe.shortened(bit, far, 0, quiet) == null, "and only then");
        MediaFacts fast = new MediaFacts(20_000, 1080, 1920, 60, true, true, 20_000_000, "aac", 50_000_000, "mp4");
        check(String.join(" ", EditRecipe.plan(loop, none, 0, fast, "in", "out").tries.get(0)).contains("fps=30,"), "a 60 fps loop is held at 30");
        check(!String.join(" ", EditRecipe.plan(loop, none, 0, quiet, "in", "out").tries.get(0)).contains("fps=30,"), "a 30 fps one as it is");
        check(String.join(" ", EditRecipe.plan(gif, none, 0, fast, "in", "out").tries.get(0)).contains("scale=360:"), "a tall GIF is 360 wide");
    }

    static void looks() {
        for (String id : new String[]{"look_bw", "look_warm", "look_cool", "look_film", "look_punchy", "look_faded"}) {
            String f = LookFilters.of(id, 1.0);
            check(f != null && !f.isEmpty(), "a filter for " + id);
            check(!f.equals(LookFilters.of(id, 0.4)), "strength changes " + id);
        }
        double[] bw = LookFilters.yuv("look_bw", 1.0);
        check(bw[0] == 1 && bw[1] == 0 && bw[2] == 0 && bw[4] == 0, "full black and white keeps the light and has no colour");
        check(LookFilters.of("look_film", 1).endsWith(",noise=alls=8:allf=t") && LookFilters.of("look_punchy", 1).contains("unsharp")
                && LookFilters.finish("look_film") != null && LookFilters.finish("look_punchy") != null && LookFilters.finish("look_warm") == null,
                "what only the saved video gets is in its filter, and said");
        for (String id : new String[]{"look_bw", "look_warm", "look_cool", "look_film", "look_punchy", "look_faded"})
            check(!LookFilters.of(id, 1).contains("haldclut") && !LookFilters.of(id, 1).contains("colorbalance") && !LookFilters.of(id, 1).contains("curves"),
                    id + " works on the video's own channels");
        check(LookFilters.of("nope", 1) == null, "not a look");
    }

    static void recipes() {
        MediaFacts v = new MediaFacts(60_000, 1920, 1080, 30, true, true, 12_000_000, "aac", 90_000_000, "mp4");
        MediaFacts snd = new MediaFacts(60_000, 0, 0, 0, false, true, 0, "aac", 1_000_000, "m4a");
        Map<String, Double> none = new HashMap<>();
        refused(() -> EditRecipe.plan(QuickEdits.byId("cut_before"), none, 0.0, v, "in", "out"), "already the start", "trim at the start says so");
        refused(() -> EditRecipe.plan(QuickEdits.byId("cut_after"), none, 60.0, v, "in", "out"), "already the end", "trim at the end says so");
        refused(() -> EditRecipe.plan(QuickEdits.byId("crop_wide"), none, 0, v, "in", "out"), "already 16:9", "a 16:9 video is not cropped to 16:9");
        refused(() -> EditRecipe.plan(QuickEdits.byId("look_bw"), none, 0, snd, "in", "out"), "picture", "no look on a sound");
        refused(() -> EditRecipe.plan(QuickEdits.byId("straighten"), none, 0, v, "in", "out"), "level", "straighten at 0 says drag");
        refused(() -> EditRecipe.plan(QuickEdits.byId("speed"), map("times", 1.0), 0, v, "in", "out"), "normal speed", "speed 1 says so");
        refused(() -> EditRecipe.plan(QuickEdits.byId("cut_bit"), map2("from", 0.0, "to", 60.0), 0, v, "in", "out"), "whole thing", "cutting it all out refused");

        EditRecipe.Plan before = EditRecipe.plan(QuickEdits.byId("cut_before"), none, 12.5, v, "in.mp4", "out.mp4");
        check(before.tries.size() == 3 && before.tries.get(0).contains("h264_mediacodec") && before.tries.get(0).contains("nv12")
                && before.tries.get(1).contains("yuv420p") && before.tries.get(2).contains("mpeg4"), "the phone's encoder (NV12, then yuv420p), then MPEG-4");
        List<String> t0 = before.tries.get(0);
        check(t0.contains("-g") && "30".equals(t0.get(t0.indexOf("-g") + 1)), "the phone's encoder gets a key frame every second (the Note 9 refuses it without)");
        List<String> a = before.tries.get(0);
        check(a.indexOf("-ss") >= 0 && a.indexOf("-ss") < a.indexOf("-i") && "12.500".equals(a.get(a.indexOf("-ss") + 1)), "starts at the playhead, frame-exact");
        check(a.get(a.size() - 1).equals("out.mp4") && a.contains("+faststart"), "writes the copy, ready to stream");
        check(!a.contains("in.mp4") || a.indexOf("in.mp4") != a.size() - 1, "never writes over the source");
        EditRecipe.Plan after = EditRecipe.plan(QuickEdits.byId("cut_after"), none, 30, v, "in.mp4", "out.mp4");
        check(after.tries.size() == 1 && after.tries.get(0).contains("copy"), "delete after here copies, no re-encode");
        EditRecipe.Plan sndCut = EditRecipe.plan(QuickEdits.byId("cut_bit"), map2("from", 5.0, "to", 10.0), 0, snd, "in.m4a", "out.m4a");
        eq(sndCut.ext, "m4a", "a sound stays a sound");
        check(sndCut.tries.size() == 1 && sndCut.tries.get(0).contains("-af") && !sndCut.tries.get(0).contains("-vf"), "sound only filters");
        EditRecipe.Plan turn = EditRecipe.plan(QuickEdits.byId("turn_right"), none, 0, v, "in", "out");
        check(turn.tries.get(0).contains("transpose=1"), "turn right is a clockwise transpose");
        EditRecipe.Plan gif = EditRecipe.plan(QuickEdits.byId("gif"), map2("from", 2.0, "to", 40.0), 0, v, "in", "out.gif");
        eq(gif.ext, "gif", "a GIF");
        List<String> g = gif.tries.get(0);
        eq(g.get(g.indexOf("-t") + 1), "15.000", "a GIF is at most 15 s");
        EditRecipe.Plan slow = EditRecipe.plan(QuickEdits.byId("slow_mo"), none, 0, v, "in", "out");
        check(slow.tries.get(0).contains("setpts=PTS/0.500") && slow.tries.get(0).contains("atempo=0.500"), "slow motion halves picture and sound");
        for (double fps : new double[]{30, 60, 120}) {   // the encoder dropping frames by itself put the picture 1-2 frames behind its sound
            MediaFacts sf = new MediaFacts(v.durationMs, v.width, v.height, fps, true, true, 16_000_000, "aac", 245_000_000, "mp4");
            check(EditRecipe.plan(QuickEdits.byId("speed_fast"), none, 0, sf, "in", "out").tries.get(0)
                    .contains("setpts=PTS/2.000,fps=" + (fps < 60 ? "30.000" : "60.000")), "twice as fast from " + fps + " says its frame rate outright");
        }
        check(!slow.tries.get(0).toString().contains("fps="), "slow motion keeps every frame");
        EditRecipe.Plan lapse = EditRecipe.plan(QuickEdits.byId("timelapse"), map("times", 10.0), 0, v, "in", "out");
        check(lapse.tries.get(0).contains("-an") && lapse.tries.get(0).toString().contains("fps=30"), "a time-lapse drops the sound and extra frames");
        EditRecipe.Plan mix = EditRecipe.withSound(v, "in.mp4", "clean.m4a", "out.mp4");
        check(mix.tries.get(0).contains("1:a:0") && mix.tries.get(0).contains("copy"), "clean voice keeps the picture as it was");
        eq(EditRecipe.extFor(QuickEdits.byId("clean_voice"), snd), "m4a", "a cleaned sound file is a sound file");
    }

    static void trail() {
        // PTK-r (owner 12-18): edits are a recipe, so the trail only holds files written on purpose. The offer counts
        // "Save as new video" versions of one original; a GIF or a shrunk copy to send is a different thing, never
        // offered for removal (the 12-18 Note 9 bench binned 27 side copies under the old chain rule)
        EditTrail t = new EditTrail();
        t.made("a - GIF.gif", "a.mp4", "gif", 1);
        t.made("a - small.mp4", "a.mp4", "shrink", 2);
        t.made("a - B&W.mp4", "a.mp4", EditTrail.SAVE_NEW, 3);
        check(t.offer("a - B&W.mp4") == null, "one saved version: no offer");
        t.made("a - B&W - trimmed.mp4", "a.mp4", EditTrail.SAVE_NEW, 4);
        check(t.offer("a - B&W - trimmed.mp4") == null, "two saved versions: no offer");
        String last = "a - B&W - trimmed - warm.mp4";
        t.made(last, "a.mp4", EditTrail.SAVE_NEW, 5);
        EditTrail.Offer o = t.offer(last);
        check(o != null, "three saved versions of one original: Joybot offers to tidy");
        eq(o.original, "a.mp4", "the original is named");
        eq(o.between.toString(), "[a - B&W.mp4, a - B&W - trimmed.mp4]", "the older saved versions, never the GIF or the small copy");
        check(EditTrail.offerWords(o).contains("2 older saved versions"), "the words count them: " + EditTrail.offerWords(o));
        eq(EditTrail.toRemove(o, EditTrail.Choice.KEEP_ORIGINAL_AND_FINAL, true).toString(),
                "[a - B&W.mp4, a - B&W - trimmed.mp4]", "keep original + newest removes only the older versions");
        check(EditTrail.toRemove(o, EditTrail.Choice.ONLY_FINAL, true).contains("a.mp4"), "only the newest also removes the original");
        check(!EditTrail.toRemove(o, EditTrail.Choice.ONLY_FINAL, false).contains("a.mp4"), "an original outside the folder is never removed");
        check(EditTrail.toRemove(o, EditTrail.Choice.DONT_TOUCH, true).isEmpty(), "don't touch removes nothing");
        check(!t.madeHere("a.mp4") && !t.madeHere("somebody else.mp4"), "files the toolkit did not make are not its own");
        t.askedNow(last);
        t.made("a4.mp4", "a.mp4", EditTrail.SAVE_NEW, 6);
        check(t.offer("a4.mp4") == null, "after an answer it waits for three more");
        t.gone("a - B&W.mp4");
        t.made("a5.mp4", "a.mp4", EditTrail.SAVE_NEW, 7);
        t.made("a6.mp4", "a.mp4", EditTrail.SAVE_NEW, 8);
        EditTrail.Offer o2 = t.offer("a6.mp4");
        check(o2 != null && !o2.between.contains("a - B&W.mp4") && !o2.between.contains("a6.mp4"),
                "asks again after three more; a removed one is not offered again: " + (o2 == null ? "no offer" : o2.between));
        t.made("a5 - re.mp4", "a5.mp4", EditTrail.SAVE_NEW, 9);
        eq(t.originalOf("a5 - re.mp4"), "a.mp4", "a version saved from a saved version belongs to the same original");
        t.renamed("a.mp4", "b.mp4");
        eq(t.originalOf("a6.mp4"), "b.mp4", "a renamed original is followed");
        EditTrail back = EditTrail.load(t.save());
        eq(back.save(), t.save(), "the trail survives a save and load");
        EditTrail odd = new EditTrail();
        odd.made("tab\there.mp4", "new\nline.mp4", "x", 1);
        eq(EditTrail.load(odd.save()).originalOf("tab\there.mp4"), "new\nline.mp4", "odd characters survive");
        check(EditTrail.load("garbage\nL\tx").copiesOf("x").isEmpty(), "a damaged trail loads empty, no crash");
        t.forget("b.mp4");
        check(t.versionsOf("b.mp4").isEmpty() && t.originalOf("a6.mp4").equals("a6.mp4"), "forget drops every saved version of an original");
        t.made("b1.mp4", "b.mp4", EditTrail.SAVE_NEW, 10);
        t.made("b2.mp4", "b.mp4", EditTrail.SAVE_NEW, 11);
        check(t.offer("b2.mp4") == null, "after forget the count starts again: two saved versions, no offer");
        t.made("b3.mp4", "b.mp4", EditTrail.SAVE_NEW, 12);
        check(t.offer("b3.mp4") != null && t.offer("b3.mp4").between.size() == 2, "and the third brings it with the two new ones");
    }

    static void words() {
        String[][] cases = {
                {"steady this shaky video", "steady"}, {"stabilise it", "steady"},
                {"lock on my eyes", "lock_eyes"}, {"can you lock onto my face", "lock_eyes"},
                {"crop it so it follows my face", "follow_tall"}, {"square crop that follows my face", "follow_square"},
                {"make it black and white", "look_bw"}, {"B&W please", "look_bw"}, {"give it a warm look", "look_warm"},
                {"clean up my voice", "clean_voice"}, {"get rid of the background noise", "clean_voice"},
                {"cut the silences", "silences"}, {"remove the pauses", "silences"},
                {"delete everything before here", "cut_before"}, {"trim the end", "cut_after"},
                {"cut out this bit", "cut_bit"}, {"crop it 9:16", "crop_tall"}, {"make it square", "crop_square"},
                {"crop it", "group:crop"}, {"it's upside down", "turn_over"}, {"straighten it", "straighten"},
                {"rotate it", "group:turn"}, {"shrink it to send", "shrink"}, {"make a gif", "gif"},
                {"boomerang", "loop"}, {"time lapse", "timelapse"}, {"slow motion", "slow_mo"},
                {"give it a look", "group:looks"}};
        for (String[] c : cases) eq(QuickEditWords.match(c[0]), c[1], "\"" + c[0] + "\"");
        check(QuickEditWords.match("play it faster") == null, "\"play it faster\" is the player's speed, not a copy");
        check(QuickEditWords.match("what's this video about?") == null, "a question is not an edit");
        for (String g : new String[]{"turn", "crop", "looks", "gif", "speed"})
            check(!QuickEdits.group(g, true).isEmpty(), "group " + g + " has tools");
        check(QuickEdits.group("crop", false).isEmpty(), "no crops for a sound");
        eq(QuickEdits.group("speed", false).size() + "", "3", "a sound gets 2x, slow motion, any speed (no time-lapse)");
        List<String> row = QuickEdits.chatRow(true);
        eq(row.get(0), "clean_voice", "Clean my voice leads the row");
        check(row.size() <= 14 && row.contains("group:looks") && row.contains("group:words")
                && QuickEdits.group("words", true).get(0).id.equals(QuickEdits.CAPTIONS), "a short first row with groups (Captions leads its own): " + row);
        for (String id : QuickEdits.chatRow(false))
            check(id.startsWith("group:") ? !QuickEdits.group(id.substring(6), false).isEmpty() : !QuickEdits.byId(id).needsPicture,
                    "a sound's row offers only what works on a sound: " + id);
        EditTrail t = new EditTrail();
        t.made("b", "a", EditTrail.SAVE_NEW, 1); t.made("c", "a", EditTrail.SAVE_NEW, 2); t.made("d", "a", EditTrail.SAVE_NEW, 3);
        String w = EditTrail.offerWords(t.offer("d"));
        check(w.startsWith("You've saved a few versions of this. Keep only your original and the newest, and remove the 2 older saved versions?"),
                "plain words: " + w);
    }

    static EditStack.Step st(String id, String arg, double v, double at) {
        Map<String, Double> m = new HashMap<>();
        if (arg != null) m.put(arg, v);
        return new EditStack.Step(id, m, at);
    }

    /** PTK-r (12-18): the cheap end of a recipe is shown live on the player; the rest is the one render. */
    static void liveLook() {
        MediaFacts hd = new MediaFacts(20000, 1280, 720, 30, true, true, 8_000_000, "aac", 20_000_000, "mp4");
        List<EditStack.Step> r = new ArrayList<>(Arrays.asList(st(QuickEdits.LOOK_WARM, "amount", 60, 0),
                st(QuickEdits.CUT_BEFORE, null, 0, 5), st(QuickEdits.TURN_RIGHT, null, 0, 0),
                st(QuickEdits.CROP_SQUARE, null, 0, 0), st(QuickEdits.LOOK_BW, "amount", 100, 0)));
        eq(String.valueOf(LiveLook.bakedCount(r)), "0", "nothing is rendered: the warm look is live too");
        r.set(0, st(QuickEdits.AUTO_FIX, "amount", 60, 0));
        eq(String.valueOf(LiveLook.bakedCount(r)), "1", "only the auto fix is rendered; the trim, turn, crop and B&W are live");
        LiveLook l = LiveLook.of(r, hd);
        check(l.startS == 5 && l.endS < 0, "delete before 5 s plays the render from 5 s: " + l.startS + ".." + l.endS);
        check(l.ops.size() == 3 && l.ops.get(0).kind == LiveLook.Kind.TURN && l.ops.get(0).amount == -90
                && l.ops.get(1).kind == LiveLook.Kind.CROP && l.ops.get(2).kind == LiveLook.Kind.COLOUR && l.ops.get(2).amount == 1.0,
                "turn right (90 degrees clockwise), then the square crop, then full black and white, in the recipe's order");
        LiveLook.Op crop = l.ops.get(1);
        check(crop.inW == 720 && crop.inH == 1280 && crop.cw == 720 && crop.ch == 720 && crop.cy == 280,
                "the square is cut from the turned picture (720x1280, top at 280): " + crop.inW + "x" + crop.inH + " " + crop.cw + "x" + crop.ch + "@" + crop.cx + "," + crop.cy);
        float[] ndc = crop.ndc();
        check(Math.abs(ndc[0] + 1) < 1e-6 && Math.abs(ndc[1] - 1) < 1e-6 && Math.abs(ndc[2] + 0.5625f) < 1e-6 && Math.abs(ndc[3] - 0.5625f) < 1e-6,
                "the crop in the GPU's coordinates: " + Arrays.toString(ndc));
        check(l.out.width == 720 && l.out.height == 720 && l.out.durationMs == 15000, "the player shows 720x720, 15 s: " + l.out);
        LiveLook two = LiveLook.of(Arrays.asList(st(QuickEdits.CUT_BEFORE, null, 0, 5), st(QuickEdits.CUT_AFTER, null, 0, 10)), hd);
        check(two.baked == 0 && two.startS == 5 && two.endS == 15 && two.out.durationMs == 10000,
                "trims add up: after 5 s off the start, 'delete after 10 s' ends at 15 s of the file: " + two.startS + ".." + two.endS);
        LiveLook heavyLast = LiveLook.of(Arrays.asList(st(QuickEdits.CROP_TALL, null, 0, 0), st(QuickEdits.CLEAN_VOICE, null, 0, 0)), hd);
        check(heavyLast.baked == 2 && heavyLast.isEmpty(), "a heavy step after cheap ones bakes them all (the clean-up hears the cropped clip)");
        LiveLook tilt = LiveLook.of(Arrays.asList(st(QuickEdits.STRAIGHTEN, "angle", 5, 0)), hd);
        check(tilt.ops.get(0).kind == LiveLook.Kind.STRAIGHTEN && Math.abs(tilt.ops.get(0).zoom - FrameMath.straightenZoom(1280, 720, 5)) < 1e-9
                && tilt.out.width == 1280, "straighten grows just enough to hide the corners, same size");
        check(!LiveLook.live(QuickEdits.SPEED) && !LiveLook.live(QuickEdits.CUT_BIT) && LiveLook.live(QuickEdits.LOOK_FILM),
                "speed and cutting out a bit stay rendered; the colour looks show at once");
        for (String id : new String[]{QuickEdits.LOOK_WARM, QuickEdits.LOOK_COOL, QuickEdits.LOOK_FILM, QuickEdits.LOOK_PUNCHY, QuickEdits.LOOK_FADED}) {
            double[] c = LiveLook.of(Arrays.asList(st(id, "amount", 100, 0)), hd).colour(), faint = LiveLook.of(Arrays.asList(st(id, "amount", 10, 0)), hd).colour();
            double grey = 0.5, dr = c[0] * grey + c[1] * grey + c[2] * grey + c[3] - grey, db = c[8] * grey + c[9] * grey + c[10] * grey + c[11] - grey;
            check(id.equals(QuickEdits.LOOK_WARM) ? dr > 0.02 && db < -0.02 : id.equals(QuickEdits.LOOK_COOL) ? dr < 0 && db > 0.02 : Math.abs(dr) < 0.05 && Math.abs(db) < 0.05,
                    id + " tints a middle grey the right way: red " + dr + ", blue " + db);
            for (int i = 0; i < 12; i++) check(Math.abs(faint[i] - (i % 5 == 0 ? 1 : 0)) < 0.06, id + " at 10 is faint");
        }
        double[] both = LiveLook.of(Arrays.asList(st(QuickEdits.LOOK_WARM, "amount", 100, 0), st(QuickEdits.LOOK_BW, "amount", 100, 0)), hd).colour();
        check(Math.abs(both[3] - both[7]) < 1e-9 && Math.abs(both[0] - both[8]) < 1e-9 && Math.abs(both[1] - both[5]) < 1e-9, "warm then black and white is grey: in the recipe's order");
        check(LiveLook.of(new ArrayList<>(), hd).isEmpty(), "no steps: nothing live");
        // the geometry the player draws must be the render's: turn right is FFmpeg's transpose=1, the crop its window
        double[] m = l.affine();
        at(m, 0, 0, 720, -280, "turn right + square: the top-left corner goes to the top right, above the square");
        at(m, 1280, 0, 720, 1000, "turn right + square: the top-right corner goes to the bottom right, below the square");
        at(m, 640, 360, 360, 360, "turn right + square: the middle stays the middle of the 720x720");
        check(l.moves() && Math.abs(l.colour()[0] - l.colour()[4]) < 1e-9 && l.baseW == 1280 && l.baseH == 720, "it moves the picture, fully grey, drawn on the 1280x720 render");
        double[] left = LiveLook.of(Arrays.asList(st(QuickEdits.TURN_LEFT, null, 0, 0)), hd).affine();
        at(left, 0, 0, 0, 1280, "turn left (transpose=2): the top-left corner goes to the bottom left");
        double[] over = LiveLook.of(Arrays.asList(st(QuickEdits.TURN_OVER, null, 0, 0)), hd).affine();
        at(over, 0, 0, 1280, 720, "upside down: the top-left corner goes to the bottom right");
        double[] t = tilt.affine();
        double z = tilt.ops.get(0).zoom;
        at(t, 740, 360, 640 + 100 * z * Math.cos(Math.toRadians(5)), 360 + 100 * z * Math.sin(Math.toRadians(5)),
                "straighten +5: turned clockwise (FFmpeg's rotate) and grown about the middle");
        LiveLook bwOnly = LiveLook.of(Arrays.asList(st(QuickEdits.LOOK_BW, "amount", 40, 0)), hd);
        check(!bwOnly.moves() && Math.abs(bwOnly.colour()[0] - (0.6 + 0.4 * 0.2126)) < 1e-9 && tilt.colour() == null, "black and white at 40 only greys the picture");
    }

    static void autoFix() {
        // PTK-14: a dark, bluish shot (an indoor evening) is brightened and the blue cast taken off; a balanced,
        // well exposed shot is left alone ("it looks right already")
        byte[] dark = frame(4000, 30, 40, 72, 50);
        AutoFix.Stats ds = AutoFix.stats(dark, 4000);
        check(ds.b > ds.r + 20 && ds.mid < 70, "the dark blue frame reads dark and blue: " + ds);
        AutoFix.Fix fx = AutoFix.of(ds, 1.0);
        check(fx.needed(), "it needs fixing");
        check(fx.gb < 1 && fx.gr > 1, "less blue, more red: gains " + fx.gr + " " + fx.gg + " " + fx.gb);
        double[] m = fx.apply(ds.r, ds.g, ds.b);
        double spread = Math.max(m[0], Math.max(m[1], m[2])) - Math.min(m[0], Math.min(m[1], m[2]));
        check(spread < 10, "after the fix the average is near grey: " + Arrays.toString(m));
        double y = 0.2126 * m[0] + 0.7152 * m[1] + 0.0722 * m[2];
        check(y > 95 && y < 145, "and its middle tone near the middle: " + y);
        String w = fx.words();
        check(w.contains("brighter") && w.contains("less blue"), "Joybot says what it did: " + w);
        String f = fx.filter();
        check(f.startsWith("lutrgb=r='") && f.contains(":g='") && f.contains(":b='") && !f.contains("NaN"), "one exact colour filter: " + f);
        AutoFix.Fix half = AutoFix.of(ds, 0.5);
        double[] hm = half.apply(ds.r, ds.g, ds.b);
        check(hm[2] - hm[0] > spread && hm[2] - hm[0] < ds.b - ds.r, "half strength goes half way: " + Arrays.toString(hm));
        check(!AutoFix.of(ds, 0).needed(), "no strength: nothing to do");
        byte[] fine = gradient(4000);
        check(!AutoFix.of(AutoFix.stats(fine, 4000), 1.0).needed(), "a balanced, well exposed frame is left alone");
        byte[] warm = frame(4000, 150, 120, 80, 60);
        AutoFix.Fix wf = AutoFix.of(AutoFix.stats(warm, 4000), 1.0);
        check(wf.needed() && wf.words().contains("less orange"), "an orange cast is called orange: " + wf.words());
        check(AutoFix.of(AutoFix.stats(new byte[0], 0), 1.0) != null && !AutoFix.of(AutoFix.stats(new byte[0], 0), 1.0).needed(),
                "no pixels: nothing to do, no crash");
        check(QuickEdits.byId(QuickEdits.AUTO_FIX) != null && !LiveLook.live(QuickEdits.AUTO_FIX), "Auto fix is a tool, rendered (it reads the clip)");
        eq(QuickEditWords.match("fix the colours, it's too dark"), QuickEdits.AUTO_FIX, "\"too dark\" finds Auto fix");
        eq(QuickEditWords.match("how do I blur a face"), QuickEdits.BLUR_FACES, "\"blur a face\" finds Blur faces");
        eq(QuickEditWords.match("take out the wind"), QuickEdits.CLEAN_VOICE, "\"the wind\" finds Clean my voice");
        eq(QuickEditWords.match("how do I slow down a video"), QuickEdits.SLOW, "\"slow down a video\" finds Slow motion");
        eq(QuickEditWords.match("auto fix this"), QuickEdits.AUTO_FIX, "\"auto fix\" finds it");
    }

    static void captions() {
        // PTK-17: words with times become short caption lines, broken at pauses and sentence ends, never too long to read
        List<CaptionCues.Word> w = new ArrayList<>();
        String said = "hello and welcome to the channel. today we are making bread with my little helper who loves flour";
        double t = 0.5;
        for (String x : said.split(" ")) {
            w.add(new CaptionCues.Word(x, t, t + 0.3));
            t += 0.38;
            if (x.endsWith("channel.")) t += 1.0;   // a breath after the sentence
        }
        List<CaptionCues.Cue> c = CaptionCues.of(w);
        check(c.size() >= 3, "the words make several lines: " + c.size());
        eq(c.get(0).text, "hello and welcome to the channel.", "the first line ends with the sentence");
        boolean fits = true, timed = true;
        for (int i = 0; i < c.size(); i++) {
            CaptionCues.Cue q = c.get(i);
            fits &= q.text.length() <= CaptionCues.MAX_CHARS && q.end - q.start <= CaptionCues.MAX_S + 0.41;
            timed &= q.end > q.start && (i == 0 || q.start >= c.get(i - 1).end - 1e-9);
        }
        check(fits, "every line is short enough to read");
        check(timed, "lines follow each other and never overlap");
        StringBuilder all = new StringBuilder();
        for (CaptionCues.Cue q : c) all.append(all.length() == 0 ? "" : " ").append(q.text);
        eq(all.toString(), said, "every word is shown once, in order");
        // the phone's FFmpeg has no subtitle filter: each line is a picture, shown for its own time, a clear one between
        String list = CaptionCues.list(c, 60);
        String[] ls = list.split("\n");
        eq(ls[0], "ffconcat version 1.0", "a timed list of pictures");
        check(ls[1].equals("file 'clear.png'") && ls[2].equals("duration 0.500") && ls[3].equals("file 'line-0.png'"), "nothing until the first word at 0.5 s: " + ls[2]);
        double sum = 0;
        for (String x : ls) if (x.startsWith("duration ")) sum += Double.parseDouble(x.substring(9));
        check(Math.abs(sum - 60) < 0.02 && ls[ls.length - 1].equals("file 'clear.png'"), "the list lasts as long as the video and ends clear: " + sum);
        check(CaptionCues.of(new ArrayList<>()).isEmpty(), "no words: no lines");
        check(QuickEdits.byId(QuickEdits.CAPTIONS) != null && QuickEdits.byId(QuickEdits.CAPTIONS).needsPicture, "Captions is a tool for videos");
        eq(QuickEditWords.match("add captions please"), QuickEdits.CAPTIONS, "\"captions\" finds it");
        eq(QuickEditWords.match("put subtitles on it"), QuickEdits.CAPTIONS, "\"subtitles\" finds it");
    }

    static void blurFaces() {
        // PTK-18: faces found in each frame become up to four blur windows that follow them, hold through a missed frame
        // and hide when a face has really gone
        List<FaceBlur.Frame> fr = new ArrayList<>();
        double fps = 30;
        for (int i = 0; i < 150; i++) {
            double t = i / fps;
            List<double[]> b = new ArrayList<>();
            double ax = 200 + i * 2;                              // face A walks right
            if (i % 10 != 5) b.add(new double[]{ax, 200, ax + 120, 340});   // one missed look in ten
            if (i < 60) b.add(new double[]{900, 300, 1000, 420});            // face B leaves after 2 s
            fr.add(new FaceBlur.Frame(t, b));
        }
        FaceBlur.Plan p = FaceBlur.plan(fr, 1280, 720);
        eq(p.faces(), 2, "two faces, two blur windows");
        int a = p.xy[0][0][0] < p.xy[1][0][0] ? 0 : 1, bb = 1 - a;
        boolean held = true, follows = true, inside = true;
        for (int i = 0; i < 150; i++) {
            held &= p.xy[a][i][2] == 1;
            double cx = p.xy[a][i][0] + p.size[a] / 2.0;
            follows &= Math.abs(cx - (260 + i * 2)) < 6;
            for (int k = 0; k < 2; k++)
                inside &= p.xy[k][i][0] >= 0 && p.xy[k][i][1] >= 0 && p.xy[k][i][0] + p.size[k] <= 1280 && p.xy[k][i][1] + p.size[k] <= 720;
        }
        check(held, "a missed look never uncovers the face");
        check(follows, "the window follows the walking face");
        check(inside, "windows stay inside the picture");
        check(p.size[a] >= 140 * 1.3 && p.size[a] % 2 == 0, "the window is bigger than the face, and even: " + p.size[a]);
        check(p.xy[bb][59][2] == 1 && p.xy[bb][59 + 10][2] == 1 && p.xy[bb][59 + 30][2] == 0, "a face that left stays covered a moment, then the window hides");
        String cmds = FaceBlur.commands(p, 1280);
        check(cmds.startsWith("0.0000 ") && cmds.contains("crop@fb0 x ") && cmds.contains("overlay@fo1 x 1282") && cmds.contains(", fb0 x ") && cmds.contains(", fo1 x 1282"), "sendcmd lines move the windows and park a hidden one off the picture");
        check(cmds.split("\n").length < 150 * 2, "a line only when something moved: " + cmds.split("\n").length);
        String vf = FaceBlur.filter("C:/x/cmds.txt", p, 0.8);
        check(vf.startsWith("sendcmd=f=C\\\\:/x/cmds.txt,split=3[fbm][fbc0][fbc1];") && vf.contains("crop@fb0=w=" + p.size[0]) && vf.contains("boxblur=")
                && vf.contains("overlay@fo1=") && !vf.endsWith("]"), "one filter: split, crop and blur each face, overlay back: " + vf);
        check(FaceBlur.plan(new ArrayList<>(), 1280, 720).faces() == 0, "no faces, nothing to blur");
        List<FaceBlur.Frame> many = new ArrayList<>();
        List<double[]> six = new ArrayList<>();
        for (int k = 0; k < 6; k++) six.add(new double[]{k * 200 + 10, 100, k * 200 + 90, 180});
        many.add(new FaceBlur.Frame(0, six));
        eq(FaceBlur.plan(many, 1280, 720).faces(), FaceBlur.MAX_FACES, "at most four faces are blurred (the biggest)");
        check(QuickEdits.byId(QuickEdits.BLUR_FACES) != null && QuickEdits.byId(QuickEdits.BLUR_FACES).needsPicture, "Blur faces is a picture tool");
        eq(QuickEditWords.match("blur the faces"), QuickEdits.BLUR_FACES, "\"blur the faces\" finds it");
        eq(QuickEditWords.match("hide their faces"), QuickEdits.BLUR_FACES, "\"hide their faces\" finds it");
    }

    static void evenAndMute() {
        // PTK-16: quiet words come up to meet the loud ones, then Studio's loudness pass sets the level; mute drops the sound
        MediaFacts v = new MediaFacts(10_000, 1280, 720, 30, true, true, 5_000_000, "aac", 6_000_000, "mp4");
        String muted = String.join(" ", EditRecipe.plan(QuickEdits.byId(QuickEdits.MUTE), new HashMap<>(), 0, v, "in.mp4", "out.mp4").tries.get(0));
        check(muted.contains("-map 0:v:0") && muted.contains("-an") && muted.contains("-c copy"), "Mute copies the picture and drops the sound: " + muted);
        refused(() -> EditRecipe.plan(QuickEdits.byId(QuickEdits.MUTE), new HashMap<>(), 0,
                new MediaFacts(10_000, 1280, 720, 30, true, false, 5_000_000, null, 6_000_000, "mp4"), "in.mp4", "out.mp4"), "no sound", "a video with no sound says so");
        check(!QuickEdits.byId(QuickEdits.MUTE).forSound, "Mute is not offered on a sound file");
        check(QuickEdits.byId(QuickEdits.EVEN_SOUND).forSound, "Even out the sound works on a sound file too");
        String even = String.join(" ", EditRecipe.evenSound("in.mp4", "out.flac", 0.6).tries.get(0));
        check(even.contains("dynaudnorm=") && even.contains("-vn") && even.contains("flac"), "the levelled sound is lossless, sound only: " + even);
        check(EditRecipe.evenGain(0.2) < EditRecipe.evenGain(1.0) && EditRecipe.evenGain(1.0) <= 12, "how much sets how far quiet words may come up");
        eq(QuickEditWords.match("even out the loudness"), QuickEdits.EVEN_SOUND, "\"even out the loudness\" finds it");
        eq(QuickEditWords.match("it is too quiet"), QuickEdits.EVEN_SOUND, "\"too quiet\" finds it");
        eq(QuickEditWords.match("remove the sound"), QuickEdits.MUTE, "\"remove the sound\" finds mute");
        eq(QuickEditWords.match("remove the silences"), QuickEdits.SILENCES, "silences still mean silences");
        eq(QuickEditWords.match("remove the quiet bits"), QuickEdits.SILENCES, "quiet bits still mean silences");
    }

    static void musicAndTitle() {
        // PTK-16 music: Studio's Ducker gives a few points; the bed follows them in small steps
        List<double[]> kf = new ArrayList<>();
        kf.add(new double[]{1.0, 1.0}); kf.add(new double[]{1.2, 0.25}); kf.add(new double[]{3.0, 0.25}); kf.add(new double[]{3.4, 1.0});
        check(Math.abs(MusicBed.at(kf, 0.5) - 1) < 1e-9 && Math.abs(MusicBed.at(kf, 1.1) - 0.625) < 1e-9
                && Math.abs(MusicBed.at(kf, 2) - 0.25) < 1e-9 && Math.abs(MusicBed.at(kf, 9) - 1) < 1e-9, "the level glides between the points and holds outside them");
        String cmds = MusicBed.commands(kf, 0.4, 5);
        check(cmds.startsWith("0.000 volume@bed volume 0.4000, bed volume 0.4000;") && cmds.contains("volume 0.1000;"), "level times duck: " + cmds.split("\n")[0]);
        check(cmds.split("\n").length < 60, "commands only while the level moves: " + cmds.split("\n").length);
        int[] env = MusicBed.envelope(new byte[]{0, 0, 0, 64, 0, 0, 0, 0}, 2);
        check(env.length == 2 && env[0] > 10000 && env[1] == 0, "the voice's loudness, one number a slice");
        QuickEdit mu = QuickEdits.byId(QuickEdits.MUSIC), ti = QuickEdits.byId(QuickEdits.TITLE);
        check(mu.forSound && mu.asks() && !mu.atPlayhead() && mu.texts.size() == 1 && mu.texts.get(0).kind == QuickEdit.Text.Kind.SOUND, "Add music asks for a song");
        check(ti.needsPicture && ti.asks() && ti.texts.size() == 3, "Title or logo asks for words and a picture");
        eq(QuickEditWords.match("add some music"), QuickEdits.MUSIC, "\"add some music\" finds it");
        eq(QuickEditWords.match("put a title on it"), QuickEdits.TITLE, "\"title\" finds it");
        eq(QuickEditWords.match("add my logo"), QuickEdits.TITLE, "\"logo\" finds it");
        // PTK-19: words wrap inside the picture, codes can't ride in, and the card is gone after its time
        String fc = TitleCard.filter(1280, 720, 3, true, true, false);
        check(fc.contains("[1:v]") && fc.contains("[2:v]") && fc.contains("overlay") && fc.contains("fade=t=out:st=2.50") && fc.endsWith("[v]"), "logo and words fade in and out: " + fc);
        check(!TitleCard.filter(1280, 720, 3, false, true, false).contains("[2:v]"), "words alone are one more input");
        check(TitleCard.filter(1280, 720, 3, true, false, false).endsWith("[v]"), "a logo alone works");
    }

    static void looksOver() {
        // PTK-15: a MusicScape look laid over the picture as light, drawn no bigger than it needs to be
        int[] s = LookOver.size(1920, 1080);
        check(s[0] == 960 && s[1] == 540, "a wide video's look is drawn at 960 x 540: " + s[0] + "x" + s[1]);
        s = LookOver.size(720, 1280);
        check(s[1] == 960 && s[0] == 540, "a tall one at 540 x 960: " + s[0] + "x" + s[1]);
        s = LookOver.size(640, 360);
        check(s[0] == 640 && s[1] == 360, "a small one at its own size");
        check(LookOver.fps(60) == 30 && LookOver.fps(24) == 24 && LookOver.fps(0) == 30, "at most 30 pictures a second");
        QuickEdit lo = QuickEdits.byId(QuickEdits.SOUND_LOOK);
        check(lo.needsPicture && lo.texts.size() == 1 && lo.texts.get(0).kind == QuickEdit.Text.Kind.SOUND_LOOK, "Music look asks which look");
        check(QuickEdits.byId(QuickEdits.TITLE).texts.get(2).kind == QuickEdit.Text.Kind.TITLE_LOOK, "the title asks how its words look");
        boolean inGroup = false;
        for (QuickEdit e : QuickEdits.group(QuickEditWords.GROUP_LOOKS, true)) inGroup |= e.id.equals(QuickEdits.SOUND_LOOK);
        check(inGroup, "Music look sits with the looks");
        eq(QuickEditWords.match("add a visualizer"), QuickEdits.SOUND_LOOK, "\"visualizer\" finds it");
        eq(QuickEditWords.match("put a musicscape look on it"), QuickEdits.SOUND_LOOK, "\"musicscape\" finds it");
        List<String> strip = new java.util.ArrayList<>();
        for (QuickEdit e : QuickEdits.all()) strip.add(e.id);
        eq(strip.subList(0, 5) + "", "[clean_voice, cut_before, cut_after, cut_bit, silences]", "the player's strip opens on the flags, as it always has");
        // everything is a button in Joybot's row too, not only words to know
        List<String> served = new java.util.ArrayList<>();
        for (String id : QuickEdits.chatRow(true)) {
            if (id.startsWith("group:")) for (QuickEdit e : QuickEdits.group(id.substring(6), true)) served.add(e.id);
            else served.add(id);
        }
        for (QuickEdit e : QuickEdits.all()) check(served.contains(e.id), "Joybot's row serves " + e.id);
        check(QuickEdits.chatRow(false).contains("group:sound"), "a sound file gets the sound tools");
        eq(QuickEditWords.match("show me the sound tools"), "group:sound", "\"sound tools\" lists them");
        eq(TitleCard.wrap("one two three four five", 9), "one two\nthree\nfour five", "a styled title wraps by words");
        eq(TitleCard.wrap("supercalifragilistic day", 9), "supercalifragilistic\nday", "a long word stays whole");
    }

    /** {@code n} pixels around (r, g, b), each varied by up to +-spread (a seeded pattern, not random). */
    static byte[] frame(int n, int r, int g, int b, int spread) {
        byte[] out = new byte[n * 3];
        for (int i = 0; i < n; i++) {
            int d = (int) Math.round(spread * Math.sin(i * 0.37) * Math.cos(i * 0.011));
            out[i * 3] = (byte) Math.max(0, Math.min(255, r + d));
            out[i * 3 + 1] = (byte) Math.max(0, Math.min(255, g + d));
            out[i * 3 + 2] = (byte) Math.max(0, Math.min(255, b + d));
        }
        return out;
    }

    /** Grey from black to white: balanced and using the whole range. */
    static byte[] gradient(int n) {
        byte[] out = new byte[n * 3];
        for (int i = 0; i < n; i++) {
            byte v = (byte) Math.round(255.0 * i / (n - 1));
            out[i * 3] = v; out[i * 3 + 1] = v; out[i * 3 + 2] = v;
        }
        return out;
    }

    static void at(double[] m, double x, double y, double wx, double wy, String what) {
        double gx = m[0] * x + m[1] * y + m[2], gy = m[3] * x + m[4] * y + m[5];
        check(Math.abs(gx - wx) < 1e-6 && Math.abs(gy - wy) < 1e-6, what + ": (" + gx + ", " + gy + ")");
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    interface Run { void go(); }

    static void refused(Run r, String words, String what) {
        try {
            r.go();
            check(false, what + " (it was not refused)");
        } catch (EditRecipe.Refused e) {
            check(e.getMessage().contains(words), what + ": " + e.getMessage());
        }
    }

    static Map<String, Double> map(String k, double v) { Map<String, Double> m = new HashMap<>(); m.put(k, v); return m; }

    static Map<String, Double> map2(String k, double v, String k2, double v2) { Map<String, Double> m = map(k, v); m.put(k2, v2); return m; }

    static String str(List<double[]> rs) {
        List<String> s = new ArrayList<>();
        for (double[] r : rs) s.add(r[0] + "-" + r[1]);
        return s.toString();
    }

    static String repeat(String s, int n) { StringBuilder b = new StringBuilder(); for (int i = 0; i < n; i++) b.append(s); return b.toString(); }

    static void near(double got, double want, double tol, String what) { check(Math.abs(got - want) <= tol, what + " (got " + got + ", want " + want + ")"); }

    static void eq(String got, String want, String what) { check(want.equals(got), what + " (got \"" + got + "\", want \"" + want + "\")"); }
    static void eq(int got, int want, String what) { check(want == got, what + " (got " + got + ", want " + want + ")"); }

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else { failed++; System.out.println("FAIL " + what); }
    }
}
