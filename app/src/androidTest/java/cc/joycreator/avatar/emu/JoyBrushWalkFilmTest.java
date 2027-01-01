package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;
import com.fadcam.ui.faditor.gif.GifData;
import com.fadcam.ui.faditor.gif.GifDecoder;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** An animation board of three frames over two layers: each frame its own picture, a stroke undone in one frame only, left and opened again, and the film (a GIF) frame by frame against the canvas. */
@RunWith(AndroidJUnit4.class)
public class JoyBrushWalkFilmTest extends JoyBrushWalkHand {
    /** Inside the board: where each frame's own band goes, and a place of the board nothing is painted on. */
    private static final double[][] BANDS = {{.5, .4}, {.5, .5}, {.5, .6}};
    private static final int[] INKS = {ROSE, LEAF, SEA};

    private Set<String> exports() throws Exception {
        Set<String> s = new HashSet<>();
        io(() -> {
            String dir = folder().prepareDir(Placement.What.EXPORT, null, null, null);
            for (JoyFs.Entry e : folder().fs.list(dir)) if (!e.dir) s.add(Placement.join(dir, e.name));
        });
        return s;
    }

    /** The one Animation board of the drawing. */
    private Object board() throws Exception {
        for (Object b : (Iterable<?>) call(call(get(jb, "canvas"), "getBoardDocument"), "getBoards"))
            if (String.valueOf(call(b, "getKind")).equals("ANIMATION")) return b;
        throw new AssertionError("there is no Animation board");
    }

    private int frames() throws Exception { return ((java.util.List<?>) call(board(), "getFrames")).size(); }

    private boolean shown(int at) throws Exception {
        int i = 0;
        for (Object l : (Iterable<?>) call(call(get(jb, "canvas"), "getLayers"), "getLayers")) if (i++ == at) return (Boolean) call(l, "getVisible");
        throw new AssertionError("no layer " + at + ": " + names());
    }

    private void frame(int n) { press("Frame " + n + "."); Emu.sleep(2500); still(); }

    /** Each frame's own colours: its band, and those of the frames it was made from. */
    private void frameIs(String shot, int n, String when) throws Exception {
        for (int i = 0; i < 3; i++) is(at(shot, BANDS[i])[0], i <= n ? INKS[i] : PAPER, 10, when + ", frame " + (n + 1) + ": band " + (i + 1) + (i <= n ? "" : " is not there yet"));
    }

