package cc.joycreator.avatar.emu;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.lobby.JoybotFilm;
import com.fadcam.ui.library.SheetDrawable;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import cc.joycreator.textlab.LookQuiet;
import cc.joycreator.textlab.StudioTextLab;
import cc.joycreator.textlab.TextLookShelf;
import cc.joycreator.textlab.TitleLook;

/**
 * Joybot asks for a new picture at every screen refresh, and Android then draws the pop-up's whole window. The card under him must
 * not be painted anew for that: with JoyBrush's Text pop-up open and the marked look's little picture playing, the pop-up must be
 * drawn clearly more often than it is when its card is painted anew each time (which this test sets from the outside, turn about,
 * so that a slow or a busy machine is measured against itself). And he himself must move exactly as he does then.
 */
@RunWith(AndroidJUnit4.class)
public class PopupCardCostTest extends JoyBrushLooks {
    private static final int SECONDS = 12;
    /** How much more often, at the least. What the emulator gives without any difference is about 1.0 (0.9 to 1.1). */
    private static final double MORE = 1.15;
    /** His hover: once to and fro, once up and down, in seconds (JoybotBody's figure eight). */
    private static final double SWAY = 5.2, BOB = 2.9;

    private PopupCards pop;
    private Object film;

    /** What was seen of one way of drawing the card, over all its turns. */
    private static final class Seen {
        int draws, played, poses;
        double seconds;
        final List<double[]> pose = new ArrayList<>();      // when (s), x, y (dp), turn, wide, tall, size, which drawing
        final List<Long> looks = new ArrayList<>();
        /** Processor time in seconds: the whole app, its main thread, its RenderThread, and Android's own surfaceflinger. */
        final double[] busy = new double[4];
        double rate() { return draws / seconds; }

        /** In shares of one core, and what one picture costs: a phone draws at its full rate either way, so there the cost of one picture is what counts. */
        String cost() {
            return String.format(Locale.ROOT, "%.1f draws a second; of one core: the app %.0f %%, its main thread %.0f %%, RenderThread %.0f %%, surfaceflinger %.0f %%; for one picture: the app %.1f ms, main thread %.1f ms, RenderThread %.1f ms",
                    rate(), 100 * busy[0] / seconds, 100 * busy[1] / seconds, 100 * busy[2] / seconds, 100 * busy[3] / seconds, 1000 * busy[0] / draws, 1000 * busy[1] / draws, 1000 * busy[2] / draws);
        }    }

    @Test
    public void theCardIsNotPaintedAnewForJoybot() throws Exception {
        Assume.assumeTrue("SKIPPED: needs Android 10", android.os.Build.VERSION.SDK_INT >= 29);
        newDrawing("popup-card-cost");
        bubble();
        press("Text: type words");
        bubble();
        type("Joy");
        Emu.clickText("TitleScreen look", 15_000);
        pop = PopupCards.open(30_000);
        if (pop == null || pop.bot == null) throw new AssertionError("the Text pop-up with Joybot did not come up");
        log.append("the card in this app: ").append(PopupCards.said(pop.own)).append('\n');
        check(until(270_000, () -> playing() != null), "the marked look's own little picture plays");
        rest();
        shot("1-open");
        film = get(pop.bot.bot(), "film");
        check(film != null, "Joybot plays his act");

        Seen app = new Seen(), anew = new Seen(), kept = new Seen();
        warm();
        for (int round = 1; round <= 3; round++) for (int i = 0; i < 3; i++) {     // (each way is first, second and third once)
            int way = (i + round - 1) % 3;
            if (way == 0) turn(app, pop.own, "as the app has it", round);
            else if (way == 1) turn(anew, View.LAYER_TYPE_NONE, "painted anew", round);
            else turn(kept, View.LAYER_TYPE_HARDWARE, "kept as one picture (set by the test)", round);
        }
        String rates = String.format(Locale.ROOT, "%.1f draws a second in the app, %.1f with the card painted anew, %.1f with it kept by the test", app.rate(), anew.rate(), kept.rate());
        log.append("COST in the app: ").append(app.cost()).append("\nCOST painted anew: ").append(anew.cost()).append("\nCOST kept by the test: ").append(kept.cost()).append('\n');
        check(app.rate() >= anew.rate() * MORE, String.format(Locale.ROOT, "the pop-up is drawn at least %.2f times as often as with its card painted anew: %.2f times (%s)", MORE, app.rate() / anew.rate(), rates));
        check(app.played > 5 && anew.played > 5, "the marked look's picture went on playing: " + app.played + " and " + anew.played + " steps");

        step("Joybot moves as he does with the card painted anew", () -> motion(app, anew));
        step("and is seen to on the screen", () -> { strip(pop.own, "joybot-app"); strip(View.LAYER_TYPE_NONE, "joybot-anew"); });
        step("one look's picture", () -> {
            for (int round = 0; round < 2; round++) {
                pop.drawn(pop.own);
                app.looks.add(look());
                pop.drawn(View.LAYER_TYPE_NONE);
                anew.looks.add(look());
            }
            String said = "ONE LOOK'S PICTURE, ms: in the app " + app.looks + ", with the card painted anew " + anew.looks;
            log.append(said).append('\n');
            android.util.Log.i(Emu.TAG, said);
        });
        pop.drawn(pop.own);
        shot("2-end");
        Emu.clickText("=Cancel", 5000);
        end();
    }

