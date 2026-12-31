package cc.joycreator.avatar.emu;

import android.content.ContentValues;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.View;

import com.fadcam.ui.faditor.transform.TransformOverlayView;

import org.junit.After;

import java.io.OutputStream;
import java.util.Locale;

import cc.joycreator.joybrush.android.JoyBrushActivity;

/**
 * What somebody does in JoyBrush every day, by a finger on its own buttons: a photo from the phone's own picker, and then something on
 * it. The page is judged by what the screen shows: the same {@link #WIDE} x {@link #TALL} places of the drawing each time.
 */
abstract class JoyBrushDaily extends JoyBrushHands {
    static final int RED = 0xFFD23C32, GREEN = 0xFF32965A, BLUE = 0xFF3C5AC8, YELLOW = 0xFFEBC83C;
    static final int WIDE = 24, TALL = 40;
    /** The photo: portrait, a colour in each quarter, red and green above, blue and yellow below. */
    static final int PHOTO_W = 900, PHOTO_H = 1200;

    private final java.util.List<Uri> photos = new java.util.ArrayList<>();
    private float[][] places;

    // ── the photo ──

    /** A photo among the phone's own, picked in the phone's own picker from the + of the layer column; it lies selected on the page. */
    void aPhoto() throws Exception {
        aPhoto(c -> {
            Paint p = new Paint();
            int[] four = {RED, GREEN, BLUE, YELLOW};
            for (int i = 0; i < 4; i++) {
                p.setColor(four[i]);
                c.drawRect(i % 2 * PHOTO_W / 2f, i / 2 * PHOTO_H / 2f, (i % 2 + 1) * PHOTO_W / 2f, (i / 2 + 1) * PHOTO_H / 2f, p);
            }
        });
    }

    /** The same with a photo of this look. */
    void aPhoto(java.util.function.Consumer<Canvas> paints) throws Exception {
        String name = "Daily " + Long.toString(System.nanoTime() / 1000 % 100000000L, 36) + ".jpg";
        Bitmap b = Bitmap.createBitmap(PHOTO_W, PHOTO_H, Bitmap.Config.ARGB_8888);
        paints.accept(new Canvas(b));
        ContentValues v = new ContentValues();
        v.put(MediaStore.Images.Media.DISPLAY_NAME, name);
        v.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
        v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/JoyTest");
        Uri photo = app.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        photos.add(photo);
        try (OutputStream o = app.getContentResolver().openOutputStream(photo)) { b.compress(Bitmap.CompressFormat.JPEG, 97, o); }
        for (String its : new String[]{"com.google.android.documentsui", "com.android.documentsui"}) Emu.shell("pm clear " + its);   // (it keeps an old list of what is recent, and the last folder it was in; only ever on an emulator)
        Emu.sleep(4000);

        layers(true);
        hold("Add a layer above");
        press("From your photos…");
        if (!until(30_000, () -> Emu.resumed() == null)) throw new AssertionError("the phone's picker did not come up");
        boolean named = Emu.find(name, 30_000) != null;
        shot("0-picker");
        String it = named ? name : "Photo taken";                                          // (a picker of photos alone says when, not what)
        // the phone's picker is another app's window: a finger first; the emulator's own picker takes no touch from a test
        // (AvatarSendToStudioTest found the same), so there the keyboard walks to the photo and presses Enter
        float[] at = Emu.centreOf(it, 5000);
        if (at != null) Emu.shell("input touchscreen swipe " + (int) (at[0] - at[2] / 5) + " " + (int) at[1] + " " + (int) (at[0] - at[2] / 5) + " " + (int) at[1] + " 120");
        boolean finger = until(8000, () -> Emu.resumed() == jb);
        for (int i = 0; i < 30 && !finger && Emu.resumed() != jb; i++) {
            Emu.shell("input keyevent 61");
            Emu.sleep(300);
            if (!Emu.focusedSays(name) && !Emu.focusedSays("Photo taken")) continue;
            Emu.shell("input keyevent 66");
            if (until(10_000, () -> Emu.resumed() == jb)) break;
        }
        log.append("the photo picked by ").append(finger ? "a finger\n" : "the keyboard\n");
        if (Emu.resumed() != jb) shot("0-picker-stays");
        check(until(30_000, () -> Emu.resumed() == jb), "the picker gives the photo back to JoyBrush");
        if (Emu.resumed() != jb) throw new AssertionError("no photo came");
        Emu.sleep(6000);
        layers(false);
    }

    @After
    public void thePhotoGoes() {
        for (Uri photo : photos) app.getContentResolver().delete(photo, null, null);
    }

    // ── buttons ──

    /** The layer column open or shut, by its button. */
    void layers(boolean open) {
        if ((seen("Add a layer above") != null) != open) press("=Layers");
    }

