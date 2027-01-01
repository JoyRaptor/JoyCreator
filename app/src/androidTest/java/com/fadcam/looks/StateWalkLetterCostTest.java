package com.fadcam.looks;

import android.app.Dialog;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.FrameMetrics;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.TextOverlayItem;
import com.fadcam.ui.faditor.overlay.TextOverlayLayer;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MEASURE (STU-lettercost): what the app's main thread works for one letter typed into a title, by the name of each call, beside one letter
 * in a bare text field of the same app. The letter comes as a keyboard on the screen sends it, with no key events. Numbers only.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkLetterCostTest {
    private static final int WARM = 3, LETTERS = 12;
    /** How long the main thread is listened to after each letter. */
    private static final long AFTER = 600;
    private static final String[] PHASES = {"input", "animation", "measure and layout", "draw"};
    private static final int[] PHASE = {FrameMetrics.INPUT_HANDLING_DURATION, FrameMetrics.ANIMATION_DURATION, FrameMetrics.LAYOUT_MEASURE_DURATION, FrameMetrics.DRAW_DURATION};

    /** What each part took, letter by letter, in ms. */
    private final Map<String, List<Double>> told = new LinkedHashMap<>();
    private final Map<String, Double> now = new LinkedHashMap<>();

    private synchronized void add(String part, double ms) { now.merge(part, ms, Double::sum); }

    private synchronized void next(boolean counts) {
        if (counts) for (Map.Entry<String, Double> e : now.entrySet()) told.computeIfAbsent(e.getKey(), k -> new ArrayList<>()).add(e.getValue());
        now.clear();
    }

    private static double middle(List<Double> of) {
        List<Double> s = new ArrayList<>(of);
        Collections.sort(s);
        return s.isEmpty() ? 0 : s.get(s.size() / 2);
    }

    private void tell(StateWalkMaskHand h, String name) {
        for (Map.Entry<String, List<Double>> e : told.entrySet())
            h.look.info(String.format(Locale.ROOT, "%s | %s: middle %.2f ms, longest %.2f, of %d", name, e.getKey(), middle(e.getValue()), Collections.max(e.getValue()), e.getValue().size()));
        told.clear();
    }

    private void timed(String part, Runnable r) {
        long from = System.nanoTime();
        r.run();
        add(part, (System.nanoTime() - from) / 1e6);
    }

    /** All the main thread does, and the parts of each frame of {@code window}, while open. */
    private final class Ear implements AutoCloseable {
        final Window window;
        final HandlerThread beside = new HandlerThread("letter-cost");
        final Window.OnFrameMetricsAvailableListener frames = (w, m, dropped) -> {
            for (int i = 0; i < PHASE.length; i++) add("frame, " + PHASES[i], m.getMetric(PHASE[i]) / 1e6);
            add("frames", 1);
        };
        long since;

        Ear(Window w) {
            window = w;
            beside.start();
            Look.main(() -> {
                window.addOnFrameMetricsAvailableListener(frames, new Handler(beside.getLooper()));
                Looper.getMainLooper().setMessageLogging(line -> {
                    if (line.startsWith(">")) since = System.nanoTime();
                    else if (since != 0) add("the main thread, all", (System.nanoTime() - since) / 1e6);
                });
            });
        }

        @Override public void close() {
            Look.main(() -> {
                Looper.getMainLooper().setMessageLogging(null);
                window.removeOnFrameMetricsAvailableListener(frames);
            });
            beside.quitSafely();
        }
    }

    /** Types into {@code e} at {@code at} (-1: the end), and tells what it took; before that, what as long a time without a letter takes. */
    private void type(StateWalkMaskHand h, String name, Window w, EditText e, int at) {
        try (Ear ear = new Ear(w)) {
            for (int i = 0; i < 6; i++) {
                Look.sleep(AFTER);
                next(i > 0);
            }
            tell(h, name + ", no letter");
            InputConnection[] keys = new InputConnection[1];
            Look.main(() -> {
                keys[0] = e.onCreateInputConnection(new EditorInfo());
                e.setSelection(at < 0 ? e.length() : at);
            });
            Look.sleep(1000);
            int had = e.length();
            next(false);
            for (int i = 0; i < WARM + LETTERS; i++) {
                // Else the letter takes the place of the word the keyboard is still at.
                Look.main(() -> keys[0].finishComposingText());
                Look.main(() -> timed("the letter, all calls and the field's own work", () -> keys[0].commitText("a", 1)));
                Look.sleep(AFTER);
                next(i >= WARM);
            }
            tell(h, name);
            h.look.step(name.replaceAll("[^a-z0-9]+", "-"), () -> {
                if (e.length() != had + WARM + LETTERS) throw new AssertionError("NOT TRIED: " + (e.length() - had) + " letters came in");
            });
        }
    }

    private static Method method(Object of, String name, Class<?>... with) throws Exception {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, with);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) { }
        }
        throw new NoSuchMethodException(name);
    }

    private static Runnable calls(Object of, Method m, Object... with) {
        return () -> {
            try { m.invoke(of, with); } catch (ReflectiveOperationException e) { throw new AssertionError(m.getName(), e); }
        };
    }

    /** What the editor's own host does for a letter (FaditorEditorActivity.offerTitleTyping), call by call in its order, each timed. */
    private TextOverlayLayer.TextEditingHost timedHost(StateWalkMaskHand h, TextOverlayItem o, TextOverlayLayer.TextEditingHost own) throws Exception {
        Object session = Look.get(h.a, "textSession");
        Field start = session.getClass().getDeclaredField("selStart"), end = session.getClass().getDeclaredField("selEnd");
        start.setAccessible(true);
        end.setAccessible(true);
        Runnable save = calls(h.a, method(h.a, "scheduleAutoSave")), chips = (Runnable) Look.get(session, "refresh"),
                preview = calls(h.a, method(h.a, "refreshOverlayPreview")), timeline = calls(h.a, method(h.a, "syncTimelineOverlays"));
        return new TextOverlayLayer.TextEditingHost() {
            @Override public void onBeforeTextChanged(int at, int before, int count) { timed("0 the styled parts move", () -> own.onBeforeTextChanged(at, before, count)); }
            @Override public void onAfterTextChanged(@NonNull String text) {
                timed("1 the words are set", () -> o.setText(text));
                timed("2 scheduleAutoSave", save);
                try {
                    start.setInt(session, Math.min(start.getInt(session), text.length()));
                    end.setInt(session, Math.min(end.getInt(session), text.length()));
                } catch (IllegalAccessException e) { throw new AssertionError(e); }
                timed("3 the drawer's buttons (session.refresh)", chips);
                timed("4 refreshOverlayPreview", preview);
                timed("5 syncTimelineOverlays", timeline);
            }
            @Override public void onSelectionChanged(int from, int to) { timed("6 the cursor has moved", () -> own.onSelectionChanged(from, to)); }
        };
    }

    private static boolean ours(StackTraceElement e) { return e.getClassName().startsWith("com.fadcam.") || e.getClassName().startsWith("cc.joycreator."); }

    private static String name(StackTraceElement e) { return e.getClassName().substring(e.getClassName().lastIndexOf('.') + 1) + "." + e.getMethodName() + ":" + e.getLineNumber(); }

    /** The editor's own road, looked at from beside every few ms: in which of our methods the main thread is found. */
    private void looks(StateWalkMaskHand h, String name, EditText e) {
        Map<String, Integer> seen = new HashMap<>();
        int[] all = {0, 0};
        boolean[] over = {false};
        Thread main = Looper.getMainLooper().getThread();
        Thread eye = new Thread(() -> {
            while (!over[0]) {
                StackTraceElement[] s = main.getStackTrace();
                all[0]++;
                boolean idle = false;
                for (int i = 0; i < Math.min(3, s.length); i++) idle |= s[i].getMethodName().equals("nativePollOnce");
                if (!idle) {
                    all[1]++;
                    StringBuilder road = new StringBuilder();
                    int n = 0;
                    for (int i = s.length - 1; i >= 0 && n < 4; i--) {
                        String m = s[i].getMethodName();
                        if (m.equals("performMeasure") || m.equals("performLayout") || m.equals("performDraw")) road.append(m).append(" > ");
                        else if (ours(s[i]) && !s[i].getClassName().contains(".looks.")) { road.append(name(s[i])).append(" > "); n++; }
                    }
                    if (n == 0) road.append("Android: ").append(s.length == 0 ? "" : name(s[0]));
                    seen.merge(road.toString(), 1, Integer::sum);
                }
                SystemClock.sleep(3);
            }
        });
        InputConnection[] keys = new InputConnection[1];
        Look.main(() -> {
            keys[0] = e.onCreateInputConnection(new EditorInfo());
            e.setSelection(e.length());
        });
        eye.start();
        for (int i = 0; i < 20; i++) {
            Look.main(() -> { keys[0].finishComposingText(); keys[0].commitText("a", 1); });
            Look.sleep(AFTER);
        }
        over[0] = true;
        try { eye.join(5000); } catch (InterruptedException ex) { throw new AssertionError(ex); }
        h.look.info(name + " | 20 letters, looked at " + all[0] + " times, at work " + all[1]);
        List<Map.Entry<String, Integer>> most = new ArrayList<>(seen.entrySet());
        most.sort((x, y) -> y.getValue() - x.getValue());
        for (int i = 0; i < Math.min(30, most.size()); i++) h.look.info(name + " | " + most.get(i).getValue() + " " + most.get(i).getKey());
    }

    /** What the next frame does for the letter, each call alone. */
    private void after(StateWalkMaskHand h, String name) throws Exception {
        long at = Math.max(0L, (Long) Look.get(h.a, "lastPlayheadAbsoluteMs"));
        Runnable picture = calls(h.a, method(h.a, "syncAdjustmentPreview", long.class), at), tiles = calls(h.a, method(h.a, "refreshToolTiles")), rows = calls(h.a, method(h.a, "refreshOpenDrawerRows"));
        for (int i = 0; i < WARM + LETTERS; i++) {
            Look.main(() -> {
                timed("7 next frame: syncAdjustmentPreview", picture);
                timed("8 next frame: refreshToolTiles", tiles);
                timed("9 next frame: refreshOpenDrawerRows", rows);
            });
            Look.sleep(200);
            next(i >= WARM);
        }
        tell(h, name);
    }

    private static String words(int n) {
        StringBuilder b = new StringBuilder("Hill lane");
        while (b.length() < n) b.append(" The Wide River Runs");
        return b.toString();
    }

    private void bare(StateWalkMaskHand h, int n) {
        EditText[] e = new EditText[1];
        Dialog[] d = new Dialog[1];
        Look.main(() -> {
            e[0] = new EditText(h.a);
            e[0].setText(words(n));
            d[0] = new Dialog(h.a);
            d[0].setContentView(e[0], new ViewGroup.LayoutParams(800, 800));
            d[0].show();
            e[0].requestFocus();
        });
        Look.sleep(1500);
        type(h, "bare field, " + n + " letters", d[0].getWindow(), e[0], -1);
        Look.main(d[0]::dismiss);
        Look.sleep(1000);
    }

    private void title(boolean long_) throws Exception {
        String name = long_ ? "title, 500 small capitals" : "title, short";
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-letter-cost-" + (long_ ? "long" : "short"))) {
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            FaditorProject p = StateWalkTitleHand.films("letter cost " + long_, 0.86f, 0.18f, 500, 5500);
            t.f.ownFilms();
            h.open(p);
            Look.sleep(2000);
            bare(h, long_ ? 500 : 9);
            TextOverlayItem o = t.addTitle(500, "Hill lane");
            if (long_) {
                Look.main(() -> {
                    o.setText(words(500));
                    o.setSizeFraction(0.035f);
                    o.setWrapEm(24f);
                    o.setTextCase(TextOverlayItem.CASE_SMALL_CAPS);
                });
                Look.call(h.a, "refreshOverlayPreview");
                Look.sleep(1500);
            }
            h.playhead(600);
            t.drawer(o, 0.5f, 0.5f, "Text");
            Look.sleep(1500);
            h.touchPicture(0.5f, 0.5f);
            Look.sleep(2500);
            Object layer = Look.get(h.a, "overlayLayer");
            EditText e = (EditText) Look.get(layer, "textEditor");
            if (e == null) throw new AssertionError("NOT TRIED: no words to type in");
            looks(h, name + ", at the end", e);
            Field host = layer.getClass().getDeclaredField("textHost");
            host.setAccessible(true);
            TextOverlayLayer.TextEditingHost own = (TextOverlayLayer.TextEditingHost) host.get(layer), timed = timedHost(h, o, own);
            Look.main(() -> {
                try { host.set(layer, timed); } catch (IllegalAccessException x) { throw new AssertionError(x); }
            });
            type(h, name + ", at the end", h.a.getWindow(), e, -1);
            if (long_) type(h, name + ", in the middle", h.a.getWindow(), e, 250);
            Look.main(() -> {
                try { host.set(layer, own); } catch (IllegalAccessException x) { throw new AssertionError(x); }
            });
            after(h, name);
            h.look.shot("at-the-end");
            h.end();
        }
    }

    @Test public void aShortTitle() throws Exception { title(false); }

    @Test public void fiveHundredLetters() throws Exception { title(true); }
}