    @Test
    public void theFilmIsWhatTheFramesShow() throws Exception {
        newDrawingWithFolder("jb-walk-film");
        int[][] page = new int[3][];
        step("an Animation board", () -> {
            broad();
            for (double[] b : BANDS) doc(b[0], b[1]);
            press("Tools — ");
            press("=Animation board");
            drag(.25, .32, .75, .68);
            shot("0-form");
            Emu.clickText("=Apply", 10_000);
            Emu.sleep(5000);
            check(frames() == 1, "it has one frame: " + frames());
        });
        step("three frames, a band more in each", () -> {
            for (int i = 0; i < 3; i++) {
                if (i > 0) {
                    press("Add a frame");
                    Emu.sleep(2500);
                    check(frames() == i + 1, "Add a frame makes one more: " + frames());
                }
                brush();
                colour(INKS[i]);
                band(.33, BANDS[i][1], .67, BANDS[i][1]);
                page[i] = page((i + 1) + "-painted");
                frameIs((i + 1) + "-painted", i, "as painted");
            }
        });
        step("one frame after the other", () -> {
            for (int i = 0; i < 3; i++) {
                frame(i + 1);
                same(page[i], page("4-frame" + (i + 1)), 6, "frame " + (i + 1) + " shows what was painted in it");
            }
        });
        step("one more stroke in the second frame, undone and done again", () -> {
            frame(2);
            brush();
            colour(SUN);
            band(.4, .36, .4, .64);
            int[] more = page("5-more");
            undo();
            same(page[1], page("6-undo"), 6, "one Undo takes it back");
            redo();
            same(more, page("7-redo"), 6, "one Redo brings it back");
            frame(3);
            same(page[2], page("8-third"), 6, "the third frame has none of it");
            frame(2);
            undo();
            same(page[1], page("9-undo"), 6, "undone once more after looking at another frame");
        });
        step("a hidden layer with paint in the second frame, deleted and undone", () -> {
            frame(2);
            addLayer();
            int top = names().size() - 1;
            onLayer(top);
            brush();
            colour(SUN);
            band(.4, .36, .4, .64);
            int[] with = page("9a-above");
            frame(3);
            same(page[2], page("9b-third"), 6, "the third frame has none of it");
            frame(2);
            option("=Hide");
            layers(false);
            same(page[1], page("9c-hidden"), 6, "hidden, the second frame is as it was");
            option("=Delete layer");
            layers(false);
            check(names().size() == top, "the layer is gone: " + names());
            undo();
            check(names().size() == top + 1, "Undo brings the layer back: " + names());
            check(!shown(top), "and it is hidden, as it was");
            for (int i = 0; i < 3; i++) {
                frame(i + 1);
                same(page[i], page("9d-back" + (i + 1)), 6, "the hidden layer back, frame " + (i + 1) + " is as it was");
            }
            frame(2);
            onLayer(top);
            option("=Show");
            layers(false);
            same(with, page("9e-shown"), 6, "shown, its paint is in the second frame");
            frame(3);
            same(page[2], page("9f-third"), 6, "and not in the third");
            onLayer(top);
            option("=Hide");
            layers(false);
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            check(!shown(names().size() - 1), "the hidden layer is hidden still");
            check(frames() == 3, "the board has its three frames: " + frames());
            shot("10-reopened");
            List<String> says = new ArrayList<>();
            seen(v -> { if (v.getContentDescription() != null) says.add(v.getContentDescription().toString()); return false; });
            log.append("on the screen: ").append(says).append('\n');
            check(seen("Animation, ") != null, "the board's icon is there to open it with");
            press("Tools — ");                                                              // (the other way to it, which is always there)
            press("Boards…");
            Emu.clickText("=Animation", 10_000);
            Emu.sleep(2500);
            for (int i = 0; i < 3; i++) {
                frame(i + 1);
                same(page[i], page("10-reopened" + (i + 1)), 6, "opened again, frame " + (i + 1) + " is as it was");
            }
        });
        step("the film", () -> {
            Set<String> had = exports(), now = new HashSet<>();
            press("Export: the whole");
            View[] go = {null};
            check(until(15_000, () -> (go[0] = sheet(v -> String.valueOf(v.getContentDescription()).startsWith("Export ") && String.valueOf(v.getContentDescription()).contains(", GIF"))) != null),
                "the export sheet offers the whole animation as a GIF");
            shot("11-sheet");
            View paper = sheet(v -> "Include paper in exported images".contentEquals(String.valueOf(v.getContentDescription())));
            check(paper instanceof android.widget.CheckBox, "with a box for the paper");
            if (paper instanceof android.widget.CheckBox && !((android.widget.CheckBox) paper).isChecked()) { Emu.tap(paper); Emu.sleep(1000); }
            Emu.tap(go[0]);
            until(180_000, () -> {
                try {
                    now.clear();
                    now.addAll(exports());
                    now.removeAll(had);
                    return !now.isEmpty();
                } catch (Exception e) {
                    return false;
                }
            });
            Emu.sleep(2000);
            check(now.size() == 1 && now.iterator().next().endsWith(".gif"), "one GIF is in the Joy Creator folder " + now);
            byte[][] raw = {null};
            String at = now.iterator().next();
            io(() -> raw[0] = folder().readAll(at));
            GifData film = GifDecoder.decode(raw[0]);
            log.append("the GIF is ").append(film.width).append(" x ").append(film.height).append(", ").append(film.frameCount()).append(" frames, ").append(film.delaysMs).append(" ms\n");
            check(film.frameCount() == 3, "it has the three frames: " + film.frameCount());
            check(film.loopsForever(), "it goes round for ever, as the board does");
            Object r = call(board(), "getRect");
            double x = ((Number) call(r, "getX")).doubleValue(), y = ((Number) call(r, "getY")).doubleValue(), k = film.width / ((Number) call(r, "getW")).doubleValue();
            for (int f = 0; f < Math.min(3, film.frameCount()); f++) {
                Bitmap g = Bitmap.createBitmap(film.width, film.height, Bitmap.Config.ARGB_8888), b = Bitmap.createBitmap(film.width, film.height, Bitmap.Config.ARGB_8888);
                g.setPixels(film.frames.get(f), 0, film.width, 0, 0, film.width, film.height);
                b.eraseColor(PAPER);
                new Canvas(b).drawBitmap(g, 0, 0, null);
                Emu.save(b, new java.io.File(out, "film-" + (f + 1) + ".png"));
                int[] canvas = page[f].clone(), is = new int[canvas.length];
                int n = 0, off = 0;
                for (int i = 0; i < is.length; i++) {
                    double px = (places()[i][0] - x) * k, py = (places()[i][1] - y) * k;
                    if (px < 6 || py < 6 || px > film.width - 6 || py > film.height - 6 || canvas[i] == 0) continue;
                    is[i] = around(b, (float) px, (float) py);
                    if (is[i] == 0) continue;
                    n++;
                    if (apart(is[i], canvas[i]) > 12) off++;
                }
                check(n > 60 && off <= n / 100, "frame " + (f + 1) + " of the film is what the canvas shows (" + off + " of " + n + " places off)");
            }
        });
        end();
    }
}
