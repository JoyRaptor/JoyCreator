package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.opengl.GLSurfaceView;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.picture.SizedDrawing;

/**
 * Select by colour on a picture of 16 megapixels: the canvas is free while the tapped colour is looked for. Moving the page, another tap,
 * a loop, Undo and leaving meanwhile each do what they always do, and an answer that comes too late changes nothing.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushColourLookTest extends JoyBrushWalkHand {
    private static final int SIDE = 4096, FROM = 1700, TO = 2400;
    /** In the picture's pixels: on the sky, and on the rose square. */
    private static final float[] SKY = {1000, 2900}, SQUARE = {2050, 2050};

    /** A sky with a dark dot in every 8 x 8 pixels, and a rose square in its middle. */
    private static Bitmap picture() {
        Bitmap dot = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888);
        dot.eraseColor(0xFF5AA0F0);
        dot.setPixel(3, 4, 0xFF102040);
        Bitmap b = Bitmap.createBitmap(SIDE, SIDE, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint();
        p.setShader(new BitmapShader(dot, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT));
        c.drawRect(0, 0, SIDE, SIDE, p);
        p.setShader(null);
        p.setColor(ROSE);
        c.drawRect(FROM, FROM, TO, TO, p);
        return b;
    }

    private Object tool() throws Exception { return call(get(jb, "selection"), "getTool"); }

    private boolean looking() {
        try { return (Boolean) call(tool(), "getLookingAtColour"); } catch (Exception e) { throw new AssertionError(e); }
    }

    /** What is selected, in the picture's pixels: left, top, right, bottom; null for nothing. */
    private double[] selected() throws Exception {
        Object s = call(tool(), "getSelection");
        if (s == null || !s.getClass().getSimpleName().equals("Pixels")) return null;
        double[] r = {1e9, 1e9, -1e9, -1e9};
        for (Object p : (List<?>) call(s, "getLoop")) {
            double x = (Double) call(p, "getX"), y = (Double) call(p, "getY");
            r[0] = Math.min(r[0], x); r[1] = Math.min(r[1], y);
            r[2] = Math.max(r[2], x); r[3] = Math.max(r[3], y);
        }
        return r;
    }

    private void selects(double l, double t, double r, double b, String what) throws Exception {
        double[] is = selected(), want = {l, t, r, b};
        boolean ok = is != null;
        for (int i = 0; ok && i < 4; i++) ok = Math.abs(is[i] - want[i]) <= 12;
        check(ok, what + ": " + java.util.Arrays.toString(is));
    }

    /** Where that pixel of the picture is on the screen now, in shares of it. */
    private double[] now(float[] at) throws Exception {
        kotlin.Pair<?, ?> p = (kotlin.Pair<?, ?>) call(call(get(jb, "canvas"), "getView"), "docToScreen", at[0], at[1]);
        return new double[]{(Float) p.getFirst() / screenBox().width(), (Float) p.getSecond() / screenBox().height()};
    }

    private void tap(float[] at) throws Exception {
        double[] p = now(at);
        path(1, 20, p[0], p[1], p[0], p[1]);
    }

    /** A tap whose answer is still awaited when this returns. */
    private void tapAndLooks(float[] at) throws Exception {
        tap(at);
        check(until(3_000, this::looking), "the tap is being answered");
    }

    private void answered() { check(until(120_000, () -> !looking()), "the answer comes"); Emu.sleep(500); }

    private void nothingSelected() {
        if (seen("Done: let go of the selection") != null) letGo();
    }

    /** Two fingers side by side, moved together by that much of the screen. */
    private void twoFingers(double dx, double dy) {
        double w = screenBox().width(), h = screenBox().height();
        long t = SystemClock.uptimeMillis();
        for (int i = -1; i <= 13; i++) {
            int action = i == -1 ? MotionEvent.ACTION_DOWN : i == 0 ? MotionEvent.ACTION_POINTER_DOWN | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT
                : i <= 11 ? MotionEvent.ACTION_MOVE : i == 12 ? MotionEvent.ACTION_POINTER_UP | 1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT : MotionEvent.ACTION_UP;
            int n = i == -1 || i == 13 ? 1 : 2;
            double k = Math.max(0, Math.min(11, i)) / 11.0;
            MotionEvent.PointerProperties[] who = new MotionEvent.PointerProperties[n];
            MotionEvent.PointerCoords[] at = new MotionEvent.PointerCoords[n];
            for (int f = 0; f < n; f++) {
                who[f] = new MotionEvent.PointerProperties();
                who[f].id = f;
                who[f].toolType = MotionEvent.TOOL_TYPE_FINGER;
                at[f] = new MotionEvent.PointerCoords();
                at[f].x = (float) ((.35 + .3 * f + dx * k) * w);
                at[f].y = (float) ((.5 + dy * k) * h);
                at[f].pressure = 1;
                at[f].size = 1;
            }
            MotionEvent e = MotionEvent.obtain(t, SystemClock.uptimeMillis(), action, n, who, at, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
            Emu.ins().getUiAutomation().injectInputEvent(e, true);
            e.recycle();
            Emu.sleep(20);
        }
    }

    /** The longest anything asked of the drawing thread had to wait, in ms, while that goes on. */
    private long held(java.util.function.BooleanSupplier on) throws Exception {
        GLSurfaceView canvas = (GLSurfaceView) get(jb, "canvas");
        AtomicLong longest = new AtomicLong(), waiting = new AtomicLong();
        while (on.getAsBoolean() || waiting.get() > 0) {
            if (waiting.get() == 0) {
                long asked = SystemClock.uptimeMillis();
                waiting.incrementAndGet();
                canvas.queueEvent(() -> {
                    longest.accumulateAndGet(SystemClock.uptimeMillis() - asked, Math::max);
                    waiting.decrementAndGet();
                });
            }
            Emu.sleep(3);
        }
        return longest.get();
    }

    /** The picture opened in JoyBrush, with "A tap selects by colour" on and Select in the hand. */
    private android.content.Intent begin(String dir) throws Exception {
        out = Emu.dir(dir);
        Bitmap b = picture();
        android.content.Intent go = SizedDrawing.INSTANCE.fromPicture(app, b, "Colour look", "Photo");
        b.recycle();
        jb = open(JoyBrushActivity.class, go);
        Emu.sleep(8000);
        still();
        step("the picture's layer in the hand", () -> {
            Object was = call(get(jb, "canvas"), "getActiveLayerId");
            press("Select — ");
            press("Select — ");
            press("A tap selects by colour: off");   // (the test before may have left it on)
            back();
            Emu.sleep(1500);
            tap(SKY);
            check(until(15_000, () -> seen("Done: let go of the selection") != null), "a tap picks the picture up");
            letGo();
            check(!was.equals(call(get(jb, "canvas"), "getActiveLayerId")), "its layer is in the hand now");
        });
        step("a tap selects by colour", () -> {
            press("Select — ");
            if (seen("A tap selects by colour: on") == null) press("Select — ");
            press("A tap selects by colour: on");
            back();
            Emu.sleep(1500);
            check((Boolean) call(tool(), "getTapPicksColour"), "a tap selects by colour");
            shot("1-ready");
        });
        return go;
    }

    /** Water that dries tells the history once by itself; that must not cost the person their tap. */
    @Test
    public void aTapIsAnsweredWhileAWashDries() throws Exception {
        begin("jb-colour-look-wet");
        step("a wash, and a tap at once, six times", () -> {
            brush();
            press("Brush — ");
            press("Watercolour brushes");
            press("Round.");
            if (seen("Hold for its settings.") != null) back();
            Emu.sleep(1500);
            shot("2-round");
            int landed = 0;
            for (int i = 0; i < 6; i++) {
                brush();
                drag(.3, .44 + .01 * i, .7, .44 + .01 * i);
                if (i == 0) shot("3-wash");
                press("Select — ");
                tap(SKY);
                until(3_000, this::looking);
                answered();
                if (selected() != null) landed++;
                log.append("tap ").append(i + 1).append(": ").append(java.util.Arrays.toString(selected())).append('\n');
                if (i == 0) shot("4-answered");
                nothingSelected();
            }
            check(landed == 6, "every tap is answered while the washes dry: " + landed + " of 6");
        });
        end();
    }

    /** That colour asked for there, as a tap asks for it; [0] is set to the outline's box, or to an empty one for none. */
    private double[][] ask(float[] at) throws Exception {
        double[][] box = {null};
        Object canvas = get(jb, "canvas");
        kotlin.jvm.functions.Function2<Object, Object, kotlin.Unit> done = (loop, why) -> {
            double[] r = loop == null ? new double[0] : new double[]{1e9, 1e9, -1e9, -1e9};
            if (loop != null) for (Object p : (List<?>) loop) try {
                double x = (Double) call(p, "getX"), y = (Double) call(p, "getY");
                r[0] = Math.min(r[0], x); r[1] = Math.min(r[1], y); r[2] = Math.max(r[2], x); r[3] = Math.max(r[3], y);
            } catch (Exception e) { throw new AssertionError(e); }
            box[0] = r;
            return kotlin.Unit.INSTANCE;
        };
        Emu.ins().runOnMainSync(() -> {
            try { call(canvas, "paintLike", at[0], at[1], .1f, done); } catch (Exception e) { throw new AssertionError(e); }
        });
        return box;
    }

    /** One stroke at that height, and how long the drawing thread was held at most while it was drawn. */
    private long stroke(double y) throws Exception {
        AtomicLong on = new AtomicLong(1);
        Thread pen = new Thread(() -> { try { path(20, 0, .3, y, .7, y); } finally { on.set(0); } });
        pen.start();
        long most = held(() -> on.get() > 0);
        pen.join();
        return most;
    }

    /** A brush of that kind in the hand; null is the one that was there. */
    private void takes(String medium) throws Exception {
        brush();
        if (medium == null) return;
        Object[] found = {null};
        for (Object b : (Iterable<?>) get(jb, "brushes")) {
            Object m = call(b, "getMedia");
            if (found[0] == null && m != null && medium.equals(call(m, "getMedium"))) found[0] = b;
        }
        check(found[0] != null, "there is a brush for " + medium);
        log.append(medium).append(": ").append(call(found[0], "getName")).append('\n');
        Emu.ins().runOnMainSync(() -> { try { call(jb, "chooseDrawerBrush", found[0], false); } catch (Exception e) { throw new AssertionError(e); } });
        Emu.sleep(3000);
    }

    /** The pen is not kept waiting by a look, and no look sees half of a stroke: all of the picture it answers for is of one moment. */
    @Test
    public void aStrokeMeanwhileOrJustBefore() throws Exception {
        begin("jb-colour-look-stroke");
        broad();
        makesLines(false);
        colour(LEAF);
        String[] kinds = {null, "dry", "paste", "wet", "wet"};
        for (int i = 0; i < kinds.length; i++) {
            String kind = kinds[i], name = kind == null ? "paint" : i == 4 ? "wet, in the layer" : kind;
            double y = .4 + .035 * i;
            int i0 = i;
            boolean sheet = i != 4;
            step(name, () -> {
                takes(kind);
                if (!sheet) Emu.ins().runOnMainSync(() -> { try { call(get(jb, "canvas"), "setWetSheet", false); } catch (Exception e) { throw new AssertionError(e); } });
                long plain = stroke(y);
                still();
                Emu.sleep(5000);
                double[][] before = ask(SKY);
                check(until(120_000, () -> before[0] != null), name + ": the sky is found in peace");
                float[] there = doc(.5, y + .015);
                double[][] during = ask(SKY);
                long most = stroke(y + .015);
                double[][] after = ask(there);
                check(until(120_000, () -> during[0] != null && after[0] != null), name + ": both looks are answered");
                still();
                Emu.sleep(5000);
                double[][] peace = ask(there);
                check(until(120_000, () -> peace[0] != null), name + ": and one more in peace");
                log.append(name).append(": held ").append(plain).append(" ms by a stroke alone, ").append(most).append(" ms by one while it looks; during ")
                    .append(java.util.Arrays.toString(during[0])).append(", just after ").append(java.util.Arrays.toString(after[0]))
                    .append(", in peace ").append(java.util.Arrays.toString(peace[0])).append('\n');
                check(most <= Math.max(plain + 100, 300), name + ": the pen does not wait for the look");
                check(during[0].length == 0 || java.util.Arrays.equals(during[0], before[0]), name + ": the look the stroke came into is thrown away, or was done before it");
                check(after[0].length == 4, name + ": a tap on the stroke just after it is answered");
                // (a wash goes on changing until it is dry)
                if (i0 < 3) check(java.util.Arrays.equals(after[0], peace[0]), name + ": with all of the stroke, as when asked in peace");
                if (i0 == 0) check(after[0].length == 4 && after[0][2] - after[0][0] > 1000, name + ": from end to end");
                shot("s" + (i0 + 1));
            });
        }
        end();
    }
    @Test
    public void theCanvasIsFreeWhileItLooks() throws Exception {
        android.content.Intent go = begin("jb-colour-look");

        step("the sky", () -> {
            GLSurfaceView canvas = (GLSurfaceView) get(jb, "canvas");
            long end = SystemClock.uptimeMillis() + 3000;
            long idle = held(() -> { canvas.requestRender(); return SystemClock.uptimeMillis() < end; });
            tapAndLooks(SKY);
            long from = SystemClock.uptimeMillis();
            boolean[] said = {false};
            long most = held(() -> {
                if (!said[0] && SystemClock.uptimeMillis() - from > 600 && seen("Select — looking for that colour") != null) {
                    said[0] = true;
                    try { shot("2-looking"); } catch (Exception e) { throw new AssertionError(e); }
                }
                return looking() && SystemClock.uptimeMillis() - from < 120_000;
            });
            long took = SystemClock.uptimeMillis() - from;
            log.append("the look took ").append(took).append(" ms; the drawing thread was held for at most ").append(most)
                .append(" ms, while only drawing the page for ").append(idle).append(" ms\n");
            check(!looking(), "the answer comes");
            // the old way held it for 1400 to 1900 ms on this machine
            check(most <= 300, "the drawing thread is held for a tile or so at a time, not for the look");
            check(said[0] || took < 900, "the Select button says that it is looking");
            check(seen("Select — looking for that colour") == null, "and no longer, once it is answered");
            shot("3-sky");
            selects(0, 0, SIDE, SIDE, "the whole sky is selected");
        });
        step("another tap meanwhile", () -> {
            nothingSelected();
            tapAndLooks(SKY);
            tap(SQUARE);
            answered();
            Emu.sleep(4000);
            shot("4-square");
            selects(FROM, FROM, TO, TO, "the square tapped last is selected, and only it");
        });
        step("the page moved meanwhile", () -> {
            nothingSelected();
            double[] was = now(SQUARE);
            tapAndLooks(SKY);
            twoFingers(.15, .1);
            double[] is = now(SQUARE);
            check(Math.hypot(is[0] - was[0], is[1] - was[1]) > .05, "two fingers move the page while it looks");
            answered();
            shot("5-moved");
            selects(0, 0, SIDE, SIDE, "the sky is selected where it lies");
            nothingSelected();
            twoFingers(-.15, -.1);
        });
        step("a loop drawn meanwhile", () -> {
            nothingSelected();
            double[] l = now(new float[]{FROM - 200, FROM - 200}), r = now(new float[]{TO + 200, TO + 200});
            tapAndLooks(SKY);
            path(12, 0, l[0], l[1], r[0], l[1], r[0], r[1], l[0], r[1], l[0], l[1] + .004);
            answered();
            Emu.sleep(3000);
            shot("6-loop");
            selects(FROM - 200, FROM - 200, TO + 200, TO + 200, "what the loop went round is selected");
        });
        step("Undo meanwhile", () -> {
            nothingSelected();
            broad();
            makesLines(false);
            colour(LEAF);
            band(.3, .6, .7, .6);
            page("7-painted");
            is(at("7-painted", .5, .6)[0], LEAF, 8, "a band is painted");
            press("Select — ");
            tapAndLooks(SKY);
            undo();
            answered();
            page("8-undone");
            check(apart(at("8-undone", .5, .6)[0], LEAF) > 40, "Undo took the band away");
            check(selected() == null, "and the answer about the page before it is thrown away");
        });
        step("left meanwhile", () -> {
            tapAndLooks(SKY);
            jb.finish();
            check(until(60_000, jb::isDestroyed), "JoyBrush can be left while it looks");
            jb = open(JoyBrushActivity.class, go);
            Emu.sleep(8000);
            still();
            shot("9-again");
            press("Select — ");
            tap(SQUARE);
            until(3_000, this::looking);
            answered();
            selects(FROM, FROM, TO, TO, "opened again, a tap is answered as before");
        });
        end();
    }
}