    void undo() { act(() -> press("Undo", v -> v.getClass().getSimpleName().equals("TopButton") && String.valueOf(v.getContentDescription()).startsWith("Undo"))); }

    void redo() { act(() -> press("Redo", v -> v.getClass().getSimpleName().equals("TopButton") && String.valueOf(v.getContentDescription()).startsWith("Redo"))); }

    /** The selection's own Done. */
    void letGo() {
        press("Done: let go of the selection");
        Emu.sleep(2500);
    }

    /** The options of the layer in hand. */
    void options() {
        layers(true);
        for (int i = 0; i < 2 && seen("Done: close the layer options") == null; i++) press("the layer in hand", this::isInHand);
        if (seen("Done: close the layer options") == null) throw new AssertionError("the layer's options do not open");
    }

    /** The names of the drawing's layers, the lowest first. */
    java.util.List<String> names() {
        java.util.List<String> n = new java.util.ArrayList<>();
        try {
            for (Object l : (Iterable<?>) call(call(get(jb, "canvas"), "getLayers"), "getLayers")) n.add((String) call(l, "getName"));
        } catch (Exception e) { throw new AssertionError(e); }
        return n;
    }

    /** Where the layer in hand is among them, from 0. */
    int inHand() {
        try {
            Object canvas = get(jb, "canvas");
            String hand = (String) call(canvas, "getActiveLayerId");
            int i = 0;
            for (Object l : (Iterable<?>) call(call(canvas, "getLayers"), "getLayers")) { if (hand.equals(call(l, "getId"))) return i; i++; }
        } catch (Exception e) { throw new AssertionError(e); }
        return -1;
    }

    /** That layer taken in hand by a tap in the layer column. */
    void pick(int at) {
        layers(true);
        if (inHand() != at) press(names().get(at) + " — ");
        if (inHand() != at) throw new AssertionError("layer " + at + " is not in the hand: " + names() + ", in hand " + inHand());
    }

    /** One row of the options of the layer in hand; the options close by themselves. */
    void option(String row) { options(); press(row); Emu.sleep(3000); }

    /** The selection's box as it lies on the screen, in pixels: its four corners. */
    double[][] corners() throws Exception {
        View box = seen(v -> v instanceof TransformOverlayView && ((TransformOverlayView) v).rotateHandlePosition(new float[2]));
        if (box == null) throw new AssertionError("no box round the selection");
        int[] at = new int[2];
        double[][] c = new double[4][2];
        float[] q = (float[]) get(box, "quad");
        Emu.ins().runOnMainSync(() -> {
            box.getLocationOnScreen(at);
            for (int i = 0; i < 4; i++) { c[i][0] = q[2 * i] + at[0]; c[i][1] = q[2 * i + 1] + at[1]; }
        });
        return c;
    }

