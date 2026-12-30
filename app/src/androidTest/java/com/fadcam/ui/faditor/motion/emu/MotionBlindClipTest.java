package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.motion.MotionShutter;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;

/**
 * STU-7c: the clip-timing half of the authored blind A/B corpus: a cut, a dissolve, a 2x retime,
 * a freeze, a loop and a ping-pong's backward leg (reverse play). The footage is a block that
 * bounces 16 px per 30 fps frame (random-coloured cells, no repeating pattern) (a second film, blue and higher, is the shot cut or dissolved
 * to), filmed twice: at 30 fps (every 8th frame), which Studio edits, and at 240 fps, the
 * high-speed master the reference is made from.
 *
 * <p>Studio's crop is its export frame of the 30 fps edit with footage motion blur on (Natural:
 * 180 degrees, centred). The reference is the converged exposure of the same edit made from the
 * 240 fps master: 17 sharp export frames, each with the clips' source windows moved by the source
 * time a -8..+8 ms shutter offset covers (twice that at 2x, backwards on the ping-pong's backward
 * leg, none on a freeze; a cut's frame comes wholly from the shot it belongs to). Studio exports a
 * video at its source's frame rate, so the edit itself must be 30 fps footage (12-11 Note 9 entry
 * 330 edited the 240 fps film: a 240 fps export, whose 180 degree smear is 2 ms).</p>
 *
 * <p>Pictures: files/motion-emu/blind-clips/ ({@code <id>-studio.png}, {@code <id>-reference.png},
 * shots.csv, tags.txt).</p>
 */
@RunWith(AndroidJUnit4.class)
public final class MotionBlindClipTest {

    private static final int HALF = 8;
    private static final int FPS = 240, FRAMES = 720;   // three seconds

    /** Builds the edit with every clip's source window moved {@code o} ms of source time. */
    private interface Edit { FaditorProject make(Films f, boolean blur, int o); }

    /** The 30 fps films Studio edits, or the 240 fps masters the reference samples. */
    private record Films(File a, File b) {}

    private record Shot(String id, String tags, long at, Edit edit) {}

