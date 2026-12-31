package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the painting walks share: broad bands of paint by finger, a colour from the picker, the eraser, a layer dragged in the column.
 * A place is given in shares of the screen as the page lay when it was first asked for, and stays that place of the drawing.
 */
abstract class JoyBrushWalkHand extends JoyBrushExports {
    /** Colours the full picker has as circles of its own. */
    static final int ROSE = 0xFFE53935, SUN = 0xFFFDD835, SEA = 0xFF1E88E5, LEAF = 0xFF00BFA5, PAPER = 0xFFFFFFFF;
    /** The brush's width, in the drawing's pixels; the eraser keeps its own 40. */
    static final int BROAD = 60;

    private final Map<String, float[]> spots = new HashMap<>();

    // ── tools ──

    private void take(String button, String slot) throws Exception {
        boolean other = Boolean.TRUE.equals(get(jb, "selectInHand")) || Boolean.TRUE.equals(get(jb, "fillInHand"));
        if (other || !slot.equals(String.valueOf(call(get(jb, "tools"), "getActive")))) press(button + " — ");
    }

    void brush() throws Exception { take("Brush", "BRUSH"); }

    void eraser() throws Exception { take("Eraser", "ERASER"); }

    /** The brush made broad on its Size slider. */
    void broad() throws Exception {
        brush();
        press("Size — ");
        slide("=Size", Math.log(BROAD / .5) / Math.log(4096 / .5));
        double is = ((Number) call(call(get(jb, "tools"), "getCurrent"), "getSizePx")).doubleValue();
        check(Math.abs(is - BROAD) < 8, String.format(Locale.ROOT, "the Size slider makes the brush broad (%.0f)", is));
        back();
        Emu.sleep(1500);
    }

    /** Joybot's Brush tile: whether the brush in the hand leaves lines or paint. */
    void makesLines(boolean lines) throws Exception {
        brush();
        joybot("Brush");
        press("Brush makes lines", v -> v instanceof TextView && ((TextView) v).getText().toString().startsWith("Brush makes lines") && ((TextView) v).getText().toString().contains("✓") != lines);
        View[] row = {null};
        check(until(10_000, () -> (row[0] = seen(v -> v instanceof TextView && ((TextView) v).getText().toString().startsWith("Brush makes lines"))) != null
            && ((TextView) row[0]).getText().toString().contains("✓") == lines), "Joybot's Brush tile says that the brush leaves " + (lines ? "lines" : "paint"));
        for (int i = 0; i < 2 && seen("Brush makes lines") != null; i++) { back(); Emu.sleep(2000); }
    }

    /** One stroke, waited for on the page. */
    void band(double x0, double y0, double x1, double y1) { act(() -> drag(x0, y0, x1, y1)); }

