package com.fadcam.looks;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.AppActions;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import cc.joycreator.joybrush.android.library.DrawingLibrary;

/**
 * How long the person waits to open, leave and switch between heavy JoyBrush drawings on a real phone: many photos,
 * many boards, a long animation, realistic paint, and a document board whose picture is missing. Every number is the
 * time from the tap (the screen asked for) until the drawing is loaded and the pen may draw. Makes TEST drawings and
 * deletes them all.
 */
@RunWith(AndroidJUnit4.class)
public class JbOpenTimesLooksTest {

    private final Look look = new Look("opening");
    private int request;

    private interface Fill { void in(Activity room) throws Exception; }

    @Test
    public void openingHeavyDrawings() {
        look.step("opening-times", () -> {
            String before = DrawingLibrary.lastOpened(Look.app());
            List<String[]> made = new ArrayList<>();
            try {
                made.add(make("photos", this::photos));
                made.add(make("boards", this::boards));
                made.add(make("animation", this::animation));
                made.add(make("paint", this::paint));
                made.add(make("missing-picture", this::missingPicture));
                // each opened from closed, then left and opened again at once
                for (String[] d : made) {
                    long cold = open(d[1]);
                    long left = leave();
                    long again = open(d[1]);
                    look.shot("opened-" + d[0]);
                    leave();
                    look.info(d[0] + ": opened in " + cold + " ms, leaving froze the screen " + left
                            + " ms, opened again straight after in " + again + " ms");
                    Look.sleep(15_000);
                }
                // one heavy drawing straight to the next
                open(made.get(0)[1]);
                for (int i = 1; i <= made.size(); i++) {
                    String[] d = made.get(i % made.size());
                    leave();
                    look.info("switched to " + d[0] + " in " + open(d[1]) + " ms");
                }
                leave();
            } finally {
                Activity a = Look.resumed();
                if (a != null && a.getClass().getName().endsWith("JoyBrushActivity")) leave();
                Look.sleep(5000);
                for (String[] d : made) {
                    String why = DrawingLibrary.delete(Look.app(), d[1]);
                    if (why != null) look.info("TEST drawing '" + d[0] + "' left in the list: " + why);
                }
                if (before != null) DrawingLibrary.fileToOpen(Look.app(), DrawingLibrary.openIntent(Look.app(), before));
            }
        });
    }

    private String[] make(String kind, Fill fill) throws Exception {
        String file = DrawingLibrary.create(Look.app());
        if (file == null || !DrawingLibrary.rename(Look.app(), file, "TEST opening " + kind + " " + System.currentTimeMillis()))
            throw new AssertionError("no TEST drawing");
        open(file);
        fill.in(Look.resumed());
        Look.sleep(2000);
        leave();
        Look.sleep(20_000);
        File f = new File(DrawingLibrary.dir(Look.app()), file);
        look.info("made " + kind + ": " + (f.length() >> 10) + " KB");
        return new String[] {kind, file};
    }