    private boolean isInHand(View v) {
        String d = String.valueOf(v.getContentDescription());
        try {
            Object canvas = get(jb, "canvas"), layer = call(call(canvas, "getLayers"), "get", call(canvas, "getActiveLayerId"));
            return d.equals(call(layer, "getName") + " — tap to paint on it, tap again for its options, hold to move it");
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    /** The bucket's straight gradient over the whole page, dragged across the photo; the bucket stays in the hand. */
    void gradient() {
        hold("Paint bucket");
        press("Fill with a straight gradient");
        press("Fill the whole page of this layer");
        back();
        Emu.sleep(1500);
        act(() -> drag(.2, .5, .78, .5));
    }

    /** Words typed in the Text pop-up; its button is not pressed yet. */
    void type(String words) throws Exception {
        Emu.clickText("The words to place on the drawing", 15_000);
        for (int i = 0; i < 24; i++) Emu.shell("input keyevent 67");
        Emu.sleep(3000);
        for (int i = 1; i <= words.length(); i++) {                                         // a letter at a time: the emulator's keyboard loses some of a burst
            String so = words.substring(0, i);
            Emu.shell(words.charAt(i - 1) == ' ' ? "input keyevent 62" : "input text " + words.charAt(i - 1));
            until(20_000, () -> Emu.focusedSays(so));
        }
        check(until(20_000, () -> Emu.focusedSays(words)), "\"" + words + "\" is typed");
        Emu.sleep(1000);
        shot("typed-" + words);
    }

    /** The layer of these words picked in the layer column; whether T then offers to change them. The pop-up is closed again. */
    boolean offersChange(String words, String shot) throws Exception {
        layers(true);
        if (!layersSaid().contains("IN HAND \"T " + words)) press("T " + words + " — ");
        Emu.sleep(1500);
        layers(false);
        press("Text: type words");
        if (Emu.find("The words to place on the drawing", 15_000) == null) throw new AssertionError("T does not open");
        Emu.sleep(1500);
        boolean change = Emu.find("Change the words", 3000) != null;
        shot(shot);
        Emu.clickText("=Cancel", 5000);
        Emu.sleep(2000);
        return change;
    }

    /** The words and looks JoyBrush keeps on the layers. */
    String kept() {
        StringBuilder s = new StringBuilder();
        try {
            Object canvas = get(jb, "canvas");
            for (Object l : (Iterable<?>) call(call(canvas, "getLayers"), "getLayers")) s.append(call(canvas, "layerText", (String) call(l, "getId"))).append('\n');
        } catch (Exception e) { throw new AssertionError(e); }
        return s.toString();
    }

    /** The round button dragged round the box's middle by {@code deg} against the clock. */
    void turn(double cx, double cy, double deg) {
        View box = seen(v -> v instanceof TransformOverlayView && ((TransformOverlayView) v).rotateHandlePosition(new float[2]));
        if (box == null) throw new AssertionError("no box with a turn button");
        float[] k = new float[2];
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> { ((TransformOverlayView) box).rotateHandlePosition(k); box.getLocationOnScreen(at); });
        double x = k[0] + at[0], y = k[1] + at[1], a = Math.atan2(y - cy, x - cx) - Math.toRadians(deg), r = Math.hypot(x - cx, y - cy) * .8;
        double w = screenBox().width(), h = screenBox().height();
        log.append(String.format(Locale.ROOT, "the turn button is at %.0f,%.0f\n", x, y));
        act(() -> drag(x / w, y / h, (cx + r * Math.cos(a)) / w, (cy + r * Math.sin(a)) / h));
    }

    /** Does it, and waits until the page shows it (a slow phone takes its time); a page that never changes is the checks' to tell. */
    void act(Runnable r) {
        Bitmap was = Emu.screen().copy(Bitmap.Config.ARGB_8888, false);
        r.run();
        if (untilPage(30_000, now -> {
            int n = 0;
            for (int y = 20; y < 90; y++) for (int x = 16; x < 80; x++)
                if (apart(was.getPixel(was.getWidth() * x / 100, was.getHeight() * y / 100), now.getPixel(was.getWidth() * x / 100, was.getHeight() * y / 100)) > 10) n++;
            return n > 8;
        })) still();
    }

    /** Waits until the screen has stopped changing: a slow phone draws a step in several goes. */
    void still() {
        Bitmap[] last = {Emu.screen().copy(Bitmap.Config.ARGB_8888, false)};
        for (int i = 0, same = 0; i < 20 && same < 2; i++) {
            Emu.sleep(1200);
            Bitmap now = Emu.screen().copy(Bitmap.Config.ARGB_8888, false);
            int n = 0;
            for (int y = 10; y < 92; y++) for (int x = 14; x < 98; x++)
                if (apart(last[0].getPixel(now.getWidth() * x / 100, now.getHeight() * y / 100), now.getPixel(now.getWidth() * x / 100, now.getHeight() * y / 100)) > 10) n++;
            same = n < 4 ? same + 1 : 0;
            last[0] = now;
        }
    }

    /** The layer in hand, and every layer with the words it keeps, for the log. */
    String layersSaid() throws Exception {
        Object canvas = get(jb, "canvas"), all = call(canvas, "getLayers");
        String hand = (String) call(canvas, "getActiveLayerId");
        StringBuilder s = new StringBuilder();
        for (Object l : (Iterable<?>) call(all, "getLayers")) {
            String id = (String) call(l, "getId");
            Object words = call(canvas, "layerText", id);
            s.append(s.length() == 0 ? "" : ", ").append(id.equals(hand) ? "IN HAND " : "").append('"').append(call(l, "getName")).append('"')
                .append(words == null ? "" : " (words: " + call(words, "getWords") + ")");
        }
        return s.toString();
    }

    // ── what the page shows ──

    /** The middle of the screen in many small places: words are small beside the page. */
    int[] fine(String shot) throws Exception {
        Bitmap b = look(shot);
        int[] c = new int[120 * 200];
        for (int i = 0; i < c.length; i++)
            c[i] = b.getPixel((int) ((.16 + .64 * (i % 120) / 119) * b.getWidth()), (int) ((.2 + .65 * (i / 120) / 199) * b.getHeight())) | 0xFF000000;
        return c;
    }

    /** The colours at the same places of the drawing each time, wherever the view stands; 0 where a place is off the screen's middle. */
    int[] page(String shot) throws Exception {
        Emu.sleep(5000);                                                                    // (a note over the page goes by itself)
        Bitmap b = look(shot);
        Object view = get0("canvas", "getView");
        if (places == null) {
            places = new float[WIDE * TALL][];
            for (int i = 0; i < places.length; i++) {
                float x = (float) ((.16 + .64 * (i % WIDE) / (WIDE - 1)) * b.getWidth()), y = (float) ((.2 + .65 * (i / WIDE) / (TALL - 1)) * b.getHeight());
                places[i] = pair(call(view, "screenToDoc", x, y));
            }
        }
        int[] c = new int[places.length];
        for (int i = 0; i < c.length; i++) {
            float[] at = pair(call(view, "docToScreen", places[i][0], places[i][1]));
            boolean in = at[0] > .14 * b.getWidth() && at[0] < .82 * b.getWidth() && at[1] > .1 * b.getHeight() && at[1] < .9 * b.getHeight();
            c[i] = in ? around(b, at[0], at[1]) : 0;
        }
        return c;
    }

    float[][] places() { return places; }

    private Object get0(String field, String getter) throws Exception { return call(get(jb, field), getter); }

    private static float[] pair(Object p) {
        kotlin.Pair<?, ?> q = (kotlin.Pair<?, ?>) p;
        return new float[]{(Float) q.getFirst(), (Float) q.getSecond()};
    }

    /** The middle colour of a small square; 0 on an edge between two colours, where a pixel's shift says nothing. */
    static int around(Bitmap b, float x, float y) {
        int r = 0, g = 0, bl = 0, n = 0, lo = 255 * 3, hi = 0;
        for (int dy = -3; dy <= 3; dy++) for (int dx = -3; dx <= 3; dx++, n++) {
            int c = b.getPixel(Math.max(0, Math.min(b.getWidth() - 1, Math.round(x) + dx)), Math.max(0, Math.min(b.getHeight() - 1, Math.round(y) + dy)));
            int cr = c >> 16 & 255, cg = c >> 8 & 255, cb = c & 255;
            r += cr; g += cg; bl += cb;
            lo = Math.min(lo, cr + cg + cb); hi = Math.max(hi, cr + cg + cb);
        }
        return hi - lo > 60 ? 0 : 0xFF000000 | r / n << 16 | g / n << 8 | bl / n;
    }

    static int apart(int a, int b) {
        return Math.max(Math.abs((a >> 16 & 255) - (b >> 16 & 255)), Math.max(Math.abs((a >> 8 & 255) - (b >> 8 & 255)), Math.abs((a & 255) - (b & 255))));
    }

    /** {share of the places that differ by more than {@code by} of 255, the largest difference, how many places could be compared}. */
    static double[] differ(int[] a, int[] b, int by) {
        int n = 0, off = 0, most = 0;
        for (int i = 0; i < a.length; i++) {
            if (a[i] == 0 || b[i] == 0) continue;
            n++;
            int d = apart(a[i], b[i]);
            if (d > by) off++;
            most = Math.max(most, d);
        }
        return new double[]{n == 0 ? 1 : off / (double) n, most, n};
    }

    /** The two pages are one picture: no more than 1 place in 100 is off by more than {@code by} of 255. */
    void same(int[] a, int[] b, int by, String what) {
        double[] d = differ(a, b, by);
        check(d[2] > a.length / 2.0 && d[0] <= .01, what + String.format(Locale.ROOT, " (%.1f%% of %.0f places off by more than %d, the most %.0f)", d[0] * 100, d[2], by, d[1]));
    }

    void changed(int[] a, int[] b, double share, String what) {
        double[] d = differ(a, b, 12);
        check(d[0] > share, what + String.format(Locale.ROOT, " (%.1f%% of the page changed)", d[0] * 100));
    }

    /** Where a colour of the photo is on the screen: {left, top, right, bottom} in shares of it, or null when it is not there. */
    static double[] box(Bitmap b, int colour) {
        int w = b.getWidth(), h = b.getHeight();
        int[] cols = new int[w], rows = new int[h];
        for (int y = h / 10; y < h * 95 / 100; y += 2) for (int x = 0; x < w; x += 2)
            if (apart(b.getPixel(x, y), colour) <= 24) { cols[x]++; rows[y]++; }
        int[] c = span(cols, h / 40), r = span(rows, w / 40);
        return c == null || r == null ? null : new double[]{c[0] / (double) w, r[0] / (double) h, c[1] / (double) w, r[1] / (double) h};
    }

    private static int[] span(int[] n, int least) {
        int a = -1, z = -1;
        for (int i = 0; i < n.length; i++) if (n[i] >= least) { if (a < 0) a = i; z = i; }
        return a < 0 ? null : new int[]{a, z};
    }

    static String said4(double[] p) { return p == null ? "nowhere" : String.format(Locale.ROOT, "%.3f,%.3f to %.3f,%.3f", p[0], p[1], p[2], p[3]); }
}