    /** A slider's knob pulled to a share of its length. */
    void slide(String name, double to) {
        View[] v = {null};
        if (!until(15_000, () -> (v[0] = seen(x -> x instanceof SeekBar && (name.startsWith("=") ? name.substring(1).contentEquals(String.valueOf(x.getContentDescription())) : String.valueOf(x.getContentDescription()).startsWith(name)))) != null))
            throw new AssertionError("no slider " + name);
        SeekBar s = (SeekBar) v[0];
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> s.getLocationOnScreen(at));
        double pad = s.getPaddingLeft(), wide = s.getWidth() - pad - s.getPaddingRight(), w = screenBox().width(), y = (at[1] + s.getHeight() / 2.0) / screenBox().height();
        drag((at[0] + pad + wide * s.getProgress() / s.getMax()) / w, y, (at[0] + pad + wide * to) / w, y);
    }

    /** A finger along these places, as a phone reports one; it rests at the end of each part for {@code rest} ms. */
    void path(int steps, long rest, double... xy) {
        double w = screenBox().width(), h = screenBox().height();
        long t = SystemClock.uptimeMillis();
        touch(t, MotionEvent.ACTION_DOWN, xy[0] * w, xy[1] * h);
        for (int k = 2; k < xy.length; k += 2) {
            Emu.sleep(rest);
            for (int i = 1; i <= steps; i++) {
                touch(t, MotionEvent.ACTION_MOVE, (xy[k - 2] + (xy[k] - xy[k - 2]) * i / steps) * w, (xy[k - 1] + (xy[k + 1] - xy[k - 1]) * i / steps) * h);
                Emu.sleep(20);
            }
        }
        Emu.sleep(rest);
        touch(t, MotionEvent.ACTION_UP, xy[xy.length - 2] * w, xy[xy.length - 1] * h);
    }

    private static void touch(long down, int action, double x, double y) {
        MotionEvent.PointerProperties p = new MotionEvent.PointerProperties();
        p.id = 0;
        p.toolType = MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent.PointerCoords c = new MotionEvent.PointerCoords();
        c.x = (float) x; c.y = (float) y; c.pressure = 1; c.size = 1;
        MotionEvent e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, new MotionEvent.PointerProperties[]{p}, new MotionEvent.PointerCoords[]{c}, 0, 0, 1, 1, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        Emu.ins().getUiAutomation().injectInputEvent(e, true);
        e.recycle();
    }

    // ── layers ──

    void addLayer() {
        layers(true);
        press("Add a layer above");
        layers(false);
    }

    /** The layer taken in hand and the column shut again. */
    void onLayer(int at) { pick(at); layers(false); }

    /** The Opacity slider of the layer in hand. */
    void opacity(double to) throws Exception {
        options();
        act(() -> slide("Layer opacity", to));
        press("Done: close the layer options");
        layers(false);
    }

    double opacityOf(int at) throws Exception {
        int i = 0;
        for (Object l : (Iterable<?>) call(call(get(jb, "canvas"), "getLayers"), "getLayers")) if (i++ == at) return ((Number) call(l, "getOpacity")).doubleValue();
        throw new AssertionError("no layer " + at + ": " + names());
    }

    /** A layer held in the column and let go at another one's place. */
    void dragLayer(int from, int to) {
        layers(true);
        List<String> n = names();
        double[] a = middle(seen(n.get(from) + " — ")), b = middle(seen(n.get(to) + " — "));
        path(20, 1200, a[0], a[1], b[0], b[1]);
        Emu.sleep(2500);
        layers(false);
        still();
    }

    /** The middle of a button, in shares of the screen. */
    double[] middle(View v) {
        if (v == null) throw new AssertionError("a button is not on the screen");
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> v.getLocationOnScreen(at));
        return new double[]{(at[0] + v.getWidth() / 2.0) / screenBox().width(), (at[1] + v.getHeight() / 2.0) / screenBox().height()};
    }

    // ── colour ──

    int inkInHand() throws Exception { return (Integer) call(get(jb, "canvas"), "getStrokeColor") | 0xFF000000; }

    /** The full picker, from the swatch. */
    void openPicker() {
        press("Colour — ");
        press("More colours…");
        if (!until(15_000, () -> sheet(v -> v instanceof TextView && "Set".contentEquals(((TextView) v).getText())) != null)) throw new AssertionError("the full colour picker does not open");
        Emu.sleep(1500);
    }

    /** One of the picker's own round colours. */
    void circle(int colour) {
        View v = sheet(x -> x.isClickable() && x.getWidth() == x.getHeight() && x.getBackground() instanceof GradientDrawable && ((GradientDrawable) x.getBackground()).getColor() != null
            && ((GradientDrawable) x.getBackground()).getColor().getDefaultColor() == colour);
        if (v == null) throw new AssertionError(String.format(Locale.ROOT, "the picker has no circle #%06X", colour & 0xFFFFFF));
        Emu.tap(v);
        Emu.sleep(1200);
    }

    /** "Set" or "Cancel", and the wheel under the sheet put away. */
    void sheetButton(String words) {
        Emu.tap(sheet(v -> v instanceof TextView && words.contentEquals(((TextView) v).getText())));
        sheetGone();
    }

    void sheetGone() {
        check(until(10_000, () -> sheet(v -> v instanceof TextView && "Set".contentEquals(((TextView) v).getText())) == null), "the picker is gone");
        Emu.sleep(1000);
        if (seen("Colour wheel") != null) { back(); Emu.sleep(1500); }
    }

    /** The colour set in the full picker. */
    void colour(int colour) {
        openPicker();
        circle(colour);
        sheetButton("Set");
    }

    /** A view of a window over JoyBrush's own (a sheet). */
    View sheet(java.util.function.Predicate<View> p) {
        View[] hit = {null};
        Emu.ins().runOnMainSync(() -> {
            for (View root : WindowInspector.getGlobalWindowViews())
                if (root != jb.getWindow().getDecorView() && hit[0] == null) hit[0] = find(root, v -> v.isShown() && v.getHeight() > 0 && p.test(v));
        });
        return hit[0];
    }

    // ── what is at a place ──

    /** That place of the drawing, in its own pixels. */
    float[] doc(double x, double y) throws Exception {
        String key = x + "," + y;
        if (!spots.containsKey(key)) spots.put(key, two(call(call(get(jb, "canvas"), "getView"), "screenToDoc", (float) (x * screenBox().width()), (float) (y * screenBox().height()))));
        return spots.get(key);
    }

    private static float[] two(Object p) {
        kotlin.Pair<?, ?> q = (kotlin.Pair<?, ?>) p;
        return new float[]{(Float) q.getFirst(), (Float) q.getSecond()};
    }

    /** A picture this walk has saved, as {@link #page} does. */
    Bitmap picture(String shot) { return BitmapFactory.decodeFile(new File(out, shot + ".png").getPath()); }

    /** The colours of that picture of the screen at these places (x, y, x, y, …). */
    int[] at(String shot, double... xy) throws Exception {
        Bitmap b = picture(shot);
        Object view = call(get(jb, "canvas"), "getView");
        int[] c = new int[xy.length / 2];
        for (int i = 0; i < c.length; i++) {
            float[] d = doc(xy[2 * i], xy[2 * i + 1]), s = two(call(view, "docToScreen", d[0], d[1]));
            c[i] = around(b, s[0], s[1]);
        }
        return c;
    }

    /** The same places in the PNG that {@link #exported} fetched last, on white paper. */
    int[] inFile(double... xy) throws Exception {
        Bitmap b = picture("file-png");
        int[] r = pageRect(), c = new int[xy.length / 2];
        double k = b.getWidth() / (double) r[2];
        for (int i = 0; i < c.length; i++) {
            float[] d = doc(xy[2 * i], xy[2 * i + 1]);
            c[i] = around(b, (float) ((d[0] - r[0]) * k), (float) ((d[1] - r[1]) * k));
        }
        return c;
    }

    void is(int seen, int want, int by, String what) {
        check(seen != 0 && apart(seen, want) <= by, String.format(Locale.ROOT, "%s (#%06X, wanted #%06X)", what, seen & 0xFFFFFF, want & 0xFFFFFF));
    }

    /** A colour laid at this strength over another. */
    static int over(int top, double strength, int under) {
        int c = 0xFF000000;
        for (int s = 0; s <= 16; s += 8) c |= (int) Math.round((top >> s & 255) * strength + (under >> s & 255) * (1 - strength)) << s;
        return c;
    }

    /** The page changed along this stroke, and nowhere further than {@code reach} pixels of the drawing from it. */
    void onlyAlong(int[] a, int[] b, double x0, double y0, double x1, double y1, double reach, String what) throws Exception {
        float[] p = doc(x0, y0), q = doc(x1, y1);
        double lx = q[0] - p[0], ly = q[1] - p[1];
        int near = 0, far = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == 0 || b[i] == 0 || apart(a[i], b[i]) <= 12) continue;
            double x = places()[i][0] - p[0], y = places()[i][1] - p[1], k = Math.max(0, Math.min(1, (x * lx + y * ly) / (lx * lx + ly * ly)));
            if (Math.hypot(x - k * lx, y - k * ly) <= reach) near++; else far++;
        }
        check(near > 0 && far == 0, what + " (" + near + " places changed along the stroke, " + far + " elsewhere)");
    }

    /** How many pixels of the page have this colour, and their middle: {x, y, how many}. */
    double[] patch(String shot, int colour) {
        Bitmap b = picture(shot);
        double[] m = new double[3];
        for (int y = b.getHeight() / 10; y < b.getHeight() * 92 / 100; y += 2) for (int x = b.getWidth() * 15 / 100; x < b.getWidth() * 86 / 100; x += 2)
            if (apart(b.getPixel(x, y), colour) <= 16) { m[0] += x; m[1] += y; m[2]++; }
        if (m[2] > 0) { m[0] /= m[2]; m[1] /= m[2]; }
        return m;
    }
}
