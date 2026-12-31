package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.ImageView;

import com.fadcam.ui.dialogkit.DialogJoybot;
import com.fadcam.ui.dialogkit.JoyDialogCard;
import com.fadcam.ui.library.SheetDrawable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import cc.joycreator.textlab.LookQuiet;

/**
 * SCRATCH, not to land: a measurement of what the open Text pop-up costs the words. One way of having the pop-up after the other, each
 * set from the outside just before the button is pressed, on a new drawing each time; the log says when what was done, how often the
 * pop-up was drawn meanwhile, what the threads were at and which of them took the processor.
 *
 * <p>Ways: "asis"; or any of these joined by +: "bot" (Joybot not there, so he asks for no pictures), "back" (nothing done to what is
 * behind: no blur where there is one, no dimming), "quiet" (the marked look's picture stands still, no other one is made), "kept" (the
 * card as one ready picture), "anew" (the card painted anew each time).</p>
 */
abstract class PopSlow extends JoyBrushLooks {
    private static final String HOLD = "popslow";
    private static final String[] PHASE = {"until the picture is drawn", "until the words are shaped", "until they are on the layer", "until the pop-up goes", "until they are seen", "after"};
    private static final int WIDE = 100, TALL = 100;

    private volatile int phase;
    private final Map<String, List<long[]>> all = new TreeMap<>();

    // ---- the pop-up --------------------------------------------------------------------------------

    private static View popup() {
        for (View w : WindowInspector.getGlobalWindowViews()) if (find(w, v -> v instanceof JoyDialogCard) != null && find(w, v -> v.getId() == android.R.id.button1) != null) return w;
        return null;
    }

    private static int windows() { return WindowInspector.getGlobalWindowViews().size(); }

    private static void sheets(View v, java.util.function.Consumer<SheetDrawable> does) {
        if (v instanceof ImageView) {
            Drawable d = ((ImageView) v).getDrawable();
            if (d instanceof SheetDrawable) does.accept((SheetDrawable) d);
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) sheets(((ViewGroup) v).getChildAt(i), does);
    }

