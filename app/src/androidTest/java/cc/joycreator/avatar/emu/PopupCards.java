package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;

import com.fadcam.ui.dialogkit.DialogJoybot;
import com.fadcam.ui.dialogkit.JoyDialogCard;

import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The kit pop-up that is open: its window, its card and Joybot, and what of the card the screen shows. Android 10 or newer. */
final class PopupCards {
    final View window;
    final ViewGroup card;
    /** Null in a pop-up without him. */
    final DialogJoybot bot;
    /** How the app itself has the card drawn, once the pop-up stands still. */
    final int own;

    private PopupCards(View window, ViewGroup card) {
        this.window = window;
        this.card = card;
        bot = (DialogJoybot) EdgeChecks.find(window, v -> v instanceof DialogJoybot);
        own = card.getLayerType();
    }

    /** The topmost one, once it has popped in and stands still; null when none comes. */
    static PopupCards open(long ms) {
        PopupCards[] p = {null};
        EdgeChecks.until(ms, () -> {
            Emu.ins().runOnMainSync(() -> {
                p[0] = null;
                for (View w : WindowInspector.getGlobalWindowViews()) {
                    View c = EdgeChecks.find(w, v -> v instanceof JoyDialogCard && v.getParent() instanceof com.fadcam.ui.dialogkit.DialogStage);
                    if (c != null && c.getHeight() > 0 && c.getAlpha() > .999f && c.getScaleX() == 1f && c.getScaleY() == 1f) p[0] = new PopupCards(w, (ViewGroup) c);
                }
            });
            if (p[0] == null) return false;
            Emu.sleep(1500);                                                  // (the end of the pop-in, and Joybot on his seat)
            Emu.ins().runOnMainSync(() -> p[0] = new PopupCards(p[0].window, p[0].card));
            return true;
        });
        return p[0];
    }

    static String said(int layer) { return layer == View.LAYER_TYPE_HARDWARE ? "kept as one ready picture" : layer == View.LAYER_TYPE_NONE ? "drawn anew each time" : "layer " + layer; }

    /** How the card is drawn, set from the outside: the measure the app's own way is held against. */
    void drawn(int layer) { Emu.ins().runOnMainSync(() -> card.setLayerType(layer, null)); }

    /** Does it on the main thread and waits until the very next picture of the window is on its way to the screen; how long that took, or -1. */
    long shown(Runnable change) throws Exception {
        CountDownLatch on = new CountDownLatch(1);
        long[] from = {0}, to = {0};
        Emu.ins().runOnMainSync(() -> {
            from[0] = android.os.SystemClock.uptimeMillis();
            change.run();
            window.getViewTreeObserver().registerFrameCommitCallback(() -> { to[0] = android.os.SystemClock.uptimeMillis(); on.countDown(); });
            window.invalidate();
        });
        boolean came = on.await(20, TimeUnit.SECONDS);
        Emu.sleep(500);                                                       // (sent is not yet on the glass)
        return came ? to[0] - from[0] : -1;
    }

    /** The card on the screen with the soft edge round it, and where that is. */
    Rect place() {
        int[] at = new int[2];
        Rect r = new Rect();
        int edge = Math.round(6 * card.getResources().getDisplayMetrics().density);
        Emu.ins().runOnMainSync(() -> {
            card.getLocationOnScreen(at);
            r.set(at[0] - edge, at[1] - edge, at[0] + card.getWidth() + edge, at[1] + card.getHeight() + edge);
        });
        return r;
    }

    /** Whether the card's top right corner is round on this picture: there the card's own colour is missing. */
    boolean cornerRound(Bitmap s) {
        int[] at = new int[2];
        android.graphics.RectF[] w = {null};
        Emu.ins().runOnMainSync(() -> { card.getLocationOnScreen(at); w[0] = ((JoyDialogCard) card).wallRect(); });
        int right = at[0] + Math.round(w[0].right), top = at[1] + Math.round(w[0].top);
        return Math.abs(light(s, right - 6, top + 2) - light(s, right - 12, top + Math.round(w[0].height() / 2))) > 3;
    }

    /** The mean light of a few places, of 255. */
    private static double light(Bitmap s, int x, int y) {
        int sum = 0;
        for (int i = 0; i < 16; i++) { int c = s.getPixel(x + i % 4, y + i / 4); sum += (c >> 16 & 255) + (c >> 8 & 255) + (c & 255); }
        return sum / 48.0;
    }

    /** Joybot's box with room for all he does round it; empty without him. */
    Rect botPlace(float room) {
        Rect r = new Rect();
        if (bot == null) return r;
        int[] at = new int[2];
        Emu.ins().runOnMainSync(() -> {
            bot.getLocationOnScreen(at);
            r.set(at[0], at[1], at[0] + bot.getWidth(), at[1] + bot.getHeight());
        });
        r.inset(-Math.round(r.width() * room), -Math.round(r.height() * room));
        return r;
    }

    static Bitmap screen() { return Emu.screen().copy(Bitmap.Config.ARGB_8888, false); }

    /** {how many of a thousand places differ to the eye, the largest difference of 255}, Joybot's own place left out. */
    double[] apart(Bitmap a, Bitmap b, Rect in) {
        Rect not = botPlace(.45f), r = new Rect(in);
        if (!r.intersect(0, 0, Math.min(a.getWidth(), b.getWidth()), Math.min(a.getHeight(), b.getHeight()))) return new double[]{1000, 255};
        int w = r.width(), n = 0, off = 0, most = 0;
        int[] pa = new int[w], pb = new int[w];
        for (int y = r.top; y < r.bottom; y++) {
            a.getPixels(pa, 0, w, r.left, y, w, 1);
            b.getPixels(pb, 0, w, r.left, y, w, 1);
            for (int x = 0; x < w; x++) {
                if (not.contains(r.left + x, y)) continue;
                int d = JoyBrushDaily.apart(pa[x], pb[x]);
                n++;
                if (d > 16) off++;
                most = Math.max(most, d);
            }
        }
        return new double[]{n == 0 ? 0 : off * 1000.0 / n, most};
    }

    static String said(double[] d) { return String.format(Locale.ROOT, "%.2f of 1000 places differ, the most by %.0f of 255", d[0], d[1]); }

    /** Pictures side by side. */
    static Bitmap strip(Bitmap[] all, Rect in) {
        Rect r = new Rect(in);
        if (!r.intersect(0, 0, all[0].getWidth(), all[0].getHeight())) throw new AssertionError("nothing of it is on the screen: " + in);
        Bitmap s = Bitmap.createBitmap(r.width() * all.length, r.height(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(s);
        for (int i = 0; i < all.length; i++) c.drawBitmap(all[i], r, new Rect(i * r.width(), 0, (i + 1) * r.width(), r.height()), null);
        return s;
    }
}