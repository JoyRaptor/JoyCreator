import com.fadcam.ui.faditor.gif.*;
import java.util.*;

/** Job 15: GIF decoder, encoder round trip, and clip timing rules. */
public class GifTest {
    static int passed = 0, failed = 0;
    static void check(String n, boolean ok) { if (ok) passed++; else { failed++; System.out.println("FAIL " + n); } }
    static final int R = 0xFFFF0000, G = 0xFF00FF00, B = 0xFF0000FF;

    static byte[] fixture(String n) throws Exception {
        return java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("tools/jvm-harness/fixtures-gif/" + n));
    }
    static int[] solid(int w, int h, int c) { int[] a = new int[w * h]; Arrays.fill(a, c); return a; }

    public static void main(String[] a) throws Exception {
        // decoder on committed fixtures
        GifData g = GifDecoder.decode(fixture("three.gif"));
        check("3 frames", g.frameCount() == 3);
        check("size 4x4", g.width == 4 && g.height == 4);
        check("delays 100/200/50->min20? 50", g.delaysMs.get(0) == 100 && g.delaysMs.get(1) == 200 && g.delaysMs.get(2) == 50);
        check("loops forever", g.loopsForever());
        check("frame0 red", g.frames.get(0)[0] == R);
        check("frame1 green", g.frames.get(1)[5] == G);
        check("frame2 blue", g.frames.get(2)[15] == B);
        check("animated", g.isAnimated());
        GifData t = GifDecoder.decode(fixture("transparent.gif"));
        check("transparent px is alpha 0", t.frames.get(0)[0] == 0 && t.frames.get(0)[3] == R);
        check("no loop ext = play once", t.loopCount == -1);
        GifData one = GifDecoder.decode(fixture("still.gif"));
        check("one frame is still", !one.isAnimated());
        GifData dsp = GifDecoder.decode(fixture("disposal.gif"));
        check("disposal 1 keeps previous", dsp.frames.get(1)[0] == R && dsp.frames.get(1)[15] == G);
        check("disposal 2 clears frame area", dsp.frames.get(3)[0] == 0 && dsp.frames.get(3)[15] == B);

        // encoder round trip
        List<int[]> fr = new ArrayList<>();
        int[] f0 = solid(8, 8, R); int[] f1 = solid(8, 8, G); f1[9] = 0; int[] f2 = new int[64];
        for (int i = 0; i < 64; i++) f2[i] = 0xFF000000 | (i * 4 << 16) | ((i * 3) << 8) | i; // >255 not reached; also try many colours below
        fr.add(f0); fr.add(f1); fr.add(f2);
        byte[] enc = GifEncoder.encode(fr, Arrays.asList(100, 40, 200), 8, 8, 0);
        GifData back = GifDecoder.decode(enc);
        check("rt count", back.frameCount() == 3);
        check("rt delays", back.delaysMs.get(0) == 100 && back.delaysMs.get(1) == 40 && back.delaysMs.get(2) == 200);
        check("rt loop", back.loopsForever());
        check("rt pixels f0", Arrays.equals(back.frames.get(0), f0));
        check("rt transparency f1", back.frames.get(1)[9] == 0 && back.frames.get(1)[0] == G);
        check("rt exact palette f2", Arrays.equals(back.frames.get(2), f2));
        int[] big = new int[64 * 64];
        for (int i = 0; i < big.length; i++) big[i] = 0xFF000000 | ((i * 37) & 0xFF) << 16 | ((i * 91) & 0xFF) << 8 | ((i * 13) & 0xFF);
        GifData bb = GifDecoder.decode(GifEncoder.encode(Arrays.asList(big, big), Arrays.asList(60, 60), 64, 64, -1));
        check("rt many colours keeps size and count", bb.frameCount() == 2 && bb.width == 64 && bb.loopCount == -1);
        int close = 0;
        for (int i = 0; i < big.length; i++) {
            int x = bb.frames.get(0)[i];
            if (Math.abs(((x >> 16) & 255) - ((big[i] >> 16) & 255)) <= 26 && Math.abs(((x >> 8) & 255) - ((big[i] >> 8) & 255)) <= 26
                    && Math.abs((x & 255) - (big[i] & 255)) <= 26) close++;
        }
        check("rt many colours within quantiser error", close == big.length);

        // timing
        List<Integer> d = Arrays.asList(100, 200, 50);
        check("default fps from shortest delay", Math.abs(GifClipTiming.defaultFps(d) - 20f) < 0.01f);
        check("weights hold uneven delays", GifClipTiming.weights(d).equals(Arrays.asList(2, 4, 1)));
        GifClipTiming.Clip c = GifClipTiming.Clip.whole(10, 10f, 1000);
        check("length 10 frames at 10fps = 1s", c.lengthMs() == 1000);
        GifClipTiming.Clip f2x = c.withFps(20f);
        check("fps up keeps range, shrinks time", f2x.rangeFrames() == 10 && f2x.lengthMs() == 500 && f2x.startMs == 1000);
        check("fps down grows time", c.withFps(5f).lengthMs() == 2000);
        GifClipTiming.Clip r = c.withIn(2).withOut(5);
        check("range 2..5 is 4 frames", r.rangeFrames() == 4 && r.lengthMs() == 400);
        check("in caret moves start so frames keep times", r.startMs == 1200);
        check("unlocked drag moves only one caret", c.withIn(2).withOut(5).dragOut(2).inFrame == 2 && c.withIn(2).withOut(5).dragOut(2).outFrame == 7);
        GifClipTiming.Clip lk = r.withLock(true).dragIn(3);
        check("locked drag moves both, same length", lk.inFrame == 5 && lk.outFrame == 8 && lk.rangeFrames() == 4);
        check("locked drag clamps at end", r.withLock(true).dragOut(99).outFrame == 9 && r.withLock(true).dragOut(99).rangeFrames() == 4);
        check("start here", c.startHere(1300).inFrame == 3);
        check("end here", c.endHere(1300).outFrame == 3);
        check("expand whole", r.expandAll().inFrame == 0 && r.expandAll().outFrame == 9 && r.expandAll().frameAt(1000) == 0);
        check("loop wraps", c.loopFrameAt(1000 + 1000, false) == 0 && c.loopFrameAt(1000 + 1100, false) == 1);
        check("ping-pong 0 1 2 3 2 1 0", pp(GifClipTiming.Clip.whole(4, 10f, 0)).equals("0123210123"));
        check("single frame range stable", c.withIn(4).withOut(4).loopFrameAt(5000, true) == 4);

        // preview == export: both sample the same function at frame times
        GifClipTiming.Clip e = r;
        boolean same = true;
        for (int i = 0; i < 20; i++) {
            long tm = e.startMs + i * 100L + 1;
            if (e.loopFrameAt(tm, true) != e.loopFrameAt(e.startMs + Math.round(i * 100.0) + 1, true)) same = false;
        }
        check("export frame times match preview", same);
        // job 23: the GIF as a sprite sheet (the Studio's Add > Sprite door)
        GifSheet sh = GifSheet.of(g);
        check("sheet: 3 frames on a 2 x 2 grid", sh != null && sh.cols == 2 && sh.rows == 2 && sh.width == 8 && sh.height == 8);
        check("sheet: frame 0 top left, frame 1 top right, frame 2 bottom left",
                sh.argb[0] == R && sh.argb[4 + 1 * 8 + 1] == G && sh.argb[(4 + 3) * 8 + 3] == B);
        check("sheet: the empty fourth cell is see-through", sh.argb[7 * 8 + 7] == 0);
        check("sheet: holds and rate from the delays (50 ms tick: 2, 4, 1 at 20 fps)",
                sh.weights.equals(Arrays.asList(2, 4, 1)) && Math.abs(sh.fps - 20f) < 1e-3);
        check("sheet: a looping GIF makes a loop clip", "loop".equals(sh.clipType));
        check("sheet: a GIF without the loop block plays once", GifSheet.of(bb) != null && "once".equals(GifSheet.of(bb).clipType));
        check("sheet: a still GIF stays a picture", GifSheet.of(one) == null);
        GifData huge = new GifData(); huge.width = 5000; huge.height = 10;
        huge.frames.add(new int[50000]); huge.frames.add(new int[50000]); huge.delaysMs.add(100); huge.delaysMs.add(100);
        check("sheet: too wide for one sheet is refused, not cut", GifSheet.of(huge) == null);
        // impatient sizes (12-24): a long strip of a GIF fits on a sheet of another shape than the square one
        for (int[] q : new int[][]{{700, 40, 40}, {40, 700, 40}, {1001, 3, 40}, {101, 77, 200}, {1, 1, 200}, {1365, 1365, 9}}) {
            GifData odd = new GifData(); odd.width = q[0]; odd.height = q[1];
            for (int i = 0; i < q[2]; i++) { int[] f = new int[q[0] * q[1]]; Arrays.fill(f, 0xFF000000 | (i + 1)); odd.frames.add(f); odd.delaysMs.add(100); }
            GifSheet o = GifSheet.of(odd);
            boolean all = o != null && o.width <= GifSheet.MAX_SIDE && o.height <= GifSheet.MAX_SIDE && o.cols * o.rows >= q[2];
            for (int i = 0; all && i < q[2]; i++)
                all = o.argb[(i / o.cols) * q[1] * o.width + (i % o.cols) * q[0]] == (0xFF000000 | (i + 1))
                        && o.argb[((i / o.cols + 1) * q[1] - 1) * o.width + (i % o.cols + 1) * q[0] - 1] == (0xFF000000 | (i + 1));
            check("sheet: " + q[2] + " frames of " + q[0] + " x " + q[1] + " all fit, each in its own cell", all);
        }
        GifData many = new GifData(); many.width = 1366; many.height = 1366;
        for (int i = 0; i < 9; i++) { many.frames.add(new int[0]); many.delaysMs.add(100); }
        check("sheet: one pixel more than fits is refused", GifSheet.of(many) == null);
        check("sheet: GIF bytes are recognised by their start", GifSheet.looksLikeGif(fixture("three.gif")) && !GifSheet.looksLikeGif(new byte[]{(byte) 0x89, 'P', 'N', 'G', 0, 0}));
        System.out.println("GifTest: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
    static String pp(GifClipTiming.Clip c) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 10; i++) s.append(c.loopFrameAt(i * 100L + 1, true));
        return s.toString();
    }
}
