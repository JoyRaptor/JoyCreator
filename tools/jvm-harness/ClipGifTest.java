import com.fadcam.ui.faditor.gif.GifData;
import com.fadcam.ui.faditor.gif.GifDecoder;
import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.sprite.ClipGifPlan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * W1-P057: a saved sprite clip becomes a small moving GIF in the order and timing the clip chip
 * plays it, and the GIF decodes back to the same frames, delays and loop.
 */
public class ClipGifTest {
    static int fails = 0, passes = 0;

    static void check(boolean ok, String what) {
        if (ok) { passes++; System.out.println("PASS " + what); }
        else { fails++; System.out.println("FAIL " + what); }
    }

    public static void main(String[] a) {
        List<Integer> frames = Arrays.asList(4, 5, 6, 7);
        List<Integer> weights = Arrays.asList(1, 2, 1, 3);

        ClipGifPlan loop = ClipGifPlan.of(frames, weights, 10f, "loop");
        check(Arrays.equals(loop.cells, new int[]{4, 5, 6, 7}), "loop keeps the clip's cells in order");
        check(Arrays.equals(loop.delaysMs, new int[]{100, 200, 100, 300}), "holds become longer delays (10 fps)");
        check(loop.loopCount == 0, "loop repeats forever");

        ClipGifPlan ping = ClipGifPlan.of(frames, weights, 10f, "pingpong");
        check(Arrays.equals(ping.cells, new int[]{4, 5, 6, 7, 6, 5}), "ping-pong mirrors without repeating its ends");
        check(Arrays.equals(ping.delaysMs, new int[]{100, 200, 100, 300, 100, 200}), "mirrored frames keep their own holds");
        check(ping.loopCount == 0, "ping-pong repeats forever");

        ClipGifPlan once = ClipGifPlan.of(frames, null, 8f, "once");
        check(once.loopCount == -1, "once plays once");
        check(Arrays.equals(once.delaysMs, new int[]{125, 125, 125, 125}), "no weights = every frame one tick");

        ClipGifPlan one = ClipGifPlan.of(Arrays.asList(3), null, 12f, "pingpong");
        check(Arrays.equals(one.cells, new int[]{3}), "a one-frame ping-pong is one frame");

        ClipGifPlan nul = ClipGifPlan.of(Arrays.asList(2, null), null, 0f, null);
        check(nul.cells[1] == 0, "a missing frame draws cell 0, as the chip does");
        check(nul.delaysMs[0] > 0, "a zero fps never makes an endless or zero delay");

        check(Arrays.equals(ClipGifPlan.size(2f, 240), new int[]{240, 120}), "wide cell: 240 x 120");
        check(Arrays.equals(ClipGifPlan.size(0.5f, 240), new int[]{120, 240}), "tall cell: 120 x 240");
        check(Arrays.equals(ClipGifPlan.size(Float.NaN, 240), new int[]{240, 240}), "bad aspect falls back to square");
        check(ClipGifPlan.fileName("Walk / left!").equals("Walk-left.gif"), "file name from the clip name");
        check(ClipGifPlan.fileName("  ").equals("clip.gif"), "empty name still gets a file name");

        // Round trip: encode the planned frames and decode them back.
        int w = 6, h = 4;
        List<int[]> px = new ArrayList<>();
        List<Integer> delays = new ArrayList<>();
        for (int k = 0; k < ping.cells.length; k++) {
            int[] f = new int[w * h];
            int colour = 0xFF000000 | (ping.cells[k] * 30 << 16) | (0x40 << 8) | 0x20;
            for (int i = 0; i < f.length; i++) f[i] = (i % w == 0) ? 0x00000000 : colour;
            px.add(f);
            delays.add(ping.delaysMs[k]);
        }
        byte[] gif = GifEncoder.encode(px, delays, w, h, ping.loopCount);
        GifData back = GifDecoder.decode(gif);
        check(back.frameCount() == ping.cells.length, "GIF holds every planned frame (" + back.frameCount() + ")");
        check(back.loopsForever(), "GIF loops forever");
        boolean delaysOk = back.delaysMs.size() == delays.size();
        for (int k = 0; delaysOk && k < delays.size(); k++) delaysOk = back.delaysMs.get(k).intValue() == delays.get(k);
        check(delaysOk, "GIF delays match the plan " + back.delaysMs);
        boolean pixelsOk = true;
        for (int k = 0; pixelsOk && k < px.size(); k++) {
            int[] f = back.frames.get(k), o = px.get(k);
            for (int i = 0; i < o.length; i++) {
                boolean clear = (o[i] >>> 24) < 128;
                if (clear ? (f[i] >>> 24) >= 128 : f[i] != o[i]) { pixelsOk = false; break; }
            }
        }
        check(pixelsOk, "GIF pixels match, see-through stays see-through");
        GifData onceBack = GifDecoder.decode(GifEncoder.encode(px.subList(0, 2), delays.subList(0, 2), w, h, -1));
        check(!onceBack.loopsForever(), "a once clip's GIF does not loop");

        System.out.println(passes + " passed, " + fails + " failed");
        System.exit(fails == 0 ? 0 : 1);
    }
}