    /** Android's own "Viewing full screen" bubble lies over the pop-up on newer emulators and takes what is typed. */
    private static void bubble() {
        if (Emu.find("Viewing full screen", 4000) != null) Emu.clickText("=Got it", 3000);
    }

    /** Uncounted turns, five at the most, until the app is busy with little but its pictures: what it does after opening would be counted in. */
    private void warm() throws Exception {
        for (int i = 1; i <= 5; i++) {
            Seen s = new Seen();
            turn(s, pop.own, "not counted", 0);
            if ((s.busy[0] - s.busy[2]) / s.seconds < .25) return;
        }
        log.append("the app is still busy with other things\n");
    }

    // ---- the draws ---------------------------------------------------------------------------------

    private void turn(Seen s, int layer, String what, int round) throws Exception {
        pop.drawn(layer);
        Emu.sleep(2500);
        Field[] f = new Field[6];
        Object bp = get(film, "bp");
        String[] names = {"x", "y", "rot", "sx", "sy", "scale"};
        for (int i = 0; i < 6; i++) f[i] = field(bp.getClass(), names[i]);
        JoybotFilm act = (JoybotFilm) get(film, "f");
        SheetDrawable sheet = playing();
        Field frame = field(SheetDrawable.class, "frame");
        int[] draws = {0}, played = {0}, was = {-1};
        long[] last = {0};
        List<double[]> pose = new ArrayList<>();
        // (called as a picture begins: what he then holds is his pose of the picture before)
        ViewTreeObserver.OnDrawListener on = () -> {
            draws[0]++;
            try {
                if (last[0] > 0) {
                    double[] p = new double[8];
                    p[0] = last[0] / 1000.0;
                    for (int i = 0; i < 6; i++) p[i + 1] = f[i].getFloat(bp);
                    p[7] = act.shownFrame();
                    pose.add(p);
                }
                if (sheet != null) {
                    int now = frame.getInt(sheet);
                    if (was[0] >= 0 && now != was[0]) played[0]++;
                    was[0] = now;
                }
            } catch (IllegalAccessException e) { throw new AssertionError(e); }
            last[0] = SystemClock.uptimeMillis();
        };
        String flinger = Emu.shell("pidof surfaceflinger").trim();
        double[] before = cores(flinger);
        long from = SystemClock.uptimeMillis();
        Emu.ins().runOnMainSync(() -> pop.window.getViewTreeObserver().addOnDrawListener(on));
        Emu.sleep(SECONDS * 1000L);
        Emu.ins().runOnMainSync(() -> pop.window.getViewTreeObserver().removeOnDrawListener(on));
        double secs = (SystemClock.uptimeMillis() - from) / 1000.0;
        double[] after = cores(flinger);
        for (int i = 0; i < 4; i++) s.busy[i] += after[i] - before[i];
        s.draws += draws[0];
        s.seconds += secs;
        s.played += played[0];
        for (int i = 1; i < pose.size(); i++) if (!java.util.Arrays.equals(tail(pose.get(i)), tail(pose.get(i - 1)))) s.poses++;
        s.pose.addAll(pose);
        log.append(String.format(Locale.ROOT, "DRAWS round %d, %s: %.1f a second; the app %.2f s of processor in %.1f s, main thread %.2f, RenderThread %.2f, surfaceflinger %.2f; the look's picture took %d steps\n",
                round, what, draws[0] / secs, after[0] - before[0], secs, after[1] - before[1], after[2] - before[2], after[3] - before[3], played[0]));
        android.util.Log.i(Emu.TAG, "round " + round + " " + what + " " + draws[0]);
    }

