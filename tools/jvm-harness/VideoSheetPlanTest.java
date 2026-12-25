import com.fadcam.ui.faditor.sprite.CornerKey;
import com.fadcam.ui.faditor.sprite.VideoFramePlan;
import com.fadcam.ui.faditor.sprite.VideoPick;

/** P059: the numbers behind "sprite sheet from a video": which moments, the grid, the cell, the speed, the backdrop colour. */
public class VideoSheetPlanTest {
    static int bad = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "PASS  " : "FAIL  ") + n); if (!ok) bad++; }

    static int[] flat(int w, int h, int rgb) { int[] a = new int[w * h]; java.util.Arrays.fill(a, 0xFF000000 | rgb); return a; }

    public static void main(String[] x) {
        long[] t = VideoFramePlan.timesUs(1000, 4);
        check("4 frames of a 1 s clip are the middles of 4 slices", t.length == 4 && t[0] == 125_000 && t[3] == 875_000);
        check("times are strictly increasing and inside the clip", t[0] < t[1] && t[1] < t[2] && t[2] < t[3] && t[3] < 1_000_000);
        check("a count over the cap is held to the cap", VideoFramePlan.timesUs(5000, 500).length == VideoFramePlan.MAX_FRAMES);
        check("a count of zero still gives one frame", VideoFramePlan.timesUs(5000, 0).length == 1);
        int[] g = VideoFramePlan.grid(10);
        check("10 frames lie on a 4 x 3 grid", g[0] == 4 && g[1] == 3);
        int[] g1 = VideoFramePlan.grid(1);
        check("1 frame is a 1 x 1 grid", g1[0] == 1 && g1[1] == 1);
        int[] c = VideoFramePlan.cell(1920, 1080, 4, 3);
        check("a 1080p clip's cell is cut to 512 on the long edge, shape kept", c[0] == 512 && c[1] == 288);
        int[] small = VideoFramePlan.cell(100, 50, 2, 2);
        check("a small clip is never enlarged", small[0] == 100 && small[1] == 50);
        int[] big = VideoFramePlan.cell(512, 512, 8, 8);
        check("8 x 8 cells of 512 are halved until the sheet fits 4096", big[0] * 8 <= 4096 && big[1] * 8 <= 4096 && big[0] == 512);
        int[] huge = VideoFramePlan.cell(4000, 4000, 8, 8);
        check("the sheet never exceeds 4096 a side", huge[0] * 8 <= 4096 && huge[1] * 8 <= 4096);
        check("8 frames over 2 s play at 4 fps", Math.abs(VideoFramePlan.fps(8, 2000) - 4f) < 0.001f);
        check("fps is held between 1 and 24", VideoFramePlan.fps(64, 1000) == 24f && VideoFramePlan.fps(1, 60000) == 1f);

        long[] part = VideoFramePlan.timesUs(1000, 2000, 4);
        check("a part of the clip: the middles of its own slices", part.length == 4 && part[0] == 1_125_000 && part[3] == 1_875_000);
        long[] keep = VideoFramePlan.without(part, new boolean[]{false, true, false, true});
        check("two left out", keep.length == 2 && keep[0] == part[0] && keep[1] == part[2]);
        check("all left out is none left out", VideoFramePlan.without(part, new boolean[]{true, true, true, true}).length == 4);
        check("the start is held before the end", java.util.Arrays.equals(VideoFramePlan.drag(0, 1000, 3000, true, 2500), new long[]{900, 1000}));
        check("and inside the clip", java.util.Arrays.equals(VideoFramePlan.drag(500, 1000, 3000, true, -40), new long[]{0, 1000}));
        check("the end is held after the start", java.util.Arrays.equals(VideoFramePlan.drag(2000, 3000, 3000, false, 10), new long[]{2000, 2100}));
        check("and inside the clip too", java.util.Arrays.equals(VideoFramePlan.drag(2000, 2500, 3000, false, 9000), new long[]{2000, 3000}));
        check("a clip of 40 ms keeps its ends", java.util.Arrays.equals(VideoFramePlan.drag(0, 40, 40, true, 30), new long[]{0, 40}));
        check("the nearer end is taken", VideoFramePlan.takesStart(10, 0, 100) && !VideoFramePlan.takesStart(90, 0, 100));
        VideoPick p = new VideoPick();
        check("nothing chosen: twelve along the whole clip, as before", p.timesUs(6000).length == 12 && java.util.Arrays.equals(p.timesUs(6000), VideoFramePlan.timesUs(6000, 12)) && Math.abs(p.fps(6000) - 2f) < 0.001f);
        p.take(1000, 3000, 8);
        check("8 frames of 2 s play at 4 fps", p.timesUs(6000).length == 8 && p.timesUs(6000)[0] == 1_125_000 && Math.abs(p.fps(6000) - 4f) < 0.001f);
        check("one left out", p.flip(0) && p.isOut(0) && p.kept() == 7 && p.timesUs(6000)[0] == 1_375_000);
        check("the others keep the clip's speed", Math.abs(p.fps(6000) - 4f) < 0.001f);
        VideoPick q = p.copy();
        check("and back in; a copy is its own", p.flip(0) && p.kept() == 8 && q.kept() == 7);
        for (int i = 0; i < 7; i++) p.flip(i);
        check("the last one stays", p.kept() == 1 && !p.flip(7) && p.kept() == 1 && p.flip(3) && p.kept() == 2);
        p.take(0, 3000, 8);
        check("another part: none is left out", p.kept() == 8);
        check("an end past the clip (a clip read shorter) is the clip's end", p.timesUs(1000)[7] < 1_000_000);

        check("green all round is the backdrop", CornerKey.pick(flat(100, 100, 0x00FF00), 100, 100) == 0xFF00FF00);
        int[] three = flat(100, 100, 0xFFFFFF);
        for (int yy = 95; yy < 100; yy++) for (int xx = 95; xx < 100; xx++) three[yy * 100 + xx] = 0xFF112233;  // a sprite foot in one corner
        check("three agreeing corners still give the backdrop", CornerKey.pick(three, 100, 100) == 0xFFFFFFFF);
        int[] busy = flat(100, 100, 0x000000);
        for (int yy = 0; yy < 5; yy++) for (int xx = 0; xx < 5; xx++) busy[yy * 100 + xx] = 0xFFFF0000;
        for (int yy = 0; yy < 5; yy++) for (int xx = 95; xx < 100; xx++) busy[yy * 100 + xx] = 0xFF00FF00;
        check("a busy background (two corners differ) is not keyed", CornerKey.pick(busy, 100, 100) == 0);
        check("an empty or tiny picture is not keyed", CornerKey.pick(null, 0, 0) == 0 && CornerKey.pick(new int[1], 1, 1) == 0);
        System.out.println(bad == 0 ? "ALL PASS" : bad + " FAILED");
        System.exit(bad == 0 ? 0 : 1);
    }
}
