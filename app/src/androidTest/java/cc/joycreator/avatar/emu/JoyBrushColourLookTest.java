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
    private static Bitmap picture(boolean grain) {
        int n = grain ? 256 : 8;
        Bitmap dot = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        dot.eraseColor(0xFF5AA0F0);
        if (!grain) dot.setPixel(3, 4, 0xFF102040);
        java.util.Random rnd = new java.util.Random(7);   // grain all over: three pixels in ten are dark, none of them where it is tapped
        if (grain) for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            if (rnd.nextInt(10) < 3 && Math.hypot(x - 1000 % n, y - 2900 % n) > 3) dot.setPixel(x, y, 0xFF102040);
        }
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
    private android.content.Intent begin(String dir, boolean grain) throws Exception {
        out = Emu.dir(dir);
        Bitmap b = picture(grain);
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

    /** The old way and the new one on the same picture, one after the other: how long in all, and how long the drawing thread is held. */
    @Test
    public void oldAndNewTimed() throws Exception {
        timed("jb-colour-time", false);
    }

    @Test
    public void oldAndNewTimedOnGrain() throws Exception {
        timed("jb-colour-time-grain", true);
    }

    private void timed(String dir, boolean grain) throws Exception {
        begin(dir, grain);
        step("timed", () -> {
            Object canvas = get(jb, "canvas");
            for (int i = 0; i < 24; i++) {
                float[] at = i / 3 % 2 == 0 ? SKY : SQUARE;
                String way = new String[]{"paintLikeOld", "paintLikeFull", "paintLike"}[i % 3];
                boolean[] came = {false};
                int[] points = {-1};
                long[] end = {0};
                long from = SystemClock.uptimeMillis();
                kotlin.jvm.functions.Function2<Object, Object, kotlin.Unit> done = (loop, why) -> {
                    points[0] = loop == null ? -1 : ((List<?>) loop).size();
                    end[0] = SystemClock.uptimeMillis();
                    came[0] = true;
                    return kotlin.Unit.INSTANCE;
                };
                Emu.ins().runOnMainSync(() -> {
                    try { call(canvas, way, at[0], at[1], .1f, done); } catch (Exception e) { throw new AssertionError(e); }
                });
                long most = held(() -> !came[0] && SystemClock.uptimeMillis() - from < 180_000);
                log.append(way).append(at == SKY ? " sky: " : " square: ").append(end[0] - from).append(" ms in all, the drawing thread held at most ")
                    .append(most).append(" ms, an outline of ").append(points[0]).append(" points\n");
                check(points[0] > 2, way + " answers");
                Emu.sleep(3000);
            }
        });
        end();
    }
}