    private static double[] tail(double[] p) { return java.util.Arrays.copyOfRange(p, 1, 7); }

    /** The marked look's picture while it plays on the screen, or null. */
    private SheetDrawable playing() {
        SheetDrawable[] d = {null};
        Emu.ins().runOnMainSync(() -> find(pop.window, v -> {
            Drawable is = v instanceof ImageView && v.isShown() ? ((ImageView) v).getDrawable() : null;
            if (!(is instanceof SheetDrawable) || !((SheetDrawable) is).isRunning() || !v.getGlobalVisibleRect(new Rect())) return false;
            d[0] = (SheetDrawable) is;
            return true;
        }));
        return d[0];
    }

    /** Waits, a minute at the most, until JoyBrush's page and the other little pictures are drawn: they would be counted in. */
    private void rest() {
        long from = SystemClock.uptimeMillis();
        while (SystemClock.uptimeMillis() - from < 60_000) {
            long was = busy();
            Emu.sleep(3000);
            if (busy() - was < 10) break;
        }
        log.append("the graphics threads rest after ").append(SystemClock.uptimeMillis() - from).append(" ms\n");
    }

    /** Processor seconds so far: this app, its main thread, its RenderThread, surfaceflinger. */
    private static double[] cores(String flinger) {
        double main = 0, render = 0;
        File[] all = new File("/proc/self/task").listFiles();
        if (all != null) for (File t : all) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new File(t, "stat")))) {
                String l = r.readLine();
                if (t.getName().equals(String.valueOf(android.os.Process.myPid()))) main += seconds(l);
                else if (l.contains("(RenderThread)")) render += seconds(l);
            } catch (Exception gone) { /* a thread that ended */ }
        }
        double sf = 0;
        try { sf = seconds(Emu.shell("cat /proc/" + flinger + "/stat")); } catch (RuntimeException e) { /* not told here */ }
        return new double[]{android.os.Process.getElapsedCpuTime() / 1000.0, main, render, sf};
    }

    private static double seconds(String stat) {
        String[] p = stat.substring(stat.lastIndexOf(')') + 2).trim().split("\\s+");
        return (Long.parseLong(p[11]) + Long.parseLong(p[12])) / 100.0;
    }

    /** Processor time of the app's own graphics threads, in hundredths of a second. */
    private static long busy() {
        long sum = 0;
        File[] all = new File("/proc/self/task").listFiles();
        if (all != null) for (File t : all) {
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(new File(t, "stat")))) {
                String l = r.readLine(), name = l.substring(l.indexOf('(') + 1, l.lastIndexOf(')'));
                if (!name.startsWith("GLThread") && !name.toLowerCase(Locale.ROOT).contains("textlab")) continue;
                String[] p = l.substring(l.lastIndexOf(')') + 2).trim().split("\\s+");
                sum += Long.parseLong(p[11]) + Long.parseLong(p[12]);
            } catch (Exception gone) { /* a thread that ended */ }
        }
        return sum;
    }

    // ---- Joybot ------------------------------------------------------------------------------------

    private void motion(Seen app, Seen anew) throws Exception {
        for (View v : new View[]{(View) pop.bot.getParent(), pop.bot, pop.bot.bot()}) check(!((ViewGroup) v).getClipChildren(), v.getClass().getSimpleName() + " gives him no box to be cut off by");
        check(pop.bot.getLayerType() == View.LAYER_TYPE_NONE && pop.bot.bot().getLayerType() == View.LAYER_TYPE_NONE, "he himself is drawn anew each time");
        check(pop.bot.isShown() && pop.bot.getAlpha() == 1f && pop.bot.getScaleX() == 1f, "he is there in full");
        for (Seen s : new Seen[]{app, anew}) check(s.poses >= .95 * (s.pose.size() - 2), (s == app ? "in the app" : "painted anew") + ": every picture shows him somewhere new (" + s.poses + " of " + s.pose.size() + ")");
        double[] ax = hover(app, 1, SWAY), bx = hover(anew, 1, SWAY), ay = hover(app, 2, BOB), by = hover(anew, 2, BOB), ar = hover(app, 3, SWAY), br = hover(anew, 3, SWAY);
        same("to and fro (dp)", ax, bx, .5);
        same("up and down (dp)", ay, by, .6);
        same("his lean (degrees)", ar, br, .6);
        double fa = changes(app), fb = changes(anew);
        check(fa > .3 && fb > .3, String.format(Locale.ROOT, "his drawings change: %.1f and %.1f times a second", fa, fb));
    }

    /** The hover found in his poses: how far, at which moment of the clock, and round what middle (least squares). */
    private static double[] hover(Seen s, int of, double period) {
        double[][] m = new double[3][4];
        for (double[] p : s.pose) {
            double t = 2 * Math.PI * p[0] / period;
            double[] k = {Math.sin(t), Math.cos(t), 1};
            for (int i = 0; i < 3; i++) { for (int j = 0; j < 3; j++) m[i][j] += k[i] * k[j]; m[i][3] += k[i] * p[of]; }
        }
        for (int i = 0; i < 3; i++) for (int r = 0; r < 3; r++) if (r != i) {
            double q = m[r][i] / m[i][i];
            for (int j = 0; j < 4; j++) m[r][j] -= q * m[i][j];
        }
        return new double[]{m[0][3] / m[0][0], m[1][3] / m[1][1], m[2][3] / m[2][2]};
    }

    private void same(String what, double[] a, double[] b, double by) {
        double far = Math.hypot(a[0], a[1]), off = Math.hypot(a[0] - b[0], a[1] - b[1]);
        check(far > .5 && off <= by && Math.abs(a[2] - b[2]) <= by, String.format(Locale.ROOT,
                "%s: the same hover on the same clock: %.2f far round %.2f in the app, %.2f round %.2f painted anew, apart by %.2f at the most", what, far, a[2], Math.hypot(b[0], b[1]), b[2], off));
    }

    private static double changes(Seen s) {
        int n = 0;
        for (int i = 1; i < s.pose.size(); i++) if (s.pose.get(i)[7] != s.pose.get(i - 1)[7]) n++;
        return n / s.seconds;
    }

    /** Six looks at the screen, one after the other: he is somewhere else in each. */
    private void strip(int layer, String name) throws Exception {
        pop.drawn(layer);
        Emu.sleep(2500);
        Bitmap[] all = new Bitmap[6];
        for (int i = 0; i < all.length; i++) { all[i] = PopupCards.screen(); Emu.sleep(400); }
        Rect his = pop.botPlace(.25f);
        Bitmap s = PopupCards.strip(all, his);
        Emu.save(s, new File(out, name + ".png"));
        int w = s.getWidth() / all.length, least = Integer.MAX_VALUE;
        for (int i = 1; i < all.length; i++) {
            int n = 0;
            for (int y = 0; y < s.getHeight(); y += 2) for (int x = 0; x < w; x += 2) if (apart(s.getPixel(i * w + x, y), s.getPixel((i - 1) * w + x, y)) > 24) n++;
            least = Math.min(least, n * 1000 / (w * s.getHeight() / 4));
        }
        check(least > 5, name + ": he moves on the screen from each look to the next (at least " + least + " of 1000 places changed)");
    }

    // ---- a look ------------------------------------------------------------------------------------

    /** One look's picture as Place asks for it, the other little pictures waiting as they then do. */
    private long look() throws Exception {
        String key = "asset:textlab/looks/gold-crown.text.json";
        JSONObject is = TextLookShelf.load(app, key);
        TitleLook t = TitleLook.of(key, "Gold Crown", is.toString());
        t.light = TitleLook.STILL;
        LookQuiet.hold("popup-card-cost", true);
        try {
            Emu.sleep(2000);
            long from = SystemClock.uptimeMillis();
            StudioTextLab.Frame f = StudioTextLab.get(app).renderBlocking("joybrush:text", t, "Joy", t.settledMs("Joy", 3000), 160, 100_000, null);
            long ms = SystemClock.uptimeMillis() - from;
            Emu.sleep(22_000);                                                // (the renderer lets go after 20 s: every turn starts it anew)
            return f == null ? -ms : ms;
        } finally {
            LookQuiet.hold("popup-card-cost", false);
        }
    }
}