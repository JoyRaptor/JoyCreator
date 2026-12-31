package cc.joycreator.avatar.emu;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * JB-fingerhint: where a pen has been used, a finger's stroke draws nothing. A person is told so the first three times, in plain words,
 * with the way to draw with a finger beside them; "The selection has no area" was all they saw.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushFingerHintTest extends JoyBrushHands {
    private static final String TOLD = "The pen draws. One finger selects, two move the page.", WAY = "Let a finger draw",
        BACK = "One finger draws now. To change it back, tap Joybot, then Fingers and pen.", MISLEADS = "The selection has no area";

    private boolean penBefore;

    private SharedPreferences pen() { return app.getSharedPreferences("joybrush.canvas", 0); }

    @Before
    public void nobodyWasToldYet() {
        penBefore = pen().getBoolean("penSeen", false);
        app.getSharedPreferences("joybrush_chrome", 0).edit().remove("finger_draw_told").commit();
    }

    @After
    public void thePenIsForgotten() { if (!penBefore) pen().edit().putBoolean("penSeen", false).commit(); }

    @Test
    public void aFingersStrokeIsAnsweredPlainlyThreeTimes() throws Exception {
        newDrawing("jb-finger-hint");
        step("a pen draws", () -> penHasDrawn("1-pen"));
        step("the first stroke of a finger, a straight one", () -> { straight(.45); told(true, "2-first"); });
        step("the second, a round one", () -> { round(); told(true, "3-second"); });
        step("closed and opened again: the third", () -> { leaveAndReopen(); straight(.5); told(true, "4-third"); });
        step("the fourth", () -> { straight(.55); told(false, "5-fourth"); });
        step("the fifth, a round one", () -> { round(); told(false, "6-fifth"); });
        step("the settings go back", this::drawAsItCame);
        end();
    }

    @Test
    public void itsButtonLetsAFingerDraw() throws Exception {
        newDrawing("jb-finger-way");
        step("a pen draws", () -> penHasDrawn("1-pen"));
        step("a finger's stroke, and the way it offers", () -> {
            Bitmap was = look("2-before");
            round();
            check(watch("3-offered", true)[1], "\"" + WAY + "\" is offered and pressed");
            check(until(8_000, () -> seen("=" + BACK) != null), "it says \"" + BACK + "\"");
            Emu.sleep(600);
            shot("4-pressed");
            check(until(15_000, () -> seen(BACK) == null), "the words go");
            Bitmap now = look("5-after");
            check(marks(was, now) < 20, "that stroke itself laid no paint (" + marks(was, now) + " places changed)");
        });
        step("a finger draws", () -> {
            Bitmap was = look("6-before");
            straight(.45);
            told(false, "7-drawing");
            Bitmap now = look("8-drawn");
            check(marks(was, now) > 60, "there is paint where the finger went (" + marks(was, now) + " places changed)");
        });
        step("the setting put back by hand: it has been told", () -> {
            drawAsItCame();
            straight(.55);
            told(false, "9-put-back");
        });
        end();
    }

    // ── hands ──

    /** Fingers as they come, and one pen stroke near the top: from here on a finger selects. */
    private void penHasDrawn(String shot) throws Exception {
        drawAsItCame();
        View canvas = (View) get(jb, "canvas");
        long t = SystemClock.uptimeMillis();
        float w = canvas.getWidth(), y = canvas.getHeight() * .3f;
        penAt(canvas, t, MotionEvent.ACTION_DOWN, w * .3f, y);
        for (int i = 1; i <= 30; i++) { Emu.sleep(12); penAt(canvas, t, MotionEvent.ACTION_MOVE, w * (.3f + .4f * i / 30), y + i); }
        penAt(canvas, t, MotionEvent.ACTION_UP, w * .7f, y + 30);
        Emu.sleep(5000);
        shot(shot);
        check(Boolean.TRUE.equals(call(canvas, "getPenHasBeenSeen")) && Boolean.FALSE.equals(call(canvas, "getFingersDraw")), "the pen draws and fingers do not");
    }

    /** Handed to the canvas itself, as JoyBrush's own replay does: a test's pen does not get through the phone's input on every device. */
    private static void penAt(View canvas, long down, int action, float x, float y) {
        MotionEvent.PointerProperties[] p = {new MotionEvent.PointerProperties()};
        p[0].id = 0;
        p[0].toolType = MotionEvent.TOOL_TYPE_STYLUS;
        MotionEvent.PointerCoords[] c = {new MotionEvent.PointerCoords()};
        c[0].x = x;
        c[0].y = y;
        c[0].pressure = .8f;
        c[0].size = .01f;
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, p, c, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_STYLUS | InputDevice.SOURCE_TOUCHSCREEN, 0);
        Emu.ins().runOnMainSync(() -> canvas.dispatchTouchEvent(e));
        e.recycle();
    }

    /** The Draw mode as JoyBrush ships it, in use. */
    private void drawAsItCame() throws Exception {
        Object modes = call(get(jb, "fingerModes$delegate"), "getValue");
        ui(() -> {
            Object draw = call(call(modes, "getModes"), "reset", "draw", call(modes, "stamp"));
            return call(modes, "set", call(draw, "switchTo", "draw", call(modes, "stamp")));
        });
        Emu.sleep(1500);
    }

    /** One finger straight across the page, on whole pixels, as a ruler would. */
    private void straight(double y) {
        Rect s = screenBox();
        int at = (int) (s.height() * y);
        Emu.drag((int) (s.width() * .3), at, (int) (s.width() * .7), at, 600, 0);
    }

    /** One finger round a circle on empty paper. */
    private void round() {
        Rect s = screenBox();
        long t = SystemClock.uptimeMillis();
        float cx = s.width() * .5f, cy = s.height() * .5f, r = s.width() * .15f;
        for (int i = 0; i <= 40; i++) {
            float x = cx + r * (float) Math.cos(i * Math.PI / 20), y = cy + r * (float) Math.sin(i * Math.PI / 20);
            Emu.touch(t, SystemClock.uptimeMillis(), i == 0 ? MotionEvent.ACTION_DOWN : i == 40 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE, x, y);
            Emu.sleep(15);
        }
    }

    /** After a finger's stroke: the plain words with their button, or neither; the misleading words never. */
    private void told(boolean plainly, String shot) throws Exception {
        boolean[] s = watch(shot, false);
        check(s[0] == plainly, (plainly ? "it says \"" : "it does not say \"") + TOLD + "\"");
        check(s[1] == plainly, (plainly ? "with the button \"" : "nor offers \"") + WAY + "\"");
        check(!s[2], "it does not say \"" + MISLEADS + "\"");
    }

    /**
     * What is said in the eight seconds after a stroke: {the plain words, their button, the misleading words}. A picture of the first
     * of them, or of the screen soon after the stroke; with {@code take} the button is pressed as soon as it is there. Then the words are let go.
     */
    private boolean[] watch(String shot, boolean take) throws Exception {
        boolean[] s = new boolean[3];
        boolean pictured = false;
        long from = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() < from + 8000) {
            s[0] |= seen("=" + TOLD) != null;
            View way = seen("=" + WAY);
            s[1] |= way != null;
            s[2] |= seen(MISLEADS) != null;
            if (!pictured && (s[0] || s[1] || s[2] || SystemClock.uptimeMillis() > from + 2000)) {
                Emu.sleep(600);                                                             // (it slides in)
                shot(shot);
                pictured = true;
            }
            if (take && way != null) { Emu.tap(way); return s; }
            Emu.sleep(150);
        }
        Object sel = get(jb, "selection");
        log.append(shot).append(": the last thing Select said: ").append(sel == null ? null : get(sel, "lastNote")).append('\n');
        until(10_000, () -> seen(TOLD) == null && seen(MISLEADS) == null);
        return s;
    }

    /** How many places of the middle of the page, where the finger went, are not as they were. */
    private static int marks(Bitmap a, Bitmap b) {
        int n = 0;
        for (int y = (int) (b.getHeight() * .4); y < b.getHeight() * .6; y += 2) for (int x = (int) (b.getWidth() * .3); x < b.getWidth() * .7; x += 2)
            if (JoyBrushDaily.apart(a.getPixel(x, y), b.getPixel(x, y)) > 24) n++;
        return n;
    }
}
