package cc.joycreator.avatar.emu;

import static org.junit.Assert.assertEquals;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.gif.GifData;
import com.fadcam.ui.faditor.gif.GifDecoder;
import com.fadcam.ui.faditor.gif.GifEncoder;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.sprite.ClipGifPlan;
import com.fadcam.ui.faditor.sprite.SpriteFrameResolver;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.fadcam.ui.faditor.sprite.SpriteSheetEditorActivity;
import com.fadcam.ui.faditor.sprite.SpriteSheetRenderer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Sprite Lab in a hurry (12-24): a sheet of 200 cells of an odd size, and GIFs nobody planned for (long and thin, one pixel wide), each
 * brought in, sent to Studio and made into a film that shows the right cell, whole, sharp, and nothing of the cell beside it.
 * Neighbouring cells are red and blue, side by side and one above the other.
 */
@RunWith(AndroidJUnit4.class)
public class SpriteLabImpatientTest extends ImpatientChecks {
    private File in;

    @Test
    public void hurried() throws Exception {
        out = Emu.dir("spritelab-impatient");
        in = Emu.dir("spritelab-impatient-in");
        Emu.turn();
        try {
            step("a sheet of 200 cells", this::twoHundred);
            step("a GIF of 101 x 37", () -> gif(101, 37, 7));
            step("a GIF of 700 x 40, forty frames", () -> gif(700, 40, 40));
            step("a GIF of 1001 x 3", () -> gif(1001, 3, 6));
            step("a GIF of 1 x 200", () -> gif(1, 200, 6));
        } finally {
            clean();
        }
        assertEquals("in a hurry:\n" + log, 0, fails);
    }