    @Test public void clipShots() throws Exception {
        // Ping-pong bakes its backward leg with the app's arm64 ffmpeg (x86 emulators cannot).
        Assume.assumeFalse("SKIPPED: needs an arm64 device", android.os.Build.SUPPORTED_ABIS[0].startsWith("x86"));
        Context app = MotionEmu.ins().getTargetContext();
        File a = new File(app.getCacheDir(), "motion-emu-corpus-240-a.mp4");
        File b = new File(app.getCacheDir(), "motion-emu-corpus-240-b.mp4");
        File a30 = new File(app.getCacheDir(), "motion-emu-corpus-30-a.mp4");
        File b30 = new File(app.getCacheDir(), "motion-emu-corpus-30-b.mp4");
        MotionFootageTransitionTest.filmBouncing(a, FPS, FRAMES, 0, 1);
        MotionFootageTransitionTest.filmBouncing(b, FPS, FRAMES, 1, 1);
        MotionFootageTransitionTest.filmBouncing(a30, 30, FRAMES / 8, 0, 8);
        MotionFootageTransitionTest.filmBouncing(b30, 30, FRAMES / 8, 1, 8);
        Films edit = new Films(a30, b30), master = new Films(a, b);
        File dir = MotionEmu.dir("blind-clips");

        Shot[] shots = {
                // 2x: frame 15 (500 ms) shows source 100 + 1000; the shutter spans twice the source time.
                new Shot("retime-2x", "retime-2x translation", 500, (f, blur, o) -> {
                    FaditorProject p = project("retime", blur);
                    p.getTimeline().addClip(clip(f.a(), 100 + 2L * o, 1400, 2f));
                    return p;
                }),
                // The first frame of the second shot (1000 ms): all of it comes from shot B.
                new Shot("hard-cut", "hard-cut translation", 1000, (f, blur, o) -> {
                    FaditorProject p = project("cut", blur);
                    p.getTimeline().addClip(clip(f.a(), 0, 1000, 1f));
                    p.getTimeline().addClip(clip(f.b(), 1000 + o, 1000, 1f));
                    return p;
                }),
                // Inside a 400 ms dissolve from A to B: both shots move under the blend.
                new Shot("dissolve", "dissolve translation", 900, (f, blur, o) -> {
                    FaditorProject p = project("dissolve", blur);
                    p.getTimeline().addClip(clip(f.a(), 200 + o, 1000, 1f));
                    p.getTimeline().addClip(clip(f.b(), 1000 + o, 1000, 1f));
                    p.getTimeline().addTransition(new Transition(Transition.Type.CROSS_DISSOLVE, 400, 0));
                    return p;
                }),
                // A still loop holds the last frame after the clip: nothing moves, nothing blurs.
                new Shot("freeze", "freeze", 1300, (f, blur, o) -> {
                    FaditorProject p = project("freeze", blur);
                    Clip c = clip(f.a(), 500, 500, 1f);
                    c.setLoopMode(Clip.LOOP_MODE_STILL);
                    c.setLoopAfterMs(1000);
                    p.getTimeline().addClip(c);
                    return p;
                }),
                // The second pass of a 600 ms loop, 300 ms in (well clear of the wrap).
                new Shot("loop", "loop translation", 900, (f, blur, o) -> {
                    FaditorProject p = project("loop", blur);
                    Clip c = clip(f.a(), 500 + o, 600, 1f);
                    c.setLoopMode(Clip.LOOP_MODE_NORMAL);
                    c.setLoopAfterMs(1200);
                    p.getTimeline().addClip(c);
                    return p;
                }),
                // The backward leg of a ping-pong, 300 ms in: the source runs backwards, so a later
                // shutter sample is an earlier source frame (the window moves by -o).
                new Shot("ping-pong", "ping-pong reverse translation", 900, (f, blur, o) -> {
                    FaditorProject p = project("pingpong", blur);
                    Clip c = clip(f.a(), 500 - o, 600, 1f);
                    c.setLoopMode(Clip.LOOP_MODE_PING_PONG);
                    c.setLoopAfterMs(1200);
                    p.getTimeline().addClip(c);
                    return p;
                }),
        };

        StringBuilder csv = new StringBuilder("shot_id,studio,reference\n");
        StringBuilder tags = new StringBuilder();
        StringBuilder measured = new StringBuilder();
        for (Shot s : shots) {
            Bitmap studio = MotionFootageTransitionTest.render(app, s.edit().make(edit, true, 0), s.at());
            Bitmap sharp = MotionFootageTransitionTest.render(app, s.edit().make(edit, false, 0), s.at());
            Bitmap masterSharp = MotionFootageTransitionTest.render(app, s.edit().make(master, false, 0), s.at());
            double[] sum = null;
            for (int k = -HALF; k <= HALF; k++) {
                sum = MotionBlindCorpusTest.accumulate(sum,
                        MotionFootageTransitionTest.render(app, s.edit().make(master, false, k), s.at()));
            }
            Bitmap reference = MotionBlindCorpusTest.average(sum, 2 * HALF + 1, sharp.getWidth(), sharp.getHeight());
            MotionEmu.save(studio, new File(dir, s.id() + "-studio.png"));
            MotionEmu.save(reference, new File(dir, s.id() + "-reference.png"));
            MotionEmu.save(sharp, new File(dir, s.id() + "-sharp.png"));
            double studioMoved = MotionFootageTransitionTest.differs(studio, sharp);
            double refMoved = MotionFootageTransitionTest.differs(reference, sharp);
            String line = String.format(Locale.US,
                    "blind-clips %s at %d ms: studio vs sharp %.2f%%, reference vs sharp %.2f%%, studio vs reference %.2f%%",
                    s.id(), s.at(), studioMoved * 100, refMoved * 100,
                    MotionFootageTransitionTest.differs(studio, reference) * 100)
                    + String.format(Locale.US, " (30 fps sharp vs 240 fps sharp %.2f%%)",
                    MotionFootageTransitionTest.differs(sharp, masterSharp) * 100);
            MotionEmu.log(line);
            measured.append(line).append('\n');
            csv.append(s.id()).append(',').append(s.id()).append("-studio.png,").append(s.id()).append("-reference.png\n");
            tags.append(s.id()).append(' ').append(s.tags()).append('\n');
            if (!"freeze".equals(s.id())) {
                assertTrue("the reference shows the motion: " + line, refMoved > 0.0005);
            }
        }
        MotionBlindCorpusTest.write(new File(dir, "shots.csv"), csv.toString());
        MotionBlindCorpusTest.write(new File(dir, "tags.txt"), tags.toString());
        MotionBlindCorpusTest.write(new File(dir, "measured.txt"), measured.toString());
    }

    private static FaditorProject project(String name, boolean blur) {
        FaditorProject p = new FaditorProject("motion-emu-blind-clip-" + name + (blur ? "" : "-sharp"));
        p.setMotionBlurEnabled(blur);
        return p;
    }

    /** A clip of {@code film} from source {@code in} for {@code len} source ms, footage blur Natural. */
    private static Clip clip(File film, long in, long len, float speed) {
        Clip c = new Clip(Uri.fromFile(film), FRAMES * 1000L / FPS);   // both films last three seconds
        c.setOutPointMs(in + len);
        c.setInPointMs(in);
        c.setAudioMuted(true);
        c.setSpeedMultiplier(speed);
        c.setRigidMotionBlurEnabled(true);
        c.setRigidMotionShutter(MotionShutter.Controls.NATURAL);
        return c;
    }
}