    private void set(View window, String way) {
        List<String> of = java.util.Arrays.asList(way.split("\\+"));
        LookQuiet.hold(HOLD, of.contains("quiet"));
        Emu.ins().runOnMainSync(() -> {
            View card = find(window, v -> v instanceof JoyDialogCard);
            if (of.contains("bot")) find(window, v -> v instanceof DialogJoybot).setVisibility(View.INVISIBLE);
            if (of.contains("quiet")) sheets(window, SheetDrawable::stop);
            if (of.contains("kept")) card.setLayerType(View.LAYER_TYPE_HARDWARE, null);
            if (of.contains("anew")) card.setLayerType(View.LAYER_TYPE_NONE, null);
            if (of.contains("back")) {
                WindowManager.LayoutParams p = (WindowManager.LayoutParams) window.getLayoutParams();
                p.flags &= ~(WindowManager.LayoutParams.FLAG_DIM_BEHIND | WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
                p.dimAmount = 0;
                jb.getWindowManager().updateViewLayout(window, p);
            }
            WindowManager.LayoutParams p = (WindowManager.LayoutParams) window.getLayoutParams();
            boolean bot = find(window, v -> v instanceof DialogJoybot).getVisibility() == View.VISIBLE;
            say("  set " + way + ": Joybot " + (bot ? "there" : "not there") + ", dimmed behind " + ((p.flags & WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0)
                    + ", blurred behind " + ((p.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0) + ", card solid " + ((JoyDialogCard) card).isSolid() + ", card's layer " + card.getLayerType());
        });
    }

    private void say(String s) {
        log.append(s).append('\n');
        Log.i(Emu.TAG, "POPSLOW " + s);
    }

    // ---- threads -----------------------------------------------------------------------------------

    /** Processor time of the app's threads so far by name (their numbers left out), in hundredths of a second. */
    private static Map<String, Long> cpu() {
        Map<String, Long> m = new HashMap<>();
        File[] all = new File("/proc/self/task").listFiles();
        if (all != null) for (File t : all) {
            try (BufferedReader r = new BufferedReader(new FileReader(new File(t, "stat")))) {
                String l = r.readLine(), name = l.substring(l.indexOf('(') + 1, l.lastIndexOf(')'));
                String[] p = l.substring(l.lastIndexOf(')') + 2).trim().split("\\s+");
                if (t.getName().equals(String.valueOf(android.os.Process.myPid()))) name = "MAIN";
                m.merge(name.replaceAll("[0-9]+", "#"), Long.parseLong(p[11]) + Long.parseLong(p[12]), Long::sum);
            } catch (Exception gone) { /* a thread that ended */ }
        }
        return m;
    }

    private static String top(Map<String, Long> a, Map<String, Long> b, long ms) {
        List<Map.Entry<String, Long>> d = new ArrayList<>();
        long sum = 0;
        for (Map.Entry<String, Long> e : b.entrySet()) {
            long n = e.getValue() - a.getOrDefault(e.getKey(), 0L);
            if (n <= 0) continue;
            sum += n;
            d.add(new java.util.AbstractMap.SimpleEntry<>(e.getKey(), n));
        }
        d.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
        StringBuilder s = new StringBuilder(String.format(Locale.ROOT, "%.2f cores (", sum * 10.0 / Math.max(1, ms)));
        for (int i = 0; i < Math.min(6, d.size()); i++) s.append(i == 0 ? "" : ", ").append(d.get(i).getKey()).append(' ').append(d.get(i).getValue() * 10).append(" ms");
        return s.append(')').toString();
    }

    /** What the main thread, the drawing's thread and the words' thread are at, looked at every 60 ms. */
    private final class Watch extends Thread {
        volatile boolean on = true;
        final List<Map<String, Integer>> at = new ArrayList<>();
        final int[] looks = new int[PHASE.length];

        Watch() { super("popslow-watch"); for (String p : PHASE) at.add(new HashMap<>()); setDaemon(true); }

        @Override public void run() {
            Thread[] ts = new Thread[400];
            ThreadGroup g = Thread.currentThread().getThreadGroup();
            while (g.getParent() != null) g = g.getParent();
            while (on) {
                int p = phase, n = g.enumerate(ts, true);
                looks[p]++;
                for (int i = 0; i < n; i++) {
                    String name = ts[i].getName();
                    boolean main = ts[i] == android.os.Looper.getMainLooper().getThread();
                    if (!main && !name.startsWith("GLThread") && !name.equals("jb-words")) continue;
                    String w = where(ts[i].getStackTrace());
                    if (w != null) at.get(p).merge((main ? "main" : name.startsWith("GL") ? "GL" : name) + " " + w, 1, Integer::sum);
                }
                SystemClock.sleep(60);
            }
        }

        private String where(StackTraceElement[] s) {
            if (s.length == 0) return null;
            String top = brief(s[0]);
            if (top.equals("MessageQueue.nativePollOnce") || top.equals("Object.wait") || top.equals("Unsafe.park") || top.equals("Thread.sleep")) return null;
            for (StackTraceElement e : s) if (e.getClassName().contains("joycreator") || e.getClassName().contains("fadcam")) return top + " in " + brief(e);
            for (StackTraceElement e : s) if (e.getMethodName().equals("performTraversals") || e.getMethodName().equals("doDie") || e.getMethodName().equals("guardedRun")) return top + " in " + brief(e);
            return top;
        }

        private String brief(StackTraceElement e) { return e.getClassName().substring(e.getClassName().lastIndexOf('.') + 1) + "." + e.getMethodName(); }

        String said(int p) {
            List<Map.Entry<String, Integer>> d = new ArrayList<>(at.get(p).entrySet());
            d.sort((x, y) -> y.getValue() - x.getValue());
            StringBuilder s = new StringBuilder(looks[p] + " looks: ");
            for (int i = 0; i < Math.min(7, d.size()); i++) s.append(i == 0 ? "" : "; ").append(d.get(i).getValue()).append("x ").append(d.get(i).getKey());
            return s.toString();
        }
    }

    // ---- the screen --------------------------------------------------------------------------------

    private static int[] middle() {
        Bitmap b = Emu.screen();
        int[] c = new int[WIDE * TALL];
        if (b == null) return c;
        for (int i = 0; i < c.length; i++) c[i] = b.getPixel((int) (b.getWidth() * (.22 + .54 * (i % WIDE) / WIDE)), (int) (b.getHeight() * (.3 + .4 * (i / WIDE) / TALL)));
        b.recycle();
        return c;
    }

    private static int off(int[] a, int[] b) {
        int n = 0;
        for (int i = 0; i < a.length; i++) if (apart(a[i], b[i]) > 24) n++;
        return n;
    }

    // ---- one press ---------------------------------------------------------------------------------

    /** The button pressed with the pop-up set {@code way}; everything until the words stand on the screen. */
    private void once(String what, String way, String button, boolean look, int[] before) throws Exception {
        String was = kept();
        View window = popup();
        if (window == null) throw new AssertionError("no pop-up");
        set(window, way);
        Emu.sleep(2500);
        View cancel = find(window, v -> v.getId() == android.R.id.button2);
        @SuppressWarnings("unchecked") Set<String> held = (Set<String>) field(LookQuiet.class, "HELD").get(null);
        int[] draws = new int[PHASE.length];
        ViewTreeObserver.OnDrawListener on = () -> draws[phase]++;
        Emu.ins().runOnMainSync(() -> window.getViewTreeObserver().addOnDrawListener(on));
        int open = windows();
        List<Map<String, Long>> cpu = new ArrayList<>();
        long[] at = new long[PHASE.length + 1];
        phase = 0;
        cpu.add(cpu());
        Watch watch = new Watch();
        watch.start();
        android.view.accessibility.AccessibilityNodeInfo n = Emu.find("=" + button, 10_000);
        if (n == null) throw new AssertionError("no " + button);
        while (!n.isClickable()) n = n.getParent();
        long from = at[0] = SystemClock.uptimeMillis();
        n.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
        boolean drew = false;
        while (phase < 4 && SystemClock.uptimeMillis() - from < 240_000) {
            boolean draws1 = held.contains("joybrush"), shaped = !cancel.isEnabled(), there = shaped && !was.equals(kept()), gone = windows() < open;
            drew |= draws1;
            int now = gone ? 4 : there ? 3 : shaped ? 2 : look ? (drew && !draws1 ? 1 : 0) : 1;
            if (now > phase) {
                long t = SystemClock.uptimeMillis();
                for (int i = phase + 1; i <= now; i++) at[i] = t;
                Map<String, Long> c = cpu();
                while (cpu.size() <= now) cpu.add(c);
                phase = now;
            }
            SystemClock.sleep(40);                                                         // (looked at every 10 ms this took half a core for itself)
        }
        if (phase < 4) throw new AssertionError(what + ": the words did not come, at " + PHASE[phase]);
        boolean came = until(5000, () -> !was.equals(kept()));
        // the screen, until it has stood still: the first look at it that is as the last one is when the words were seen
        List<int[]> seen = new ArrayList<>();
        List<Long> when = new ArrayList<>();
        long end = at[4] + 25_000;
        while (SystemClock.uptimeMillis() < end) {
            int[] m = middle();
            when.add(SystemClock.uptimeMillis());
            seen.add(m);
            int k = seen.size();
            if (when.get(k - 1) - at[4] > 7000 && off(m, seen.get(k - 2)) < 5 && off(m, before) > 60) break;
            SystemClock.sleep(30);
        }
        int[] last = seen.get(seen.size() - 1);
        int most = Math.max(10, off(last, before) / 20), first = seen.size() - 1;
        while (first > 0 && off(seen.get(first - 1), last) <= most) first--;
        at[5] = when.get(first);
        phase = 5;
        watch.on = false;
        LookQuiet.hold(HOLD, false);
        boolean there = came && off(last, before) > 60;
        long[] t = {at[1] - from, at[2] - from, at[3] - from, at[4] - from, at[5] - from, at[4] - at[3], at[5] - at[3], at[3] - at[2]};
        say(String.format(Locale.ROOT, "TIME %s %s [%s]: picture %d, shaped %d, on the layer %d, pop-up gone %d, seen %d ms after the press; shaping took %d, shaped to layer %d, layer to gone %d, gone to seen %d, layer to seen %d%s",
                what, button, way, t[0], t[1], t[2], t[3], t[4], t[1] - t[0], t[7], t[5], t[4] - t[3], t[6], there ? "" : " (THE WORDS ARE NOT THERE)"));
        for (int p = look ? 0 : 1; p < 4; p++) {
            long ms = at[p + 1] - at[p];
            if (ms < 30) continue;
            say(String.format(Locale.ROOT, "  %s, %d ms: the pop-up drawn %.1f times a second; %s; %s", PHASE[p], ms, draws[p] * 1000.0 / ms, top(cpu.get(p), cpu.get(p + 1), ms), watch.said(p)));
        }
        if (there) all.computeIfAbsent(what + " " + button + " [" + way + "]", k -> new ArrayList<>()).add(t);
        check(there, what + " " + button + " [" + way + "] put the words there");
    }

    /** The app's own graphics threads rest: the page and the looks' little pictures are drawn. */
    private void rest() {
        long from = SystemClock.uptimeMillis();
        int idle = 0;
        while (SystemClock.uptimeMillis() - from < 120_000) {
            Map<String, Long> a = cpu();
            Emu.sleep(3000);
            Map<String, Long> b = cpu();
            long n = 0;
            for (Map.Entry<String, Long> e : b.entrySet()) if (e.getKey().startsWith("GLThread") || e.getKey().startsWith("vislab")) n += e.getValue() - a.getOrDefault(e.getKey(), 0L);
            idle = n < 10 ? idle + 1 : 0;
            if (idle == 2) break;
        }
        say("  rested after " + (SystemClock.uptimeMillis() - from) + " ms");
    }

    /** The parts of the mend named in {@code way} on, the others off: 1 Joybot's box, 2 the marked look still, 3 the colours in blocks. */
    private void mends(String way) throws Exception {
        List<String> of = java.util.Arrays.asList(way.split("\\+"));
        com.fadcam.ui.dialogkit.DialogStage.scratchOn = of.contains("1");
        cc.joycreator.textlab.LookChipRow.scratchOn = of.contains("2");
        Class.forName("cc.joycreator.joybrush.androidkit.SampleBlocks").getField("scratchOn").setBoolean(null, of.contains("3"));
        say("mends on: box " + of.contains("1") + ", still " + of.contains("2") + ", blocks " + of.contains("3"));
    }

    /** Place on a new drawing and then Change, the pop-up set this way both times. {@code look} null: plain letters. */
    void both(String way, String look, String one, String two) throws Exception {
        step(way, () -> {
            String what = look == null ? "PLAIN" : "LOOK";
            mends(way);
            newDrawing(getClass().getSimpleName());
            Emu.sleep(3000);
            int[] empty = middle();
            again(one);
            if (look != null) {
                Emu.clickText("TitleScreen look", 15_000);
                Emu.clickText("=" + look, 60_000);
            }
            rest();
            once(what, way, "Place", look != null, empty);
            still();
            if (seen("Done: let go of the selection") != null) letGo();
            int[] placed = middle();
            again(two);
            rest();
            once(what, way, "Change", look != null, placed);
            shot(way + "-" + SystemClock.uptimeMillis() / 1000);
        });
    }

    /** What each way took, every time and in the middle. */
    void sum() {
        say("SUM of " + getClass().getSimpleName() + ", ms, the middle one and (each): shaping | shaped to layer | press to layer | layer to gone | layer to seen | press to seen");
        for (Map.Entry<String, List<long[]>> e : all.entrySet()) {
            StringBuilder s = new StringBuilder("SUM " + e.getKey() + ":");
            for (int k = 0; k < 6; k++) {
                List<Long> v = new ArrayList<>();
                for (long[] t : e.getValue()) v.add(k == 0 ? t[1] - t[0] : k == 1 ? t[7] : k == 2 ? t[2] : k == 3 ? t[5] : k == 4 ? t[6] : t[4]);
                List<Long> o = new ArrayList<>(v);
                java.util.Collections.sort(o);
                s.append(k == 0 ? " " : " | ").append((o.get((o.size() - 1) / 2) + o.get(o.size() / 2)) / 2).append(' ').append(v.toString().replace('[', '(').replace(']', ')'));
            }
            say(s.toString());
        }
        end();
    }
}
