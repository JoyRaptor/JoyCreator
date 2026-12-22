import com.fadcam.ui.player.edit.AutoFix;
import com.fadcam.ui.player.edit.CaptionCues;
import com.fadcam.ui.player.edit.FaceBlur;
import com.fadcam.ui.player.edit.LookOver;
import com.fadcam.ui.player.edit.MusicBed;
import com.fadcam.ui.player.edit.TitleCard;
import com.fadcam.ui.player.edit.EditRecipe;
import com.fadcam.ui.player.edit.KeepCut;
import com.fadcam.ui.player.edit.MediaFacts;
import com.fadcam.ui.player.edit.QuickEdits;
import com.fadcam.ui.player.edit.SteadyPath;
import com.fadcam.ui.player.edit.FacePath;
import com.fadcam.ui.player.edit.FrameMath;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PTK-1: every player-toolkit recipe run through a real FFmpeg (the PC's; the phone's own encoder and OpenH264 are
 * not on the PC, so this also proves the fallback to MPEG-4 works), and each copy measured: its length, picture
 * size, sound, and that picture and sound still end together after a cut.
 */
public final class QuickEditFfmpegTest {
    private static int passed, failed;
    private static File dir;

    public static void main(String[] args) throws Exception {
        dir = Files.createTempDirectory("ptk-ffmpeg").toFile();
        try {
            File src = new File(dir, "source.mp4");
            // 12 s, 1280x720, a tone with two silent stretches (3-6 s and 9-12 s)
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=12",
                    "-f", "lavfi", "-i", "sine=f=440:d=12,volume='if(between(t,3,6)+between(t,9,12),0,1)':eval=frame",
                    "-c:v", "libx264", "-b:v", "8M", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", src.getPath());
            File snd = new File(dir, "voice.m4a");
            sh("ffmpeg", "-v", "error", "-y", "-i", src.getPath(), "-vn", "-c:a", "copy", snd.getPath());
            MediaFacts v = probe(src), s = probe(snd);
            check(v.hasVideo && v.hasAudio && v.width == 1280 && Math.abs(v.seconds() - 12) < 0.1, "test clip: " + v);

            len(run("cut_before", v, src, map("at", 4.0), 0), 8.0, "delete before 4 s leaves 8 s");
            len(run("cut_after", v, src, map("at", 5.0), 0), 5.0, "delete after 5 s leaves 5 s");
            synced(len(run("cut_bit", v, src, map2("from", 2.0, "to", 5.0), 0), 9.0, "cutting 2-5 s out leaves 9 s"), "cut out a bit");
            File keep = out("silences", "mp4");
            runPlan(EditRecipe.keep(v, src.getPath(), keep.getPath(),
                    Arrays.asList(new double[]{0, 3.1}, new double[]{5.9, 9.1})), "silences");
            synced(len(keep, 6.4, "the two silences closed up (6.4 s kept)"), "silences");
            size(run("turn_right", v, src, new HashMap<>(), 0), 720, 1280, "a quarter turn makes it upright");
            size(run("turn_over", v, src, new HashMap<>(), 0), 1280, 720, "upside down keeps its size");
            size(run("straighten", v, src, map("angle", 5.0), 0), 1280, 720, "straightened keeps its size, corners trimmed");
            size(run("crop_tall", v, src, new HashMap<>(), 0), 404, 720, "9:16 crop");
            size(run("crop_square", v, src, new HashMap<>(), 0), 720, 720, "1:1 crop");
            for (String look : new String[]{"look_bw", "look_warm", "look_cool", "look_film", "look_punchy", "look_faded"})
                len(run(look, v, src, map("amount", 80.0), 0), 12.0, look + " makes a whole copy");
            File small = run("shrink", v, src, map("mb", 5.0), 0);
            check(small.length() > 0 && small.length() <= 5_000_000, "shrink to 5 MB: " + small.length() + " bytes (was " + src.length() + ")");
            File gif = run("gif", v, src, map2("from", 1.0, "to", 4.0), 0);
            check(gif.getName().endsWith(".gif") && gif.length() > 1000, "a GIF of 1-4 s: " + gif.length() + " bytes");
            len(gif, 3.0, "the GIF is 3 s");
            MediaFacts loop = probe(len(run("loop", v, src, map2("from", 1.0, "to", 3.0), 0), 4.0, "a 2 s loop plays 4 s (there and back)"));
            check(!loop.hasAudio, "a loop has no sound");
            synced(len(run("speed_fast", v, src, new HashMap<>(), 0), 6.0, "2x makes 6 s"), "2x");
            synced(len(run("slow_mo", v, src, new HashMap<>(), 0), 24.0, "slow motion makes 24 s"), "slow motion");
            MediaFacts lapse = probe(len(run("timelapse", v, src, map("times", 4.0), 0), 3.0, "a 4x time-lapse makes 3 s"));
            check(!lapse.hasAudio, "a time-lapse has no sound");
            synced(len(run("speed", v, src, map("times", 1.5), 0), 8.0, "1.5x makes 8 s"), "1.5x");
            File sc = run("cut_bit", s, snd, map2("from", 2.0, "to", 5.0), 0);
            check(sc.getName().endsWith(".m4a") && !probe(sc).hasVideo, "a cut sound stays a sound");
            len(sc, 9.0, "the sound cut leaves 9 s");
            len(run("cut_after", s, snd, map("at", 4.0), 0), 4.0, "delete after here on a sound");
            File mixed = out("clean", "mp4");
            runPlan(EditRecipe.withSound(v, src.getPath(), snd.getPath(), mixed.getPath()), "clean voice mux");
            MediaFacts m = probe(mixed);
            check(m.hasVideo && m.hasAudio && m.width == 1280, "clean voice: the picture with the new sound");
            // PTK-11 Steady it: a still picture shaken on purpose; steadied, the frames must move far less
            File still = new File(dir, "still.png");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=s=1280x720", "-frames:v", "1", still.getPath());
            File shaky = new File(dir, "shaky.mp4");
            sh("ffmpeg", "-v", "error", "-y", "-loop", "1", "-i", still.getPath(), "-f", "lavfi", "-i", "sine=f=300:d=6",
                    "-vf", "crop=1180:664:50+40*sin(2*PI*t*3)+15*sin(2*PI*t*7.3):28+25*sin(2*PI*t*4.1),scale=1280:720",
                    "-t", "6", "-r", "30", "-c:v", "libx264", "-b:v", "8M", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", shaky.getPath());
            MediaFacts sk = probe(shaky);
            File steadied = steady(sk, shaky, 0.6);
            size(steadied, 1280, 720, "steadied keeps its size");
            len(steadied, 6.0, "steadied keeps its length");
            check(probe(steadied).hasAudio, "steadied keeps its sound");
            double before = motion(shaky), after = motion(steadied);
            check(after < before * 0.5, String.format(java.util.Locale.ROOT,
                    "Steady it calms the shaking: frame-to-frame change %.2f -> %.2f", before, after));
            // PTK-12 Lock on my eyes: two bright eyes wander and tilt along a known path; locked, they must stand still
            File eyesClip = new File(dir, "eyes.mp4");
            List<FacePath.Sample> seen = eyesClip(eyesClip, 4.0);
            MediaFacts ef = probe(eyesClip);
            double[] et = SteadyPath.times(sh2("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
                    "packet=pts_time", "-of", "csv=p=0", eyesClip.getPath()));
            double[][] eyesAt = FacePath.eyesAt(seen, et, FacePath.LOCK_SMOOTH_S);
            double z = FacePath.lockZoom(0.5);
            File ecmd = new File(dir, "lock.txt");
            Files.write(ecmd.toPath(), SteadyPath.commands(et, FacePath.lock(eyesAt, 1280, 720, z), 1, (FrameMath.evenOf(1280 * z) - 1280) / 2,
                    (FrameMath.evenOf(720 * z) - 720) / 2).getBytes(StandardCharsets.UTF_8));
            File locked = out("lock", "mp4");
            runPlan(EditRecipe.shifted(ef, eyesClip.getPath(), locked.getPath(), ecmd.getPath(), z), "lock");
            size(locked, 1280, 720, "locked keeps its size");
            double eb = wander(eyesClip), ea = wander(locked);
            if (System.getenv("PTK_KEEP") != null) { Files.copy(locked.toPath(), new File(System.getenv("PTK_KEEP"), "locked.mp4").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); Files.copy(eyesClip.toPath(), new File(System.getenv("PTK_KEEP"), "eyes.mp4").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); Files.copy(ecmd.toPath(), new File(System.getenv("PTK_KEEP"), "lock.txt").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
            check(ea < eb * 0.12, String.format(java.util.Locale.ROOT, "Lock on my eyes holds them still: they wander %.1f px -> %.1f px", eb, ea));
            // PTK-13 Crop follows the face: a 9:16 window glides after the eyes
            int cw = 404, chh = 720;
            int[][] xy = FacePath.follow(eyesAt, 1280, 720, cw, chh, 0.4, 30);
            File fcmd = new File(dir, "follow.txt");
            Files.write(fcmd.toPath(), FacePath.followCommands(et, xy).getBytes(StandardCharsets.UTF_8));
            File followed = out("follow", "mp4");
            runPlan(EditRecipe.follow(ef, eyesClip.getPath(), followed.getPath(), fcmd.getPath(), cw, chh, xy[0][0], xy[0][1]), "follow");
            size(followed, 404, 720, "the follow crop is 9:16");
            check(eyesInside(followed), "the eyes stay inside the follow crop the whole way");
            // PTK-14 Auto fix: a dark, blue evening shot measured, fixed by its one filter, measured again
            File dim = new File(dir, "dim.mp4");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "testsrc2=s=640x360:r=30:d=4", "-f", "lavfi", "-i", "sine=f=330:d=4",
                    "-vf", "colorchannelmixer=rr=0.35:gg=0.45:bb=0.75,eq=gamma=0.8", "-c:v", "libx264", "-pix_fmt", "yuv420p",
                    "-c:a", "aac", "-shortest", dim.getPath());
            AutoFix.Stats dimS = AutoFix.stats(rgbFrames(dim), RGB_PIXELS);
            AutoFix.Fix fix = AutoFix.of(dimS, 0.8);
            File fixed = out("auto_fix", "mp4");
            MediaFacts df = probe(dim);
            runPlan(EditRecipe.autoFix(df, dim.getPath(), fixed.getPath(), fix), "auto_fix");
            AutoFix.Stats fixS = AutoFix.stats(rgbFrames(fixed), RGB_PIXELS);
            // the cast against the picture's own level: blue over red as a share of the average colour
            double castBefore = (dimS.b - dimS.r) / ((dimS.r + dimS.g + dimS.b) / 3), castAfter = (fixS.b - fixS.r) / ((fixS.r + fixS.g + fixS.b) / 3);
            check(fix.needed() && fixS.mid > dimS.mid * 1.25 && Math.abs(castAfter) < castBefore * 0.5,
                    "Auto fix (" + fix.words() + ") brightens the dark blue shot and takes the cast off: " + dimS + " -> " + fixS + String.format(java.util.Locale.ROOT, " (cast %.0f%% -> %.0f%%)", castBefore * 100, castAfter * 100));
            size(fixed, 640, 360, "Auto fix keeps the size");
            len(fixed, 4.0, "Auto fix keeps the length");
            // PTK-17 Captions: lines burnt on with the app's font, near the bottom, white; the rest of the picture untouched
            File plain = new File(dir, "plain.mp4");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=0x203040:s=640x360:r=30:d=4", "-f", "lavfi", "-i", "sine=f=330:d=4",
                    "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest", plain.getPath());
            List<CaptionCues.Word> heard = new ArrayList<>();
            heard.add(new CaptionCues.Word("Hello", 0.2, 0.6));
            heard.add(new CaptionCues.Word("from", 0.7, 0.9));
            heard.add(new CaptionCues.Word("the", 0.95, 1.05));
            heard.add(new CaptionCues.Word("bench.", 1.1, 3.5));
            File lines = new File(dir, "lines, Joy's");       // a comma and a quote in the folder's name
            lines.mkdirs();
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=black@0:s=640x108,format=rgba", "-frames:v", "1", new File(lines, "clear.png").getPath());
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=black@0:s=640x108,format=rgba,drawbox=x=220:y=50:w=200:h=20:color=white@1:t=fill:replace=1", "-frames:v", "1", new File(lines, "line-0.png").getPath());
            File cueList = new File(lines, "list.txt");
            Files.write(cueList.toPath(), CaptionCues.list(CaptionCues.of(heard), 4).getBytes(StandardCharsets.UTF_8));
            File capped = out("captions", "mp4");
            runPlan(EditRecipe.captions(probe(plain), plain.getPath(), capped.getPath(), cueList.getPath()), "captions");
            double[] band = bands(capped, 2.0);
            double[] was = bands(plain, 2.0);
            check(band[2] > 300 && was[2] == 0 && Math.abs(band[0] - was[0]) < 3,
                    String.format(java.util.Locale.ROOT, "Captions burn white words into the bottom band only (%.0f white pixels there, none before; top %.0f -> %.0f)", band[2], was[0], band[0]));
            check(bands(capped, 0.1)[2] == 0 && bands(capped, 3.95)[2] == 0, "and only while they are said");
            len(capped, 4.0, "Captions keep the length");
            if (System.getenv("PTK_KEEP") != null) Files.copy(capped.toPath(), new File(System.getenv("PTK_KEEP"), "captions.mp4").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            // PTK-16: 3 s of a far-off voice level then 3 s loud: the gap between them closes; Mute leaves only the picture
            File uneven = new File(dir, "uneven.mp4");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=gray:s=320x180:r=30:d=6", "-f", "lavfi", "-i",
                    "sine=f=300:d=6,volume='if(lt(t,3),0.25,2.5)':eval=frame", "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", uneven.getPath());
            File even = out("even", "flac");
            runPlan(EditRecipe.evenSound(uneven.getPath(), even.getPath(), 1.0), "even out");
            double gap0 = level(uneven, 3.7, 1.5) - level(uneven, 0.7, 1.5), gap1 = level(even, 3.7, 1.5) - level(even, 0.7, 1.5);
            check(gap0 > 15 && gap1 < gap0 * 0.55, String.format(java.util.Locale.ROOT, "Even out closes the gap between quiet and loud (%.1f dB -> %.1f dB)", gap0, gap1));
            File quietOne = out("mute", "mp4");
            runPlan(EditRecipe.plan(QuickEdits.byId(QuickEdits.MUTE), new java.util.HashMap<>(), 0, probe(uneven), uneven.getPath(), quietOne.getPath()), "mute");
            check(probe(quietOne).hasVideo && !probe(quietOne).hasAudio, "Mute leaves the picture and no sound at all");
            len(quietOne, 6.0, "Mute keeps the length");
            // PTK-16 Add music: a 2 s song loops under a 6 s video, dips where the voice is, and fades at the end
            File song = new File(dir, "song.m4a");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "sine=f=1000:d=2,volume=4", "-c:a", "aac", song.getPath());
            List<double[]> dip = new ArrayList<>();
            dip.add(new double[]{1.8, 1}); dip.add(new double[]{2.0, 0.2}); dip.add(new double[]{3.6, 0.2}); dip.add(new double[]{4.0, 1});
            File bed = new File(dir, "bed.txt");
            Files.write(bed.toPath(), MusicBed.commands(dip, 0.5, 6).getBytes(StandardCharsets.UTF_8));
            for (boolean talks : new boolean[]{true, false}) {
                File under = quietOne;                 // no sound of its own
                if (talks) {
                    under = new File(dir, "hush.mp4");
                    sh("ffmpeg", "-v", "error", "-y", "-i", quietOne.getPath(), "-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo:d=6", "-c:v", "copy", "-c:a", "aac", "-shortest", under.getPath());
                }
                File sung = out("music", "mp4");
                runPlan(EditRecipe.music(probe(under), under.getPath(), song.getPath(), bed.getPath(), sung.getPath()), "music");
                double full = level(sung, 0.5, 1), low = level(sung, 2.4, 1), back = level(sung, 4.1, 0.3), end = level(sung, 5.8, 0.15);
                check(full > -40 && full - low > 10 && back > low + 8 && end < full - 8, String.format(java.util.Locale.ROOT,
                        "music on a video %s its own sound: plays (%.0f dB), ducks (%.0f), comes back past its own length (%.0f), fades out (%.0f)", talks ? "with" : "without", full, low, back, end));
                len(sung, 6.0, "music keeps the video's length");
            }
            // PTK-19 Title or logo: words and a green logo over the start, gone afterwards
            File logo = new File(dir, "logo.png");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=0x00ff00:s=200x100", "-frames:v", "1", logo.getPath());
            File said = new File(dir, "words.png");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=black@0:s=640x360,format=rgba,drawbox=x=220:y=240:w=200:h=20:color=white@1:t=fill:replace=1", "-frames:v", "1", said.getPath());
            File titled = out("title", "mp4");
            runPlan(EditRecipe.title(probe(plain), plain.getPath(), logo.getPath(), titled.getPath(), said.getPath(), 2), "title");
            int[] g1 = greenWhite(titled, 1.0), g3 = greenWhite(titled, 3.0);
            check(g1[0] > 3000 && g1[1] > 300 && g3[0] == 0 && g3[1] == 0, "the title card shows its logo and words, then goes (" + g1[0] + " green, " + g1[1] + " white; after: " + g3[0] + ", " + g3[1] + ")");
            len(titled, 4.0, "the title keeps the length");
            File words = out("title2", "mp4");
            runPlan(EditRecipe.title(probe(plain), plain.getPath(), null, words.getPath(), said.getPath(), 2), "title, words only");
            check(greenWhite(words, 1.0)[1] > 300 && greenWhite(words, 1.0)[0] == 0, "words alone work too");
            keep(titled, "title.mp4");
            // PTK-15: a look (left half black, right half blue light) over an HD-tagged picture: only the lit half changes
            File hd = new File(dir, "hd.mp4");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=0x804020:s=1280x720:r=30:d=2", "-f", "lavfi", "-i", "sine=d=2", "-vf", "scale=out_color_matrix=bt709",
                    "-c:v", "libx264", "-pix_fmt", "yuv420p", "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-c:a", "aac", hd.getPath());
            byte[] pics = new byte[960 * 540 * 4 * 60];
            for (int i = 0; i < pics.length; i += 4) if ((i / 4) % 960 >= 480) pics[i + 2] = (byte) 200;
            File rawLook = new File(dir, "look.rgba");
            Files.write(rawLook.toPath(), pics);
            File lit = out("look", "mp4");
            runPlan(EditRecipe.lookOver(probe(hd), hd.getPath(), rawLook.getPath(), 960, 540, 30, 1.0, lit.getPath()), "music look");
            double[] l0 = patch(hd, 1, 100), l1 = patch(lit, 1, 100), r1 = patch(lit, 1, 1100);
            check(Math.abs(l1[0] - l0[0]) < 4 && Math.abs(l1[1] - l0[1]) < 4 && Math.abs(l1[2] - l0[2]) < 4, String.format(java.util.Locale.ROOT,
                    "where the look is dark the picture keeps its colours (%.0f %.0f %.0f -> %.0f %.0f %.0f)", l0[0], l0[1], l0[2], l1[0], l1[1], l1[2]));
            check(r1[2] > l0[2] + 120 && Math.abs(r1[0] - l0[0]) < 8, String.format(java.util.Locale.ROOT, "where it is lit the light is added (blue %.0f -> %.0f)", l0[2], r1[2]));
            check(probe(lit).hasAudio, "a look keeps the sound");
            len(lit, 2.0, "a look keeps the length");
            // PTK-15: a styled title, already drawn with its see-through edges multiplied in (as Android hands it over)
            byte[] soft = new byte[640 * 360 * 4 * 60];
            for (int i = 0; i < soft.length; i += 4) {
                int x = (i / 4) % 640, y = (i / 4 / 640) % 360;
                if (x >= 200 && x < 440 && y >= 150 && y < 210) { soft[i] = soft[i + 1] = soft[i + 2] = (byte) 128; soft[i + 3] = (byte) 128; }
            }
            Files.write(rawLook.toPath(), soft);
            File styled = out("styled", "mp4");
            runPlan(EditRecipe.styledTitle(probe(plain), plain.getPath(), null, styled.getPath(), rawLook.getPath(), 640, 360, 30, 2), "styled title");
            double[] mid = patchAt(styled, 1.0, 300, 170), off = patchAt(styled, 3.0, 300, 170), bare = patchAt(plain, 3.0, 300, 170);
            check(mid[0] > 115 && mid[0] < 160, String.format(java.util.Locale.ROOT, "half see-through white is half white, not grey (%.0f)", mid[0]));
            check(Math.abs(off[0] - bare[0]) < 4, "and it goes when its time is up");
            len(styled, 4.0, "the styled title keeps the length");
            // PTK-18 Blur faces: a window that walks across a detailed picture is blurred where it is, the rest untouched
            File busy = new File(dir, "busy.mp4");
            sh("ffmpeg", "-v", "error", "-y", "-f", "lavfi", "-i", "color=c=gray:s=640x360:r=30:d=3,noise=alls=70", "-c:v", "libx264", "-pix_fmt", "yuv420p", busy.getPath());
            List<FaceBlur.Frame> faces = new ArrayList<>();
            for (int i = 0; i < 90; i++) {
                List<double[]> b = new ArrayList<>();
                double x = 100 + i * 3;
                b.add(new double[]{x, 120, x + 80, 220});
                faces.add(new FaceBlur.Frame(i / 30.0, b));
            }
            FaceBlur.Plan fp = FaceBlur.plan(faces, 640, 360);
            File bcmd = new File(dir, "blur's cmds.txt");
            Files.write(bcmd.toPath(), FaceBlur.commands(fp, 640).getBytes(StandardCharsets.UTF_8));
            File blurred = out("blur_faces", "mp4");
            runPlan(EditRecipe.blurFaces(probe(busy), busy.getPath(), blurred.getPath(), bcmd.getPath(), fp, 0.8), "blur faces");
            // at 2 s the face is at x 280..360, y 120..220
            double[] inB = detail(busy, 2.0, 290, 140, 60, 60), inA = detail(blurred, 2.0, 290, 140, 60, 60);
            double[] outB = detail(busy, 2.0, 20, 260, 120, 80), outA = detail(blurred, 2.0, 20, 260, 120, 80);
            check(inA[0] < inB[0] * 0.3 && outA[0] > outB[0] * 0.8,
                    String.format(java.util.Locale.ROOT, "Blur faces blurs the face (detail %.1f -> %.1f) and leaves the rest (%.1f -> %.1f)", inB[0], inA[0], outB[0], outA[0]));
            len(blurred, 3.0, "Blur faces keeps the length");
            if (System.getenv("PTK_KEEP") != null) Files.copy(blurred.toPath(), new File(System.getenv("PTK_KEEP"), "blurfaces.mp4").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            check(src.exists() && Math.abs(probe(src).seconds() - 12) < 0.1, "the source is untouched");
        } finally {
            for (File f : dir.listFiles()) f.delete();
            dir.delete();
        }
        System.out.println("QuickEditFfmpegTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static File run(String tool, MediaFacts f, File src, Map<String, Double> values, double playhead) throws Exception {
        String ext = EditRecipe.extFor(QuickEdits.byId(tool), f);
        File o = out(tool, ext);
        runPlan(EditRecipe.plan(QuickEdits.byId(tool), values, playhead, f, src.getPath(), o.getPath()), tool);
        return o;
    }

    static final int RGB_PIXELS = 96 * 54 * 8;

    /** Eight small frames of a clip as RGB bytes (what the runner samples on the phone). */
    static byte[] rgbFrames(File clip) throws Exception {
        File raw = new File(dir, "frames-" + System.nanoTime() + ".rgb");
        sh("ffmpeg", "-v", "error", "-y", "-i", clip.getPath(), "-vf", "fps=2,scale=96:54", "-frames:v", "8",
                "-f", "rawvideo", "-pix_fmt", "rgb24", raw.getPath());
        return Files.readAllBytes(raw.toPath());
    }

    /** Average brightness of the top third and of the bottom fifth of one frame at {@code atS}, and the bottom's white pixels. */
    static double[] bands(File clip, double atS) throws Exception {
        File raw = new File(dir, "band-" + System.nanoTime() + ".gray");
        sh("ffmpeg", "-v", "error", "-y", "-ss", String.valueOf(atS), "-i", clip.getPath(), "-frames:v", "1", "-vf", "scale=640:360",
                "-f", "rawvideo", "-pix_fmt", "gray", raw.getPath());
        byte[] g = Files.readAllBytes(raw.toPath());
        double top = 0, bottom = 0, white = 0;
        int nt = 0, nb = 0;
        for (int y = 0; y < 360; y++) for (int x = 0; x < 640; x++) {
            int v = g[y * 640 + x] & 0xff;
            if (y < 120) { top += v; nt++; } else if (y >= 288) { bottom += v; nb++; if (v > 200) white++; }
        }
        return new double[]{top / nt, bottom / nb, white};
    }

    /** How much fine detail (mean absolute difference between neighbours) a w x h patch at x, y holds at {@code atS}. */
    static double[] detail(File clip, double atS, int x, int y, int w, int h) throws Exception {
        File raw = new File(dir, "patch-" + System.nanoTime() + ".gray");
        sh("ffmpeg", "-v", "error", "-y", "-ss", String.valueOf(atS), "-i", clip.getPath(), "-frames:v", "1",
                "-vf", "crop=" + w + ":" + h + ":" + x + ":" + y, "-f", "rawvideo", "-pix_fmt", "gray", raw.getPath());
        byte[] g = Files.readAllBytes(raw.toPath());
        double d = 0;
        int n = 0;
        for (int r = 0; r < h; r++) for (int c = 1; c < w; c++) { d += Math.abs((g[r * w + c] & 0xff) - (g[r * w + c - 1] & 0xff)); n++; }
        return new double[]{d / n};
    }

    /** Average level (RMS, dB) of a stretch of sound. */
    static double level(File clip, double from, double len) throws Exception {
        File raw = new File(dir, "lvl-" + System.nanoTime() + ".s16");
        sh("ffmpeg", "-v", "error", "-y", "-ss", String.valueOf(from), "-t", String.valueOf(len), "-i", clip.getPath(), "-vn", "-ac", "1",
                "-ar", "16000", "-f", "s16le", raw.getPath());
        byte[] b = Files.readAllBytes(raw.toPath());
        double e = 0;
        for (int i = 0; i + 1 < b.length; i += 2) { double s = (short) ((b[i] & 0xff) | b[i + 1] << 8) / 32768.0; e += s * s; }
        return 10 * Math.log10(e / Math.max(1, b.length / 2) + 1e-12);
    }

    /** How many clearly green and clearly white pixels a 640 x 360 frame has at {@code atS}. */
    static int[] greenWhite(File clip, double atS) throws Exception {
        File raw = new File(dir, "gw-" + System.nanoTime() + ".rgb");
        sh("ffmpeg", "-v", "error", "-y", "-ss", String.valueOf(atS), "-i", clip.getPath(), "-frames:v", "1", "-vf", "scale=640:360", "-f", "rawvideo", "-pix_fmt", "rgb24", raw.getPath());
        byte[] b = Files.readAllBytes(raw.toPath());
        int g = 0, w = 0;
        for (int i = 0; i + 2 < b.length; i += 3) {
            int r = b[i] & 0xff, gr = b[i + 1] & 0xff, bl = b[i + 2] & 0xff;
            if (gr > 180 && r < 90 && bl < 90) g++;
            if (r > 200 && gr > 200 && bl > 200) w++;
        }
        return new int[]{g, w};
    }

    /** Keeps a copy to look at when PTK_KEEP names a folder. */
    static void keep(File f, String as) throws Exception {
        if (System.getenv("PTK_KEEP") != null)
            Files.copy(f.toPath(), new File(System.getenv("PTK_KEEP"), as).toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** The average colour of a 40 x 40 patch. */
    static double[] patchAt(File clip, double atS, int x, int y) throws Exception {
        File raw = new File(dir, "pt-" + System.nanoTime() + ".rgb");
        sh("ffmpeg", "-v", "error", "-y", "-ss", String.valueOf(atS), "-i", clip.getPath(), "-frames:v", "1", "-vf", "crop=40:40:" + x + ":" + y, "-f", "rawvideo", "-pix_fmt", "rgb24", raw.getPath());
        byte[] b = Files.readAllBytes(raw.toPath());
        double[] o = new double[3];
        for (int i = 0; i < b.length; i++) o[i % 3] += (b[i] & 0xff) / (b.length / 3.0);
        return o;
    }

    static double[] patch(File clip, double atS, int x) throws Exception { return patchAt(clip, atS, x, 300); }

    static File out(String tool, String ext) { return new File(dir, tool + "-" + System.nanoTime() + "." + ext); }

    /** The runner's rule: each try in turn, the first that works wins. */
    /** Filters the app's own FFmpeg (6.0, checked in its libavfilter.so 12-22) lacks though a PC's has them: captions passed here and failed on the phone. */
    static final java.util.regex.Pattern NOT_ON_THE_PHONE = java.util.regex.Pattern.compile("(^|[,;\\]])(subtitles|ass)=");

    static void runPlan(EditRecipe.Plan p, String what) throws Exception {
        for (List<String> a : p.tries) for (String x : a)
            if (NOT_ON_THE_PHONE.matcher(x).find()) check(false, what + ": uses a filter the phone's FFmpeg does not have: " + x);
        List<String> errors = new ArrayList<>();
        for (List<String> a : p.tries) {
            List<String> cmd = new ArrayList<>();
            cmd.add("ffmpeg");
            cmd.add("-v");
            cmd.add("error");
            cmd.addAll(a);
            String res = sh(cmd.toArray(new String[0]));
            if (res == null) return;
            errors.add(res.length() > 900 ? res.substring(res.length() - 900) : res);
        }
        check(false, what + ": no try worked " + errors);
    }

    static File len(File f, double want, String what) throws Exception {
        double got = f.exists() && f.length() > 0 ? probe(f).seconds() : -1;
        check(Math.abs(got - want) < 0.25, what + " (got " + got + " s)");
        return f;
    }

    static void size(File f, int w, int h, String what) throws Exception {
        MediaFacts m = probe(f);
        check(m.width == w && m.height == h, what + " (got " + m.width + "x" + m.height + ")");
    }

    /** Picture and sound still end together. */
    static void synced(File f, String what) throws Exception {
        String v = sh2("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=duration", "-of", "csv=p=0", f.getPath());
        String a = sh2("ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries", "stream=duration", "-of", "csv=p=0", f.getPath());
        try {
            double dv = Double.parseDouble(v.trim()), da = Double.parseDouble(a.trim());
            check(Math.abs(dv - da) < 0.15, what + ": picture " + dv + " s and sound " + da + " s end together");
        } catch (NumberFormatException e) {
            check(false, what + ": no durations (" + v + " / " + a + ")");
        }
    }

    static MediaFacts probe(File f) throws Exception {
        String out = sh2("ffprobe", "-v", "error", "-show_entries", "format=duration,size:stream=codec_type,width,height,codec_name",
                "-of", "default=nw=1", f.getPath());
        double dur = 0; int w = 0, h = 0; boolean vid = false, aud = false; String ac = ""; long size = 0; String type = "";
        for (String l : out.split("\\R")) {
            String[] kv = l.split("=", 2);
            if (kv.length < 2) continue;
            switch (kv[0]) {
                case "codec_type": type = kv[1]; if ("video".equals(type)) vid = true; if ("audio".equals(type)) aud = true; break;
                case "codec_name": if ("audio".equals(type)) ac = kv[1]; break;
                case "width": try { w = Integer.parseInt(kv[1]); } catch (NumberFormatException ignored) { } break;
                case "height": try { h = Integer.parseInt(kv[1]); } catch (NumberFormatException ignored) { } break;
                case "duration": try { dur = Double.parseDouble(kv[1]); } catch (NumberFormatException ignored) { } break;
                case "size": try { size = Long.parseLong(kv[1]); } catch (NumberFormatException ignored) { } break;
                default: break;
            }
        }
        String name = f.getName();
        return new MediaFacts(Math.round(dur * 1000), w, h, 30, vid, aud, 0, ac, size, name.substring(name.lastIndexOf('.') + 1));
    }

    /** The runner's Steady it, with the PC's FFmpeg: grey frames to the tracker, frame times from ffprobe, then the plan. */
    static File steady(MediaFacts f, File src, double amount) throws Exception {
        int aw = SteadyPath.ANALYSE_W, ah = SteadyPath.analyseH(f.width, f.height);
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-i", src.getPath(), "-map", "0:v:0", "-vf",
                "scale=" + aw + ":" + ah + ",format=gray", "-fps_mode", "passthrough", "-f", "rawvideo", "-").start();
        List<double[]> motion = SteadyPath.track(new java.io.BufferedInputStream(p.getInputStream()), aw, ah);
        p.waitFor();
        double[] times = SteadyPath.times(sh2("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
                "packet=pts_time", "-of", "csv=p=0", src.getPath()));
        check(times.length == motion.size(), "steady: a time for every tracked frame (" + times.length + " / " + motion.size() + ")");
        File cmds = new File(dir, "steady.txt");
        Files.write(cmds.toPath(), SteadyPath.plan(motion, times, f.width, f.height, amount, f.fps).getBytes(StandardCharsets.UTF_8));
        File o = out("steady", "mp4");
        runPlan(EditRecipe.steady(f, src.getPath(), o.getPath(), cmds.getPath(), amount), "steady");
        return o;
    }

    /** Draws two bright eyes (dark ground) along a known wandering, tilting path; returns where they were. */
    static List<FacePath.Sample> eyesClip(File out, double secs) throws Exception {
        int w = 1280, h = 720, n = (int) (secs * 30);
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "gray", "-s", w + "x" + h,
                "-r", "30", "-i", "-", "-c:v", "libx264", "-crf", "12", "-pix_fmt", "yuv420p", out.getPath()).start();
        List<FacePath.Sample> s = new ArrayList<>();
        try (java.io.OutputStream o = new java.io.BufferedOutputStream(p.getOutputStream())) {
            for (int i = 0; i < n; i++) {
                double t = i / 30.0;
                double mx = 640 + 120 * Math.sin(2 * Math.PI * t * 0.7) + 25 * Math.sin(2 * Math.PI * t * 5),
                        my = 330 + 60 * Math.sin(2 * Math.PI * t * 0.45) + 15 * Math.sin(2 * Math.PI * t * 4.3),
                        a = 0.08 * Math.sin(2 * Math.PI * t * 0.6);
                double lx = mx - 60 * Math.cos(a), ly = my - 60 * Math.sin(a), rx = mx + 60 * Math.cos(a), ry = my + 60 * Math.sin(a);
                byte[] f = new byte[w * h];
                dot(f, w, h, lx, ly); dot(f, w, h, rx, ry);
                o.write(f);
                // the tracker looks at every frame (up to 30 a second) and misses a face now and then
                s.add(new FacePath.Sample(t, i % 14 == 6 ? null : new double[]{lx, ly, rx, ry}));
            }
        }
        p.waitFor();
        return s;
    }

    static void dot(byte[] f, int w, int h, double cx, double cy) {
        for (int y = (int) cy - 14; y <= cy + 14; y++) for (int x = (int) cx - 14; x <= cx + 14; x++) {
            if (x < 0 || y < 0 || x >= w || y >= h) continue;
            double d = Math.hypot(x - cx, y - cy);
            if (d < 12) f[y * w + x] = (byte) 235; else if (d < 13) f[y * w + x] = (byte) Math.max(f[y * w + x] & 255, 120);
        }
    }

    /** How far the bright eyes wander across the clip: the spread (standard deviation) of their middle, in pixels. */
    static double wander(File f) throws Exception {
        int w = 1280, h = 720;
        Process p = new ProcessBuilder("ffmpeg", "-v", "error", "-i", f.getPath(), "-f", "rawvideo", "-pix_fmt", "gray", "-").start();
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(p.getInputStream()));
        List<double[]> mids = new ArrayList<>();
        byte[] fr = new byte[w * h];
        while (true) {
            try { in.readFully(fr); } catch (java.io.EOFException e) { break; }
            double sx = 0, sy = 0; int n = 0;
            for (int i = 0; i < fr.length; i++) if ((fr[i] & 255) > 180) { sx += i % w; sy += i / w; n++; }
            if (n > 0) mids.add(new double[]{sx / n, sy / n});
        }
        p.waitFor();
        double mx = 0, my = 0;
        for (double[] m : mids) { mx += m[0]; my += m[1]; }
        mx /= mids.size(); my /= mids.size();
        double v = 0;
        for (double[] m : mids) v += (m[0] - mx) * (m[0] - mx) + (m[1] - my) * (m[1] - my);
        return Math.sqrt(v / mids.size());
    }

