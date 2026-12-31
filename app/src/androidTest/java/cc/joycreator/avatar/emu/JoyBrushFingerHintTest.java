package cc.joycreator.avatar.emu;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.dialogkit.JoyBanner;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * JB-fingerhint: where a pen has been used, a finger's stroke draws nothing. That the pen draws is said once ever, in one plain line with
 * no button; "The selection has no area" was all a person saw. Letting a finger draw stays a setting, in Fingers and pen.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushFingerHintTest extends JoyBrushHands {
    private static final String TOLD = "The pen draws. One finger selects, two move the page.", MISLEADS = "The selection has no area";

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
    public void aFingersStrokeIsAnsweredPlainlyOnce() throws Exception {
        newDrawing("jb-finger-hint");
        step("a pen draws", () -> penHasDrawn("1-pen"));
        step("the first stroke of a finger, a straight one", () -> { straight(.45); told(true, "2-first"); });
        step("the second", () -> { straight(.55); told(false, "3-second"); });
        step("a round one", () -> { round(); told(false, "4-round"); });
        step("closed and opened again", () -> { leaveAndReopen(); straight(.5); told(false, "5-reopened"); });
        step("the settings go back", this::drawAsItCame);
        end();
    }

    @Test
    public void lettingAFingerDrawIsASetting() throws Exception {
        newDrawing("jb-finger-setting");
        step("a pen draws", () -> penHasDrawn("1-pen"));
        step("a round stroke of a finger, the first", () -> {
            Bitmap was = look("2-before");
            round();
            told(true, "3-round");
            int n = marks(was, look("4-after"));
            check(n < 20, "it laid no paint (" + n + " places changed)");
        });
        step("Joybot, Fingers and pen, Kids", () -> {
            joybot("Fingers and pen");
            shot("5-fingers-and-pen");
            press("Kids");
            check(until(15_000, () -> seen("Kids: hold to leave") != null), "Kids is on");
            Emu.sleep(8000);                                                                // (its own words go)
        });
        step("a finger draws", () -> {
            Bitmap was = look("6-before");
            straight(.45);
            told(false, "7-drawing");
            int n = marks(was, look("8-drawn"));
            check(n > 60, "there is paint where the finger went (" + n + " places changed)");
        });
        step("the settings go back", this::drawAsItCame);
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

    /**
     * What is said in the eight seconds after a finger's stroke: the plain line or not, never a button, never the misleading words. A
     * picture of the first of them, or of the screen soon after the stroke. Then the words are let go.
     */
    private void told(boolean plainly, String shot) throws Exception {
        boolean line = false, button = false, misleads = false, pictured = false;
        long from = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() < from + 8000) {
            line |= seen("=" + TOLD) != null;
            button |= line && seen(v -> v instanceof android.widget.TextView && v.isClickable() && isIn(v, JoyBanner.showing())) != null;
            misleads |= seen(MISLEADS) != null;
            if (!pictured && (line || button || misleads || SystemClock.uptimeMillis() > from + 2000)) {
                Emu.sleep(600);                                                             // (it slides in)
                shot(shot);
                pictured = true;
            }
            Emu.sleep(150);
        }
        Object sel = get(jb, "selection");
        log.append(shot).append(": the last thing Select said: ").append(sel == null ? null : get(sel, "lastNote")).append('\n');
        check(line == plainly, (plainly ? "it says \"" : "it does not say \"") + TOLD + "\"");
        check(!button, "it offers no button");
        check(!misleads, "it does not say \"" + MISLEADS + "\"");
        until(10_000, () -> seen(TOLD) == null && seen(MISLEADS) == null);
    }

    private static boolean isIn(View v, View whole) {
        for (Object p = v; p instanceof View; p = ((View) p).getParent()) if (p == whole) return whole != null;
        return false;
    }

    /** How many places of the middle of the page, where the finger went, are not as they were. */
    private static int marks(Bitmap a, Bitmap b) {
        int n = 0;
        for (int y = (int) (b.getHeight() * .4); y < b.getHeight() * .6; y += 2) for (int x = (int) (b.getWidth() * .3); x < b.getWidth() * .7; x += 2)
            if (JoyBrushDaily.apart(a.getPixel(x, y), b.getPixel(x, y)) > 24) n++;
        return n;
    }
}
