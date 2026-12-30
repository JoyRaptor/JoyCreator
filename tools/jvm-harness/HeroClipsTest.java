package com.fadcam.ui.lobby.hero;

import com.fadcam.joyfolder.HeroClipName;
import com.fadcam.joyfolder.SheetName;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * HERO-1: the lobby hero's sharp clips. File naming, the fallback order (clip, then the old sheet, then a drift over
 * the still; the old behaviour selectable) and the moment picker for a finished Studio video.
 * Each check names what it guards; `bash tools/jvm-harness/run-heroclips.sh` runs them.
 */
public final class HeroClipsTest {

    private static int pass, fail;

    private static void check(String what, boolean ok) {
        if (ok) pass++;
        else { fail++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) throws Exception {
        names();
        files();
        fallbacks();
        sizes();
        moments();
        drift();
        demos();
        encoders();
        System.out.println("hero clips: " + pass + " checks, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }

    // ---- which encoder may make a lobby clip (every room's rule, TitleScreen's too) --------------------

    private static HeroEncoderRule.Encoder enc(String name, Boolean hardware, int maxW, boolean breaks) {
        return new HeroEncoderRule.Encoder() {
            @Override public String name() { return name; }
            @Override public Boolean hardware() { return hardware; }
            @Override public boolean takes(int w, int h) {
                if (breaks) throw new IllegalArgumentException("no capabilities");
                return w <= maxW;
            }
        };
    }

    static void encoders() {
        List<HeroEncoderRule.Encoder> softOnly = new ArrayList<>();
        softOnly.add(enc("c2.android.avc.encoder", false, 4096, false));
        softOnly.add(enc("OMX.google.h264.encoder", false, 4096, false));
        check("only software encoders: no lobby clip", HeroEncoderRule.pick(softOnly, 1280, 720) == null);
        check("no encoder at all: no lobby clip", HeroEncoderRule.pick(new ArrayList<HeroEncoderRule.Encoder>(), 1280, 720) == null);

        List<HeroEncoderRule.Encoder> phone = new ArrayList<>();
        phone.add(enc("c2.android.avc.encoder", false, 4096, false));
        phone.add(enc("c2.exynos.h264.encoder", true, 4096, false));
        check("a hardware encoder is the one, though a software one is listed first",
                "c2.exynos.h264.encoder".equals(HeroEncoderRule.pick(phone, 1280, 720)));

        List<HeroEncoderRule.Encoder> small = new ArrayList<>();
        small.add(enc("c2.small.avc.encoder", true, 640, false));
        small.add(enc("c2.android.avc.encoder", false, 4096, false));
        check("a hardware encoder too small for the clip: none, never the software one", HeroEncoderRule.pick(small, 1280, 720) == null);
        check("...and it is the one for a clip it takes", "c2.small.avc.encoder".equals(HeroEncoderRule.pick(small, 640, 360)));

        List<HeroEncoderRule.Encoder> two = new ArrayList<>();
        two.add(enc("c2.broken.avc.encoder", true, 4096, true));
        two.add(enc("c2.second.avc.encoder", true, 4096, false));
        check("an encoder that cannot say what it takes is passed over", "c2.second.avc.encoder".equals(HeroEncoderRule.pick(two, 1280, 720)));

        // before Android 10 the phone does not say: the name tells
        check("old Android: OMX.google is software", HeroEncoderRule.softwareByName("OMX.google.h264.encoder"));
        check("old Android: c2.android is software", HeroEncoderRule.softwareByName("c2.android.avc.encoder"));
        check("old Android: a .sw. name is software", HeroEncoderRule.softwareByName("OMX.qcom.video.encoder.avc.sw.x"));
        check("old Android: a chip maker's name is hardware", !HeroEncoderRule.softwareByName("OMX.qcom.video.encoder.avc"));
        check("no name: not counted on", HeroEncoderRule.softwareByName(null));
        List<HeroEncoderRule.Encoder> old = new ArrayList<>();
        old.add(enc("OMX.google.h264.encoder", null, 4096, false));
        check("old Android, only OMX.google: no lobby clip", HeroEncoderRule.pick(old, 1280, 720) == null);
        old.add(enc("OMX.Exynos.AVC.Encoder", null, 4096, false));
        check("old Android, a chip encoder: the clip is made with it", "OMX.Exynos.AVC.Encoder".equals(HeroEncoderRule.pick(old, 1280, 720)));
        check("what Android says wins over the name", "c2.android.odd".equals(HeroEncoderRule.pick(
                java.util.Collections.singletonList(enc("c2.android.odd", true, 4096, false)), 1280, 720)));
    }
    // ---- LOB-DEMO: a room's demo clip ----------------------------------------------------------------

    static void demos() {
        check("a room with nothing of its own plays its demo", HeroDemo.shows(true, false, false, false, true));
        check("without a clip, today's box", !HeroDemo.shows(true, false, false, false, false));
        check("the person's own work wins", !HeroDemo.shows(true, true, false, false, true));
        check("a live example wins", !HeroDemo.shows(true, false, true, false, true));
        check("nothing plays before their work has been looked for", !HeroDemo.shows(false, false, false, false, true));
        check("a folder out of reach is not an empty room", !HeroDemo.shows(true, false, false, true, true));
        check("it moves", HeroDemo.moves(HeroPick.Mode.SHARP, false, false));
        check("the phone's animations off: it rests", !HeroDemo.moves(HeroPick.Mode.SHARP, true, false));
        check("battery saver: it rests", !HeroDemo.moves(HeroPick.Mode.SHARP, false, true));
        check("still pictures chosen: it rests", !HeroDemo.moves(HeroPick.Mode.STILL, false, false));
        check("file names", HeroDemo.fileFor(HeroDemo.Room.JOYBRUSH).equals("joybrush.mp4"));
        int ink = 0xE4E4E7, ground = 0x050507;
        for (int picture : new int[]{0xFFFFFF, 0xFFFF00, 0x00FFFF, 0x808080, 0x000000})
            check("the words read over " + Integer.toHexString(picture),
                    HeroDemo.contrast(ink, ground, HeroDemo.BAND_ALPHA, picture) >= HeroDemo.WORDS_CONTRAST);
        check("and would not without the band", HeroDemo.contrast(ink, ground, 0, 0xFFFFFF) < HeroDemo.WORDS_CONTRAST);
    }

    // ---- naming ------------------------------------------------------------------------------------

    static void names() {
        check("a still's clip keeps its base and ends .hero.mp4",
                HeroClipName.forStill("hero-1733400000000.jpg").equals("hero-1733400000000.hero.mp4"));
        check("a still without an extension keeps its whole name", HeroClipName.forStill("hero").equals("hero.hero.mp4"));
        check("only the last extension goes", HeroClipName.forStill("My look.v2.png").equals("My look.v2.hero.mp4"));
        check("a clip's name is recognised in any case", HeroClipName.is("hero-1.HERO.MP4"));
        check("a plain video is not a hero clip", !HeroClipName.is("Holiday.mp4"));
        check("the suffix alone is not a clip", !HeroClipName.is(".hero.mp4"));
        check("a clip's base is its still's base", "hero-1".equals(HeroClipName.clipBase("hero-1.hero.mp4")));
        check("a clip is never mistaken for a sprite sheet", SheetName.parse("hero-1.hero.mp4") == null);
        check("a sheet is never mistaken for a clip", !HeroClipName.is(SheetName.of("hero-1", 5, 4, SheetName.WEBP)));
    }

    static void files() throws Exception {
        File dir = Files.createTempDirectory("heroclips").toFile();
        File still = new File(dir, "hero-7.jpg");
        write(still, 10);
        check("no clip beside a fresh still", HeroFiles.clipBeside(still.getPath()) == null);
        File part = HeroFiles.partFor(still);
        write(part, 100);
        check("a half-written clip is never played", HeroFiles.clipBeside(still.getPath()) == null);
        check("a finished part is published", HeroFiles.publish(part, HeroFiles.clipFor(still)));
        File clip = HeroFiles.clipBeside(still.getPath());
        check("the published clip is found beside the still", clip != null && clip.getName().equals("hero-7.hero.mp4"));
        check("the part is gone once published", !part.exists());
        File empty = new File(dir, "hero-8.jpg");
        write(empty, 10);
        write(HeroFiles.clipFor(empty), 0);
        check("an empty clip file is no clip", HeroFiles.clipBeside(empty.getPath()) == null);
        check("an empty part is not published", !HeroFiles.publish(HeroFiles.partFor(empty), HeroFiles.clipFor(empty))
                || HeroFiles.clipFor(empty).length() > 0);
        check("a content:// still has no clip beside it", HeroFiles.clipBeside("content://x/y.jpg") == null);
        check("no still, no clip", HeroFiles.clipBeside(null) == null && HeroFiles.clipBeside("") == null);
        HeroFiles.deleteBeside(still);
        check("deleting the still's clip takes it", HeroFiles.clipBeside(still.getPath()) == null);
        for (File f : dir.listFiles()) //noinspection ResultOfMethodCallIgnored
            f.delete();
        //noinspection ResultOfMethodCallIgnored
        dir.delete();
    }

    private static void write(File f, int bytes) throws Exception {
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(new byte[bytes]); }
    }

    // ---- what plays ----------------------------------------------------------------------------------

    static void fallbacks() {
        HeroPick.Mode S = HeroPick.Mode.SHARP, C = HeroPick.Mode.CLASSIC, N = HeroPick.Mode.STILL;
        check("sharp: the clip wins over the old sheet", HeroPick.choose(S, true, true, false) == HeroPick.Shown.CLIP);
        check("sharp, no clip yet: the old sheet", HeroPick.choose(S, false, true, false) == HeroPick.Shown.SHEET);
        check("sharp, neither: a drift over the still", HeroPick.choose(S, false, false, false) == HeroPick.Shown.DRIFT);
        check("classic (the old lobby): the sheet even with a clip", HeroPick.choose(C, true, true, false) == HeroPick.Shown.SHEET);
        check("classic, no sheet: the drift", HeroPick.choose(C, true, false, false) == HeroPick.Shown.DRIFT);
        check("still: never moves", HeroPick.choose(N, true, true, false) == HeroPick.Shown.STILL);
        check("remove animations: never moves", HeroPick.choose(S, true, true, true) == HeroPick.Shown.STILL);
        check("unknown stored mode is sharp", HeroPick.mode("whatever") == S && HeroPick.mode(null) == S);
        check("stored mode read back", HeroPick.mode("classic") == C && HeroPick.mode("STILL") == N);
    }

    static void sizes() {
        int[] s = HeroPick.clipSize(1080, 667, 1280);
        check("a Note 9 card keeps its real size, even sides", s[0] == 1080 && s[1] == 666);
        s = HeroPick.clipSize(2960, 900, 1280);
        check("a tablet card is capped at 1280 wide, shape kept", s[0] == 1280 && Math.abs(s[1] - 389) <= 1 && s[1] % 2 == 0);
        s = HeroPick.clipSize(0, 0, 1280);
        check("an unknown card gets a sensible size", s[0] == 1080 && s[1] == 608);
        int[] c = HeroPick.centreCrop(1920, 1080, 1080, 666);
        check("a wide picture trims its sides for a taller card", c[1] == 0 && c[3] == 1080 && c[2] < 1920 && c[0] == (1920 - c[2]) / 2);
        c = HeroPick.centreCrop(1080, 2220, 1080, 666);
        check("a tall picture trims top and bottom", c[0] == 0 && c[2] == 1080 && c[3] == 666 && c[1] == (2220 - 666) / 2);
        // SpriteLab: the whole frame, centred; pixel art at a whole-number scale
        int[] f = HeroPick.fitWhole(32, 32, 1080, 666, true);
        check("a 32 px pixel-art frame grows by a whole number", f[2] % 32 == 0 && f[2] == f[3] && f[2] <= 666 * 0.9f);
        check("it is centred", f[0] == (1080 - f[2]) / 2 && f[1] == (666 - f[3]) / 2);
        f = HeroPick.fitWhole(500, 300, 1080, 666, false);
        check("a painted frame fits whole without cropping", f[2] <= 1080 && f[3] <= 666 && Math.abs(f[2] / (float) f[3] - 500 / 300f) < 0.02f);
        f = HeroPick.fitWhole(2000, 2000, 1080, 666, true);
        check("a frame bigger than the card shrinks to fit (no whole-number rule below 1)", f[3] <= 600 && f[3] > 500);
        check("small frames are pixel art, big ones are not", HeroPick.looksLikePixelArt(64, 48) && !HeroPick.looksLikePixelArt(512, 512));
        // SpriteLab frame sequences (separate pictures) play live like sheets, within one sheet's memory
        long max = 16L * 1024 * 1024;
        int[] q = HeroPick.sequencePlan(64, 64, 12, max, 4096);
        check("a small sequence plays every frame at its own size", q[0] == 12 && q[1] == 1);
        q = HeroPick.sequencePlan(1920, 1080, 24, max, 4096);
        check("big frames are decoded smaller so the whole run fits one sheet's memory",
                q[0] == 24 && q[1] > 1 && (long) (1920 / q[1]) * (1080 / q[1]) * q[0] <= max);
        int h2 = q[1] / 2;
        check("the smallest shrink that fits is used", (long) (1920 / h2) * (1080 / h2) * q[0] > max || (1920 / h2) * q[2] > 4096);
        check("the frames sit in a grid that holds them all", q[2] * q[3] >= q[0] && (q[2] - 1) * q[3] < q[0]);
        check("no side of the laid-out sheet passes what the GPU can draw", (1920 / q[1]) * q[2] <= 4096 && (1080 / q[1]) * q[3] <= 4096);
        q = HeroPick.sequencePlan(900, 100, 25, max, 4096);
        check("wide frames shrink for the GPU's side limit even when memory is fine", q[1] == 2 && (900 / q[1]) * q[2] <= 4096);
        q = HeroPick.sequencePlan(64, 64, 5000, max, 4096);
        check("a very long sequence plays its first frames, not all of them", q[0] == HeroPick.MAX_SEQUENCE_FRAMES && q[1] == 1);
        check("one frame is no sequence", HeroPick.sequencePlan(64, 64, 1, max, 4096)[0] == 0);
        check("an unreadable frame is no sequence", HeroPick.sequencePlan(0, 64, 12, max, 4096)[0] == 0);
    }

    // ---- the moment picker -----------------------------------------------------------------------------

    static void moments() {
        List<HeroMoments.Sample> none = new ArrayList<>();
        long[] m = HeroMoments.pick(60_000, 4, 1000, none);
        check("four moments in a minute", m.length == 4);
        check("never in the first two seconds", m[0] >= 2000);
        check("never in the last two seconds", m[3] + 1000 <= 58_000);
        check("spread across the length (first in the first quarter, last in the last)", m[0] < 15_000 && m[3] > 45_000);
        check("in order and a second apart", m[1] >= m[0] + 1000 && m[2] >= m[1] + 1000 && m[3] >= m[2] + 1000);

        // black, frozen and empty frames are skipped; motion wins
        List<HeroMoments.Sample> s = new ArrayList<>();
        for (long t = 0; t <= 60_000; t += 1000) {
            float luma = 0.4f, detail = 0.2f, change = 0.02f;
            if (t >= 2000 && t <= 14_000) change = 0.0f;               // a frozen first quarter...
            if (t == 9000) change = 0.08f;                              // ...except one moving moment
            if (t >= 16_000 && t <= 29_000) luma = 0.01f;               // a black second quarter...
            if (t == 22_000) luma = 0.5f;                               // ...except one lit moment
            if (t >= 31_000 && t <= 44_000) detail = 0.0f;              // an empty third quarter...
            if (t == 40_000) detail = 0.3f;                             // ...except one full moment
            if (t == 50_000) change = 0.3f;                             // a cut in the last quarter
            s.add(new HeroMoments.Sample(t, luma, detail, change, false));
        }
        m = HeroMoments.pick(60_000, 4, 1000, s);
        check("a frozen stretch gives its one moving moment", m[0] == 9000);
        check("a black stretch gives its one lit moment", m[1] == 22_000);
        check("an empty stretch gives its one full moment", m[2] == 40_000);
        check("a cut is preferred", m[3] == 50_000);

        // each rule on its own: the unusable frame would otherwise score highest in its stretch
        List<HeroMoments.Sample> u = new ArrayList<>();
        for (long at = 0; at <= 60_000; at += 1000) {
            float luma = 0.4f, detail = 0.05f, change = 0.01f;
            if (at == 1000) { detail = 0.9f; change = 0.9f; }           // the busiest frame, inside the first 2 s
            if (at == 5000) { detail = 0.9f; change = 0.0f; }           // a frozen but busy frame
            if (at == 20_000) { detail = 0.0f; change = 0.9f; }         // a flash of one flat colour
            if (at == 35_000) { luma = 0.02f; detail = 0.9f; change = 0.9f; }   // busy but black
            if (at == 59_000) { detail = 0.9f; change = 0.9f; }         // the busiest frame, inside the last 2 s
            u.add(new HeroMoments.Sample(at, luma, detail, change, false));
        }
        m = HeroMoments.pick(60_000, 4, 1000, u);
        check("the busiest frame in the first two seconds is not picked", m[0] != 1000);
        check("a frozen frame is not picked, however busy", m[0] != 5000);
        check("a flat flash is not picked, however much it changes", m[1] != 20_000);
        check("a black frame is not picked, however busy", m[2] != 35_000);
        check("the busiest frame in the last two seconds is not picked", m[3] < 57_000);

        List<HeroMoments.Sample> t = new ArrayList<>();
        for (long at = 0; at <= 60_000; at += 1000) t.add(new HeroMoments.Sample(at, 0.4f, 0.2f, 0.02f, at == 33_000));
        m = HeroMoments.pick(60_000, 4, 1000, t);
        check("a title is preferred", m[2] == 33_000);

        List<HeroMoments.Sample> dead = new ArrayList<>();
        for (long at = 0; at <= 60_000; at += 1000) dead.add(new HeroMoments.Sample(at, 0.0f, 0.0f, 0.0f, false));
        m = HeroMoments.pick(60_000, 4, 1000, dead);
        check("an all-black video still gives four moments (the stretches' middles)", m.length == 4 && m[0] >= 2000);

        m = HeroMoments.pick(5000, 4, 1000, none);
        check("a 5 s video: as many moments as fit, inside it", m.length == 4 && m[0] >= 0 && m[3] + 1000 <= 5000);
        check("a 5 s video's moments never overlap", m[1] >= m[0] + 1000 && m[2] >= m[1] + 1000 && m[3] >= m[2] + 1000);
        m = HeroMoments.pick(2500, 4, 1000, none);
        check("a 2.5 s video: two moments", m.length == 2 && m[1] + 1000 <= 2500 && m[1] >= m[0] + 1000);
        m = HeroMoments.pick(700, 4, 1000, none);
        check("shorter than one piece: the whole video from the start", m.length == 1 && m[0] == 0);
        check("no video, no moments", HeroMoments.pick(0, 4, 1000, none).length == 0);

        // measuring a tiny frame
        int n = 48 * 27;
        int[] black = new int[n], grey = new int[n], busy = new int[n];
        java.util.Arrays.fill(black, 0xFF000000);
        java.util.Arrays.fill(grey, 0xFF808080);
        for (int i = 0; i < n; i++) busy[i] = (i % 2 == 0) ? 0xFFFFFFFF : 0xFF000000;
        float[] l1 = new float[n], l2 = new float[n], l3 = new float[n];
        float[] mb = HeroMoments.measure(black, null, l1);
        check("a black frame measures black", mb[0] < HeroMoments.BLACK);
        float[] mg = HeroMoments.measure(grey, l1, l2);
        check("a flat grey frame is lit but empty", mg[0] > 0.4f && mg[1] < HeroMoments.EMPTY);
        check("black to grey is a change", mg[2] > 0.4f);
        float[] mg2 = HeroMoments.measure(grey, l2, l3);
        check("the same frame again is frozen", mg2[2] < HeroMoments.FROZEN);
        float[] mz = HeroMoments.measure(busy, l3, new float[n]);
        check("a busy frame has detail", mz[1] > 0.9f);
        check("the first frame counts as moving (nothing to compare)", mb[2] == 1f);
    }
    // ---- the drift draws only when it visibly moves ---------------------------------------------------

    /** 18 s of the drift at 60 frames a second over a 1080 px card, stepped the way LobbyHeroMotion steps it. */
    static void drift() {
        float w = 1080f, zoom = 0.06f;
        int frames = 18 * 60, moves = 0;
        float last = Float.NaN, worstPx = 0f;
        for (int i = 0; i <= frames; i++) {
            float t = i / (float) frames;
            float e = (float) (0.5 - 0.5 * Math.cos(Math.PI * t));
            float shown = HeroPick.driftStep(e, w * zoom);
            if (i > 0 && shown != last) moves++;
            last = shown;
            worstPx = Math.max(worstPx, Math.abs(shown - e) * w * zoom);
        }
        float perSecond = moves / 18f;
        check("the drift redraws the card only when it has moved a quarter pixel (" + perSecond + "/s), not every frame",
                perSecond <= 20f);
        check("the drift is never drawn more than an eighth of a pixel from its path", worstPx <= 0.125f + 1e-3f);
        check("the drift still reaches both ends", HeroPick.driftStep(0f, w * zoom) == 0f && HeroPick.driftStep(1f, w * zoom) == 1f);
        check("a card with no size yet still drifts (no step)", HeroPick.driftStep(0.37f, 0f) == 0.37f);
    }
}
