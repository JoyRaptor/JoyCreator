package cc.joycreator.avatar.emu;

import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import com.fadcam.ui.lobby.arrival.JoybotOpen;

import org.junit.Before;

import java.io.File;

import cc.joycreator.joybrush.android.JoyBrushActivity;
import cc.joycreator.joybrush.android.library.DrawingLibrary;

/** One person's finger in JoyBrush: its own buttons, found by what they say, on a new drawing of the test's own. */
abstract class JoyBrushHands extends ImpatientChecks {
    JoyBrushActivity jb;
    String drawing;

    @Before
    public void onlyWhereNobodyDraws() {
        assumeTrue("SKIPPED: it draws and changes JoyBrush's settings, so it runs on the emulator only", emulator());
    }

    /** JoyBrush on a new drawing. */
    void newDrawing(String dir) throws Exception {
        out = Emu.dir(dir);
        drawing = DrawingLibrary.create(app);
        openIt();
    }

    void openIt() {
        jb = open(JoyBrushActivity.class, DrawingLibrary.openIntent(app, drawing));
        Emu.sleep(5000);
    }

    /** Back until the drawing's screen is gone, then the same drawing again: a new screen, which knows only what was kept. */
    void leaveAndReopen() throws Exception {
        JoyBrushActivity was = jb;
        for (int i = 0; i < 4 && !was.isFinishing(); i++) { back(); Emu.sleep(1500); }
        check(until(60_000, was::isDestroyed), "Back leaves JoyBrush and its screen is gone");
        openIt();
        check(jb != was, "JoyBrush is opened again");
    }

    // ── what a person sees ──

    /** The button, row or words on the screen in front that begin so; "=Hide" for those words exactly; or null. */
    View seen(String words) { return seen(v -> says(v, words)); }

    View seen(java.util.function.Predicate<View> p) {
        View[] hit = {null};
        Activity a = Emu.resumed();
        if (a != null) Emu.ins().runOnMainSync(() -> hit[0] = last(a.getWindow().getDecorView(), v -> v.isShown() && v.getHeight() > 0 && p.test(v)));
        return hit[0];
    }

    private static boolean says(View v, String words) {
        return says(v.getContentDescription(), words) || v instanceof TextView && says(((TextView) v).getText(), words);
    }

    private static boolean says(CharSequence s, String words) {
        return s != null && (words.startsWith("=") ? s.toString().trim().equals(words.substring(1)) : s.toString().trim().startsWith(words));
    }

    /** The topmost one: a panel is added after what it covers. */
    private static View last(View v, java.util.function.Predicate<View> p) {
        if (v instanceof ViewGroup) for (int i = ((ViewGroup) v).getChildCount() - 1; i >= 0; i--) {
            View hit = last(((ViewGroup) v).getChildAt(i), p);
            if (hit != null) return hit;
        }
        return p.test(v) ? v : null;
    }

    // ── what a finger does ──

    void press(String words) { press(words, x -> says(x, words)); }

    void press(String what, java.util.function.Predicate<View> p) {
        View[] v = {null};
        if (!until(15_000, () -> (v[0] = seen(p)) != null)) throw new AssertionError("nothing on screen says \"" + what + "\"");
        View it = v[0];
        Emu.ins().runOnMainSync(() -> it.requestRectangleOnScreen(new Rect(0, 0, it.getWidth(), it.getHeight()), true));
        Emu.sleep(500);
        Emu.tap(it);
        Emu.sleep(1500);
    }

    void hold(String words) {
        View[] v = {null};
        if (!until(15_000, () -> (v[0] = seen(words)) != null)) throw new AssertionError("nothing on screen says \"" + words + "\"");
        Emu.untilTouchable(v[0], 15_000);
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v[0].getLocationOnScreen(at));
        float x = at[0] + v[0].getWidth() / 2f, y = at[1] + v[0].getHeight() / 2f;
        long t = SystemClock.uptimeMillis();
        finger(t, t, MotionEvent.ACTION_DOWN, x, y);
        Emu.sleep(1200);
        finger(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y);
        Emu.sleep(1500);
    }

    /** A slow finger from one place of the screen to another, in shares of it. */
    void drag(double x0, double y0, double x1, double y1) {
        Rect s = screenBox();
        long t = SystemClock.uptimeMillis();
        int n = 40;
        for (int i = 0; i <= n; i++) {
            float x = (float) ((x0 + (x1 - x0) * i / n) * s.width()), y = (float) ((y0 + (y1 - y0) * i / n) * s.height());
            finger(t, SystemClock.uptimeMillis(), i == 0 ? MotionEvent.ACTION_DOWN : MotionEvent.ACTION_MOVE, x, y);
            Emu.sleep(20);
        }
        finger(t, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, (float) (x1 * s.width()), (float) (y1 * s.height()));
        Emu.sleep(4000);
    }

    private static void finger(long down, long now, int action, float x, float y) {
        MotionEvent e = MotionEvent.obtain(down, now, action, x, y, 0);
        e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        Emu.ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    Rect screenBox() {
        Rect r = new Rect();
        Emu.ins().runOnMainSync(() -> {
            View d = jb.getWindow().getDecorView();
            r.set(0, 0, d.getWidth(), d.getHeight());
        });
        return r;
    }

    /** One finger on Joybot's button, then on a tile of the menu in his chat. */
    void joybot(String tile) {
        press("Joybot's button", v -> JoybotOpen.BUTTON_TAG.equals(v.getTag()));
        Emu.sleep(3000);
        press(tile + ": ");
    }

    // ── the page ──

    /** How light the screen is round a place of it (0 to 255), in shares of the screen. */
    static double light(Bitmap b, double x, double y) {
        int cx = (int) (x * b.getWidth()), cy = (int) (y * b.getHeight()), n = 0;
        double sum = 0;
        for (int dy = -8; dy <= 8; dy += 2) for (int dx = -8; dx <= 8; dx += 2, n++) {
            int c = b.getPixel(cx + dx, cy + dy);
            sum += .3 * (c >> 16 & 255) + .59 * (c >> 8 & 255) + .11 * (c & 255);
        }
        return sum / n;
    }

    /** Waits until the page looks as asked: a cloud phone with no graphics chip can take half a minute over a full page of paint. */
    boolean untilPage(long ms, java.util.function.Predicate<Bitmap> p) {
        long end = SystemClock.uptimeMillis() + ms;
        while (true) {
            if (p.test(Emu.screen().copy(Bitmap.Config.ARGB_8888, false))) return true;
            if (SystemClock.uptimeMillis() > end) return false;
            Emu.sleep(1000);
        }
    }

    Bitmap look(String name) throws Exception {
        Bitmap b = Emu.screen().copy(Bitmap.Config.ARGB_8888, false);
        Emu.save(b, new File(out, name + ".png"));
        return b;
    }

    void end() {
        JoyBrushActivity a = jb;
        if (a != null) Emu.ins().runOnMainSync(a::finish);
        org.junit.Assert.assertEquals("in JoyBrush:\n" + log, 0, fails);
    }
}