    /** Asks for the drawing as the Library does; returns the ms until it is loaded. */
    private long open(String file) throws Exception {
        long began = SystemClock.uptimeMillis();
        Look.app().startActivity(DrawingLibrary.openIntent(Look.app(), file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        while (SystemClock.uptimeMillis() - began < 120_000) {
            Activity a = Look.resumed();
            if (a != null && a.getClass().getName().endsWith("JoyBrushActivity") && !a.isFinishing()
                    && file.equals(a.getIntent().getStringExtra(DrawingLibrary.EXTRA_DRAWING))
                    && Boolean.FALSE.equals(Look.get(a, "loadingDrawing"))) {
                long took = SystemClock.uptimeMillis() - began;
                Look.sleep(2500);
                return took;
            }
            Look.sleep(50);
        }
        throw new AssertionError("the drawing did not open in two minutes");
    }

    /** The screen's own Home: returns the longest the main thread did not answer in the two seconds after. */
    private long leave() {
        Activity a = Look.resumed();
        if (a == null) return 0;
        long longest = 0;
        long end = SystemClock.uptimeMillis() + 2000;
        Look.main(a::finish);
        while (SystemClock.uptimeMillis() < end) {
            long asked = SystemClock.uptimeMillis();
            Look.main(() -> { });
            longest = Math.max(longest, SystemClock.uptimeMillis() - asked);
            Look.sleep(20);
        }
        return longest;
    }

    private String tool(String name, JSONObject args) {
        AIChatState.liveWriteRequest = "test-opening-" + (++request);
        AIChatState.liveAsk = "do it";
        AIChatState.liveReplyBefore = "";
        AIChatState.liveWriteLabel = "Joybot";
        String r = AppActions.execute(Look.app(), null, name, args);
        Look.sleep(600);
        return r;
    }

    private static JSONObject lines(String key, List<String> lines) throws Exception {
        return new JSONObject().put(key, new JSONArray(lines));
    }

    private void draw(int strokes, long seed) throws Exception {
        Random random = new Random(seed);
        List<String> shapes = new ArrayList<>();
        for (int i = 0; i < strokes; i++) {
            shapes.add("line " + (5 + random.nextInt(90)) + "," + (10 + random.nextInt(80)) + " "
                    + (5 + random.nextInt(90)) + "," + (10 + random.nextInt(80)));
        }
        String r = tool("joybrush_draw", lines("shapes", shapes));
        look.info("draw: " + r.replace('\n', ' '));
        Look.sleep(1500);
    }

    private void photos(Activity room) throws Exception {
        for (int i = 0; i < 10; i++) {
            File f = new File(Look.app().getCacheDir(), "TEST_open_" + i + ".jpg");
            Bitmap b = Bitmap.createBitmap(4000, 3000, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.drawColor(Color.HSVToColor(new float[] {i * 36f, .6f, .7f}));
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            Random noise = new Random(i);
            for (int k = 0; k < 3000; k++) {
                p.setColor(Color.HSVToColor(new float[] {noise.nextFloat() * 360, .5f, 1}));
                c.drawCircle(noise.nextInt(4000), noise.nextInt(3000), 8 + noise.nextInt(40), p);
            }
            try (OutputStream o = new FileOutputStream(f)) {
                b.compress(Bitmap.CompressFormat.JPEG, 92, o);
            }
            b.recycle();
            Look.call(room, "importPictures", Collections.singletonList(Uri.fromFile(f)), 0, null);
            look.tap(look.wantPart("Done: let go of the selection", 60_000));
            Look.sleep(2000);
            f.delete();
        }
    }

    private void boards(Activity room) throws Exception {
        for (int i = 0; i < 8; i++) {
            look.info("board: " + tool("joybrush_frames", lines("lines", Collections.singletonList("new board B" + i))).replace('\n', ' '));
            draw(25, i);
        }
    }

    private void animation(Activity room) throws Exception {
        look.info("board: " + tool("joybrush_frames", lines("lines", Collections.singletonList("new board Film"))).replace('\n', ' '));
        draw(20, 40);
        for (int i = 0; i < 12; i++) {
            List<String> add = new ArrayList<>();
            for (int k = 0; k < 5; k++) add.add("add copy");
            look.info("frames: " + tool("joybrush_frames", lines("lines", add)).replace('\n', ' '));
            draw(4, 50 + i);
        }
    }

    private void paint(Activity room) throws Exception {
        for (String brush : new String[] {"media:wet:Round", "media:oil:Round"}) {
            look.info("brush: " + tool("joybrush_brush",
                    new JSONObject().put("brush", brush).put("size", 220)).replace('\n', ' '));
            draw(30, brush.hashCode());
            Look.sleep(8000);
        }
    }

    private void missingPicture(Activity room) throws Exception {
        Object boards = Look.get(room, "boardController");
        Class<?> rect = Class.forName("cc.joycreator.joybrush.core.doc.RectPx");
        Object where = rect.getConstructor(int.class, int.class, int.class, int.class).newInstance(100, 300, 1100, 1800);
        java.lang.reflect.Method make = boards.getClass().getDeclaredMethod("createDocumentBoard", rect, String.class, String.class);
        make.setAccessible(true);
        StringBuilder page = new StringBuilder("# TEST page\n\n");
        for (int i = 0; i < 12; i++) page.append("![gone ").append(i).append("](TEST-no-such-picture-").append(i).append(".png)\n\nWords after it.\n\n");
        Look.main(() -> {
            try {
                make.invoke(boards, where, "TEST-opening.md", page.toString());
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
        });
        Look.sleep(5000);
        draw(10, 99);
    }
}
