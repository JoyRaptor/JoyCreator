package com.fadcam.looks;

import android.graphics.Rect;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;

import cc.joycreator.fingers.FingerTime;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk (row 1431): one tap on a title or picture chooses it, a second one opens its drawer; also on a small one, where the
 * handles' reach covers it all: a picture a fifth of the film high and a title as Text makes it. Touched in the middle and on a
 * corner. A corner pulled still makes it bigger and opens nothing; a double tap, on a large one too, opens the drawer and changes nothing;
 * on a title the keyboard comes up with it.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkSmallTapTest {
    private static final long AT = 1500;

    private StateWalkMaskHand h;

    private boolean drawerUp() {
        boolean[] up = {false};
        Look.main(() -> {
            com.fadcam.ui.faditor.tools.ObjectDrawer d = (com.fadcam.ui.faditor.tools.ObjectDrawer) Look.get(h.a, "objectDrawer");
            up[0] = d != null && d.isShowing();
        });
        return up[0];
    }

    /** Whether the drawer comes up in the next five seconds; it is looked at a moment later, so that one that goes again is not counted. */
    private boolean opens() {
        for (int i = 0; i < 25 && !drawerUp(); i++) Look.sleep(200);
        Look.sleep(1000);
        return drawerUp();
    }

    /** The lower right corner of the box round what is chosen, in shares of the film. */
    private float[] corner() {
        float[] at = new float[2];
        Look.main(() -> {
            View v = (View) Look.get(h.a, "transformOverlay");
            float[] quad = (float[]) Look.get(v, "quad");
            int best = 0;
            for (int i = 1; i < 4; i++) if (quad[2 * i] + quad[2 * i + 1] > quad[2 * best] + quad[2 * best + 1]) best = i;
            at[0] = quad[2 * best];
            at[1] = quad[2 * best + 1];
        });
        Rect on = Look.placeNow((View) Look.get(h.a, "transformOverlay")), layer = Look.placeNow((View) Look.get(h.a, "overlayLayer"));
        android.graphics.RectF film = (android.graphics.RectF) Look.call(h.a, "computeCanvasRect");
        at[0] = (on.left + at[0] - layer.left - film.left) / film.width();
        at[1] = (on.top + at[1] - layer.top - film.top) / film.height();
        return at;
    }

    /** A finger that is on its way at once, not waiting for the app: on a slow emulator a slow start is a hold, and that opens the ring. */
    private void pull(float x0, float y0, float x1, float y1) {
        Rect layer = Look.placeNow((View) Look.get(h.a, "overlayLayer"));
        android.graphics.RectF film = (android.graphics.RectF) Look.call(h.a, "computeCanvasRect");
        long down = android.os.SystemClock.uptimeMillis();
        for (int i = 0; i <= 11; i++) {
            float k = Math.min(i, 10) / 10f;
            android.view.MotionEvent e = android.view.MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(),
                    i == 0 ? android.view.MotionEvent.ACTION_DOWN : i == 11 ? android.view.MotionEvent.ACTION_UP : android.view.MotionEvent.ACTION_MOVE,
                    layer.left + film.left + (x0 + (x1 - x0) * k) * film.width(), layer.top + film.top + (y0 + (y1 - y0) * k) * film.height(), 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            Look.ins().getUiAutomation().injectInputEvent(e, false);
            e.recycle();
            if (i > 2) Look.sleep(30);
        }
        Look.sleep(1500);
    }

    /** Chosen by one tap in its middle; that one opens nothing. */
    private void chosen(TextOverlayItem o) {
        chosen(o, 0.5f);
    }

    private void chosen(TextOverlayItem o, float y) {
        h.letGo();
        h.playhead(AT);
        h.choose(o.getId(), 0.5f, y);
        Look.sleep(1500);
        if (drawerUp()) throw new AssertionError("the tap that chose it opened its drawer too");
    }

    /**
     * Two quick taps on one spot, half across the film and {@code downFilm} down it, by the finger's own clock: the first one keeps the app busy, and the second does not wait for it.
     * Each tap has to have done something: the first opened the drawer, the second was taken for the second of a double tap on this object.
     * With {@code late} the second touch reaches the app a second later with its own times, the drawer lying where it falls: a quick finger, handled late.
     */
    private String tapTwice(TextOverlayItem o, float downFilm, boolean late) {
        Rect layer = Look.placeNow((View) Look.get(h.a, "overlayLayer"));
        android.graphics.RectF film = (android.graphics.RectF) Look.call(h.a, "computeCanvasRect");
        long[] handled = {0}, through = {0, 0}, sent = new long[4];
        boolean[] covered = {false}, did = {false, false};
        float x = layer.left + film.centerX(), y = layer.top + film.top + downFilm * film.height();
        android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        android.view.Window window = h.a.getWindow();
        android.view.Window.Callback app = window.getCallback();
        int[] touches = {0};
        boolean[] noted = {false};
        android.view.Window.Callback slow = (android.view.Window.Callback) java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{android.view.Window.Callback.class}, (proxy, method, args) -> {
                    if (method.getName().equals("dispatchTouchEvent")) {
                        android.view.MotionEvent e = (android.view.MotionEvent) args[0];
                        boolean down = e.getActionMasked() == android.view.MotionEvent.ACTION_DOWN;
                        if (down) touches[0]++;
                        if (touches[0] == 2) {
                            android.view.MotionEvent own = android.view.MotionEvent.obtain(e);
                            Runnable arrives = () -> {
                                if (down) {
                                    com.fadcam.ui.faditor.tools.ObjectDrawer drawer = (com.fadcam.ui.faditor.tools.ObjectDrawer) Look.get(h.a, "objectDrawer");
                                    View d = drawer;
                                    int[] at = new int[2];
                                    if (d != null) d.getLocationOnScreen(at);
                                    covered[0] = d != null && d.isShown() && y >= at[1] && y < at[1] + d.getHeight();
                                    handled[0] = android.os.SystemClock.uptimeMillis();
                                    did[0] = drawer != null && drawer.isShowing();
                                    noted[0] = takenAsDouble(o);
                                }
                                app.dispatchTouchEvent(own);
                                if (own.getActionMasked() == android.view.MotionEvent.ACTION_UP) {
                                    did[1] = !noted[0] && takenAsDouble(o);
                                    through[1] = android.os.SystemClock.uptimeMillis();
                                }
                                own.recycle();
                            };
                            if (late) main.postDelayed(arrives, 1000);
                            else arrives.run();
                            return true;
                        }
                    }
                    try {
                        return method.invoke(app, args);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    } finally {
                        if (touches[0] == 1 && method.getName().equals("dispatchTouchEvent")
                                && ((android.view.MotionEvent) args[0]).getActionMasked() == android.view.MotionEvent.ACTION_UP) through[0] = android.os.SystemClock.uptimeMillis();
                    }
                });
        Look.main(() -> window.setCallback(slow));
        long first = android.os.SystemClock.uptimeMillis(), lift = first + 50, second = first + 150;
        long[] when = {first, lift, second, second + 50};       // the finger's own times, however late the test gets round to sending them
        for (int i = 0; i < 4; i++) {
            Look.sleep(Math.max(0, when[i] - android.os.SystemClock.uptimeMillis()));
            android.view.MotionEvent e = android.view.MotionEvent.obtain(i < 2 ? first : second, when[i],
                    i % 2 == 0 ? android.view.MotionEvent.ACTION_DOWN : android.view.MotionEvent.ACTION_UP, x, y, 0);
            e.setSource(android.view.InputDevice.SOURCE_TOUCHSCREEN);
            sent[i] = android.os.SystemClock.uptimeMillis();
            Look.ins().getUiAutomation().injectInputEvent(e, false);
            e.recycle();
        }
        for (int i = 0; i < 50 && through[1] == 0; i++) Look.sleep(100);
        Look.sleep(500);
        Look.main(() -> window.setCallback(app));
        for (int i = 0; i < 2; i++) FingerTime.line("small tap " + (i + 1) + " of 2" + (late && i == 1 ? ", held back a second on purpose" : ""),
                when[2 * i], when[2 * i + 1], sent[2 * i], sent[2 * i + 1], through[i]);
        String line = "the second touch " + (second - lift) + " ms after the first lift, handled " + (handled[0] - lift) + " ms after it, the drawer "
                + (covered[0] ? "over it" : "not over it") + ", the first tap " + (did[0] ? "opened the drawer" : "opened nothing")
                + ", the second was " + (did[1] ? "" : "not ") + "taken for a double tap";
        if (!did[0] || !did[1]) throw new AssertionError("a tap did nothing: " + line);
        if (late && (handled[0] - lift < 1000 || !covered[0])) throw new AssertionError("the walk's own touches were not as they should be: " + line);
        return line;
    }

    /** Whether the app has noted a double tap on this object as the one that opened the drawer now up. Main thread. */
    private boolean takenAsDouble(TextOverlayItem o) {
        Object by = Look.get(h.a, "drawerDoubleTap");
        com.fadcam.ui.faditor.tools.ObjectDrawer d = (com.fadcam.ui.faditor.tools.ObjectDrawer) Look.get(h.a, "objectDrawer");
        return d != null && d.isShowing() && ("text:" + o.getId()).equals(Look.get(by, "openedBy")) && d.closeCount() == (Integer) Look.get(by, "openedAt");
    }

    private String stands(TextOverlayItem o) {
        return "at " + o.getCenterX() + ", " + o.getCenterY() + " size " + o.getSizeFraction() + " x " + o.getScaleX() + ", " + o.getScaleY()
                + " turned " + o.getRotationDeg() + " opacity " + o.getOpacity();
    }

    private boolean keyboardUp() {
        boolean[] up = {false};
        Look.main(() -> {
            androidx.core.view.WindowInsetsCompat in = androidx.core.view.ViewCompat.getRootWindowInsets(h.a.getWindow().getDecorView());
            up[0] = in != null && in.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime());
        });
        return up[0];
    }

    /** The drawer opens over the picture: the second touch must not fall on what is in it. A title's words are ready to type in. */
    private void doubleTap(String what, TextOverlayItem o, boolean late) {
        h.look.step(what + "-double-tap", () -> {
            // A picture stands where its drawer's Opacity slider comes to lie: the finger stays where it is, the picture moves down as
            // the drawer opens. The slider away from there first, or a touch on it would not show.
            float y = o.isImage() ? 0.7f : 0.5f, was = o.getCenterY();
            Look.main(() -> {
                o.setCenter(0.5f, y);
                o.setOpacity(1f);
            });
            try {
                chosen(o, y);
                int steps = h.steps();
                String stood = stands(o);
                String gap = tapTwice(o, y, late);
                boolean open = opens();
                for (int i = 0; i < 25 && !o.isImage() && !keyboardUp(); i++) Look.sleep(200);
                Look.sleep(1000);
                h.look.shot(what + "-double-tapped");
                boolean keys = keyboardUp();
                String line = what + ": a double tap (" + gap + "): drawer " + (open ? "open" : "closed") + ", keyboard " + (keys ? "up" : "down")
                        + ", steps " + steps + " to " + h.steps() + "; " + stood + " to " + stands(o);
                h.look.info(line);
                if (!open || keys == o.isImage() || h.steps() != steps || !stood.equals(stands(o))) throw new AssertionError(line);
            } finally {
                Look.main(() -> o.setCenter(0.5f, was));
            }
        });
    }

    private void taps(String what, TextOverlayItem o) {
        h.look.step(what + "-second-tap-in-the-middle", () -> {
            chosen(o);
            h.look.shot(what + "-chosen");
            h.touchPicture(0.5f, 0.5f);
            boolean open = opens();
            h.look.shot(what + "-second-tap");
            h.look.info(what + ": the second tap in the middle " + (open ? "opened" : "did not open") + " its drawer");
            if (!open) throw new AssertionError("the second tap did not open the drawer");
        });
        h.look.step(what + "-second-tap-on-a-corner", () -> {
            chosen(o);
            float[] c = corner();
            int steps = h.steps();
            float size = o.getSizeFraction();
            h.touchPicture(c[0], c[1]);
            boolean open = opens();
            h.look.info(what + ": the second tap on its corner at " + c[0] + ", " + c[1] + (open ? " opened" : " did not open") + " its drawer; size " + size + " to " + o.getSizeFraction());
            if (!open) throw new AssertionError("a tap on the corner did not open the drawer");
            if (o.getSizeFraction() != size || h.steps() != steps) throw new AssertionError("a tap on the corner changed it");
        });
        doubleTap(what, o, false);
        doubleTap(what + "-late", o, true);
        h.look.step(what + "-corner-pulled", () -> {
            chosen(o);
            float[] c = corner();
            int steps = h.steps();
            float size = o.getSizeFraction();
            pull(c[0], c[1], c[0] + 0.1f, c[1] + 0.1f);
            h.look.shot(what + "-pulled");
            String line = what + ": its corner pulled: size " + size + " to " + o.getSizeFraction() + ", steps " + steps + " to " + h.steps() + ", drawer " + (drawerUp() ? "open" : "closed");
            h.look.info(line);
            if (o.getSizeFraction() < size * 1.1f || h.steps() != steps + 1 || drawerUp()) throw new AssertionError(line);
            h.undoTo(steps);
        });
    }

    @Test public void theSecondTapOpensItsDrawer() throws Exception {
        // The emulator has a keyboard plugged in, which keeps the one on the screen away.
        try (java.io.InputStream done = new android.os.ParcelFileDescriptor.AutoCloseInputStream(
                Look.ins().getUiAutomation().executeShellCommand("settings put secure show_ime_with_hard_keyboard 1"))) {
            while (done.read() >= 0) { }
        }
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-small-tap")) {
            h = hand;
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("small tap", 0.86f, 0.16f, 500, 3500);
            StateWalkMaskHand.picture(p, "small", StateWalkMaskHand.RED, 0.5f, 0.5f, 0.2f, 5, 500, 3500);
            h.open(p);
            TextOverlayItem small = h.item("small");
            taps("picture", small);
            h.letGo();
            // Its middle, and a large title's, is out of the handles' reach.
            Look.main(() -> small.setSizeFraction(0.6f));
            doubleTap("large-picture", small, false);
            doubleTap("large-picture-late", small, true);
            h.letGo();
            Look.main(() -> h.project().getTimeline().removeTextOverlay(small));
            TextOverlayItem title = t.addTitle(500, "river");
            taps("title", title);
            h.letGo();
            Look.main(() -> { title.setSizeFraction(0.35f); title.setText("river"); });
            doubleTap("large-title", title, false);
            h.end();
        }
    }
}