    /** Every frame of a follow crop still shows two bright eyes (the brightest pixels are bright). */
    static boolean eyesInside(File f) throws Exception {
        String o = sh2("ffmpeg", "-v", "error", "-i", f.getPath(), "-vf", "signalstats,metadata=print:key=lavfi.signalstats.YMAX:file=-", "-f", "null", "-");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("YMAX=([0-9.]+)").matcher(o);
        int n = 0;
        while (m.find()) { n++; if (Double.parseDouble(m.group(1)) < 200) return false; }
        return n > 0;
    }

    /** How much each frame differs from the one before (mean of the luma difference), averaged over the clip. */
    static double motion(File f) throws Exception {
        String o = sh2("ffmpeg", "-v", "error", "-i", f.getPath(), "-vf",
                "tblend=all_mode=difference,signalstats,metadata=print:key=lavfi.signalstats.YAVG:file=-", "-f", "null", "-");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("YAVG=([0-9.]+)").matcher(o);
        double sum = 0; int n = 0;
        while (m.find()) { sum += Double.parseDouble(m.group(1)); n++; }
        return n == 0 ? -1 : sum / n;
    }

    /** Runs it; null when it worked, else its output. */
    static String sh(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = read(p);
        return p.waitFor() == 0 ? null : out;
    }

    static String sh2(String... cmd) throws Exception {
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = read(p);
        p.waitFor();
        return out;
    }

    static String read(Process p) throws Exception {
        StringBuilder b = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) b.append(l).append('\n');
        }
        return b.toString();
    }

    static Map<String, Double> map(String k, double v) { Map<String, Double> m = new HashMap<>(); m.put(k, v); return m; }

    static Map<String, Double> map2(String k, double v, String k2, double v2) { Map<String, Double> m = map(k, v); m.put(k2, v2); return m; }

    static void check(boolean ok, String what) {
        if (what.contains("wander") || what.contains("calms")) System.out.println((ok ? "pass " : "FAIL ") + what);
        if (ok) passed++;
        else { failed++; System.out.println("FAIL " + what); }
    }
}