    private void twoHundred() throws Throwable {
        int cols = 20, rows = 10, cell = 205;                                     // 4100 x 2050
        Bitmap b = Bitmap.createBitmap(cols * cell, rows * cell, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        for (int i = 0; i < cols * rows; i++) {
            int x = i % cols, y = i / cols;
            p.setColor((x + y) % 2 == 0 ? Color.RED : Color.BLUE);
            c.drawRect(x * cell, y * cell, (x + 1) * cell, (y + 1) * cell, p);
            for (int k = 0; k < 30; k++) {                                        // fine stripes: three pixels white, three black
                p.setColor(k % 2 == 0 ? Color.WHITE : Color.BLACK);
                c.drawRect(x * cell + 57 + k * 3, y * cell + 90, x * cell + 60 + k * 3, y * cell + 115, p);
            }
        }
        File f = new File(in, "TEST hurried.20x10.sprite.png");
        try (FileOutputStream o = new FileOutputStream(f)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        b.recycle();
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, f);
        SpriteSheet s = (SpriteSheet) get(a, "sheet");
        check(s.getCols() == 20 && s.getRows() == 10, "200 cells: " + s.getCols() + " x " + s.getRows());
        check(((List<?>) get(a, "labSeq")).size() == 200, "all of them in the strip (" + ((List<?>) get(a, "labSeq")).size() + ")");
        shot("1-two-hundred");
        SpriteSheet.Preset clip = new SpriteSheet.Preset("hurried", "hurried");
        clip.type = "loop";
        for (int i = 0; i < 200; i++) { clip.frames.add(i); clip.weights.add(1); }
        // as "Send as GIF" writes it
        java.lang.reflect.Method write = Class.forName("com.fadcam.ui.faditor.sprite.ClipGifShare").getDeclaredMethod("write",
                android.app.Activity.class, SpriteSheetRenderer.class, ClipGifPlan.class, String.class);
        write.setAccessible(true);
        File gif = (File) write.invoke(null, a, get(a, "renderer"), ClipGifPlan.of(clip.frames, clip.weights, 10f, clip.type), "hurried.gif");
        GifData g = gif == null ? null : GifDecoder.decode(java.nio.file.Files.readAllBytes(gif.toPath()));
        check(g != null && g.frames.size() == 200, "as a GIF: " + (g == null ? "nothing" : g.frames.size() + " frames of " + g.width + " x " + g.height));
        if (g != null) {
            int wrong = 0;
            for (int i = 0; i < g.frames.size(); i++)
                if (red(g.frames.get(i)[g.width * 2 + g.width / 2]) != even(i, 20) || red(g.frames.get(i)[g.width * 3 - 1]) != even(i, 20)) wrong++;
            check(wrong == 0, "every frame of it its own cell to the edge (" + wrong + " wrong)");
            Bitmap one = Bitmap.createBitmap(g.frames.get(7), g.width, g.height, Bitmap.Config.ARGB_8888);
            Emu.save(one, new File(out, "1-gif-frame.png"));
            check(stripes(one) >= 27, "and as sharp as it was drawn (" + stripes(one) + " of 29 stripes' edges)");
        }
        send(a, "2", 20, true, cell, cell);
    }

    private static boolean even(int i, int cols) { return (i % cols + i / cols) % 2 == 0; }

    /** How many of the 29 edges between a cell's fine stripes can be told. */
    private static int stripes(Bitmap f) {
        int turns = 0, w = f.getWidth(), y = f.getHeight() / 2;
        boolean light = true;
        for (int x = Math.round(w * 57f / 205); x < w * 147f / 205; x++) {
            int l = Color.green(f.getPixel(x, y));
            if (light ? l < 70 : l > 185) { light = !light; turns++; }
        }
        return turns;
    }

    private static boolean red(int c) { return Color.red(c) > Color.blue(c); }

    private void gif(int w, int h, int n) throws Throwable {
        List<int[]> frames = new ArrayList<>();
        List<Integer> d = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int[] px = new int[w * h];
            Arrays.fill(px, i % 2 == 0 ? Color.RED : Color.BLUE);
            frames.add(px);
            d.add(100);
        }
        String name = w + "x" + h;
        File f = new File(in, "TEST gif " + w + " by " + h + ".gif");
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(GifEncoder.encode(frames, d, w, h, 0)); }
        SpriteSheetEditorActivity a = SpriteLabEdgeTest.newOne(app, f);
        SpriteSheet s = (SpriteSheet) get(a, "sheet");
        check(s.getPresets().size() == 1 && s.getPresets().get(0).frames.size() == n, name + ": all " + n + " frames came in ("
                + (s.getPresets().isEmpty() ? "one still picture" : s.getPresets().get(0).frames.size() + " on " + s.getCols() + " x " + s.getRows()) + ")");
        shot(name + "-lab");
        send(a, name, 0, false, w, h);
    }

    /** Use in Studio, then the film in the middle of a frame: the colour of the cell Studio's own rule names, edge to edge. */
    private void send(SpriteSheetEditorActivity a, String name, int cols, boolean stripes, int cellW, int cellH) throws Throwable {
        Object clip = ui(() -> call(a, "inHand"));
        ui(() -> call(a, "useInStudio", clip));
        FaditorEditorActivity st = studio(1);
        shot(name + "-studio");
        try {
            FaditorProject p = (FaditorProject) get(st, "project");
            SpriteOverlayItem it = p.getTimeline().getSpriteOverlays().get(0);
            SpriteSheet s = p.spriteSheetById(it.getSheetId());
            long tick = Math.round(1000 / Math.max(1f, s.getFps()));
            long ms = it.getStartMs() + tick * 7 + tick / 2;
            int cell = SpriteFrameResolver.resolveCellAt(s, it, ms);
            boolean want = cols > 0 ? even(cell, cols) : cell % 2 == 0;
            Bitmap f = film(st, ms, name, null);
            // where the sprite is in the film: all of it, but for a thin one, which has black round it
            int l = f.getWidth(), t = f.getHeight(), r = -1, b = -1;
            for (int y = 0; y < f.getHeight(); y++) for (int x = 0; x < f.getWidth(); x++) {
                int q = f.getPixel(x, y);
                if (Color.red(q) + Color.blue(q) < 120) continue;
                l = Math.min(l, x);
                t = Math.min(t, y);
                r = Math.max(r, x);
                b = Math.max(b, y);
            }
            check(r > l && b >= t, name + ": the sprite is in the film");
            if (r <= l || b < t) return;
            if (r - l > 60 && b - t > 60) check(Math.abs((r - l + 1f) / (b - t + 1f) * cellH / cellW - 1) < .03, name + ": in its own shape (" + (r - l + 1) + " x " + (b - t + 1) + ")");
            f = Bitmap.createBitmap(f, l, t, r - l + 1, b - t + 1);
            int w = f.getWidth(), h = f.getHeight(), other = 0, own = 0, in = Math.min(Math.max(2, Math.min(w, h) / 100), (Math.min(w, h) - 1) / 2);
            for (int i = 0; i < 40; i++) {
                int x = in + (w - 1 - 2 * in) * i / 39, y = in + (h - 1 - 2 * in) * i / 39;
                for (int q : new int[]{f.getPixel(x, in), f.getPixel(x, h - 1 - in), f.getPixel(in, y), f.getPixel(w - 1 - in, y)}) {
                    if (Color.red(q) + Color.blue(q) < 90) continue;
                    if (red(q) == want && Math.abs(Color.red(q) - Color.blue(q)) > 90) own++;
                    else other++;
                }
            }
            check(own > 100 && other == 0, name + ": the film shows cell " + cell + " (" + (want ? "red" : "blue") + ") to its edges and nothing of the next one ("
                    + own + " right, " + other + " wrong of 160)");
            if (stripes) {
                check(stripes(f) >= 27, name + ": and as sharp as it was drawn (" + stripes(f) + " of 29 stripes' edges)");
            }
        } finally {
            ui(() -> {
                st.finish();
                a.finish();
                return null;
            });
            Emu.sleep(1500);
        }
    }
}
