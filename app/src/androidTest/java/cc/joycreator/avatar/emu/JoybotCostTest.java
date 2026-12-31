package cc.joycreator.avatar.emu;

import android.os.Build;
import android.os.Process;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.dialogkit.DialogJoybot;
import com.fadcam.ui.dialogkit.JoyDialogCard;

import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

import cc.joycreator.textlab.LookQuiet;
import cc.joycreator.textlab.StudioTextLab;
import cc.joycreator.textlab.TextLookShelf;
import cc.joycreator.textlab.TitleLook;

/**
 * Measures only: what Joybot's pop-up costs to draw while JoyBrush's Text pop-up is open. Each case changes one thing from the
 * outside (the app is as it is), counts the window's draws and the processor time of every thread for ten seconds, and then
 * times the picture of one look.
 */
@RunWith(AndroidJUnit4.class)
public class JoybotCostTest extends JoyBrushLooks {
    private static final int SECONDS = 10;
    private View window, wall;
    private DialogJoybot bot;
    private WindowManager.LayoutParams lp;

    @Test
    public void cost() throws Exception {
        newDrawing("joybot-cost");
        press("Text: type words");
        Emu.clickText("TitleScreen look", 15_000);
        Emu.sleep(3000);
        LookQuiet.hold("why", true);                    // (the little pictures wait: they are not what is measured)
        try {
            Emu.sleep(60_000);
            ui(() -> {
                for (View w : WindowInspector.getGlobalWindowViews()) if (find(w, DialogJoybot.class) != null) { window = w; bot = (DialogJoybot) find(w, DialogJoybot.class); }
                lp = (WindowManager.LayoutParams) window.getLayoutParams();
                ViewGroup card = (ViewGroup) find(window, JoyDialogCard.class);
                wall = card.getChildAt(1);              // (glass, wall, content)
            });
            facts();
            float dim = lp.dimAmount;
            measure("1 as it is");
            ui(() -> bot.setVisibility(View.INVISIBLE));
            measure("2 Joybot out of sight");
            ui(() -> bot.setVisibility(View.VISIBLE));
            ui(() -> clip(true));
            measure("3 Joybot's drawing kept inside his own box");
            ui(() -> clip(false));
            ui(() -> wall.setVisibility(View.INVISIBLE));
            measure("4 the card's painted wall out of sight");
            ui(() -> wall.setVisibility(View.VISIBLE));
            ui(() -> { lp.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND; relay(); });
            measure("5 the screen behind not dimmed");
            ui(() -> { lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND; lp.dimAmount = dim; relay(); });
            if (Build.VERSION.SDK_INT >= 31 && (lp.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0) {
                ui(() -> { lp.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND; relay(); });
                measure("6 the screen behind not blurred");
                ui(() -> { lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND; relay(); });
                View glass = ((ViewGroup) ((ViewGroup) wall.getParent()).getChildAt(0)).getChildAt(0);
                ui(() -> glass.setRenderEffect(null));
                measure("7 the card's glass not blurred");
            }
            measure("8 as it is, once more");
        } finally {
            LookQuiet.hold("why", false);
            Files.write(new File(out, "log.txt").toPath(), log.toString().getBytes("UTF-8"));
        }
        shot("end");
    }

    private void relay() { window.getContext().getSystemService(WindowManager.class).updateViewLayout(window, lp); }

    /** The views that ask for every frame are inside these two; Android takes a view that may draw outside its box as "the whole window". */
    private void clip(boolean on) { bot.setClipChildren(on); bot.bot().setClipChildren(on); }

    private void facts() throws Exception {
        View film = (View) get(bot.bot(), "film");
        Object f = get(film, "f");
        android.graphics.Bitmap sheet = (android.graphics.Bitmap) get(f, "sheet");
        int[] at = new int[2];
        bot.getLocationInWindow(at);
        android.opengl.EGLDisplay e = android.opengl.EGL14.eglGetDisplay(0);
        String ext = String.valueOf(android.opengl.EGL14.eglQueryString(e, android.opengl.EGL14.EGL_EXTENSIONS));
        say(String.format(Locale.US, "Android API %d, %d processors, %.1f Hz; window %d x %d px, dim %.2f, blur behind %b; Joybot's box %d x %d at %d,%d; the card's wall %d x %d; his sheet %d x %d (%s), a drawing in it %.0f x %.0f; partial redraw: EGL_KHR_partial_update %b, EGL_EXT_buffer_age %b, hardware %b",
                Build.VERSION.SDK_INT, Runtime.getRuntime().availableProcessors(), window.getDisplay().getRefreshRate(), window.getWidth(), window.getHeight(), lp.dimAmount,
                Build.VERSION.SDK_INT >= 31 && (lp.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0, bot.getWidth(), bot.getHeight(), at[0], at[1], wall.getWidth(), wall.getHeight(),
                sheet.getWidth(), sheet.getHeight(), sheet.getConfig(), ((Number) call(f, "cellWidth")).floatValue(), ((Number) call(f, "cellHeight")).floatValue(),
                ext.contains("EGL_KHR_partial_update"), ext.contains("EGL_EXT_buffer_age"), window.isHardwareAccelerated()));
        shot("start");
    }

    private void measure(String what) throws Exception {
        Emu.sleep(4000);
        final int[] draws = {0};
        final Map<String, Integer> who = new TreeMap<>();
        ViewTreeObserver.OnDrawListener on = () -> draws[0]++;
        ViewTreeObserver.OnPreDrawListener pre = () -> { asked(window, who); return true; };
        String pkg = app.getPackageName();
        Emu.shell("dumpsys gfxinfo " + pkg + " reset");
        ui(() -> { window.getViewTreeObserver().addOnDrawListener(on); window.getViewTreeObserver().addOnPreDrawListener(pre); });
        String sf = Emu.shell("pidof surfaceflinger").trim();
        Map<String, Long> before = threads();
        long own = Process.getElapsedCpuTime(), sys = ticks("/proc/" + sf + "/stat"), from = android.os.SystemClock.uptimeMillis();
        Emu.sleep(SECONDS * 1000L);
        double s = (android.os.SystemClock.uptimeMillis() - from) / 1000.0;
        own = Process.getElapsedCpuTime() - own;
        sys = (ticks("/proc/" + sf + "/stat") - sys) * 10;
        Map<String, Long> after = threads();
        ui(() -> { window.getViewTreeObserver().removeOnDrawListener(on); window.getViewTreeObserver().removeOnPreDrawListener(pre); });
        String g = Emu.shell("dumpsys gfxinfo " + pkg);
        StringBuilder b = new StringBuilder(String.format(Locale.US, "COST %s: %.1f draws a second; processors in use: app %.2f, surfaceflinger %.2f", what, draws[0] / s, own / s / 1000, sys / s / 1000));
        for (String l : g.split("\n")) if (l.trim().matches("(Total frames rendered|Janky frames|50th percentile|90th percentile|50th gpu percentile|90th gpu percentile):.*")) b.append("; ").append(l.trim());
        b.append("\n    threads:");
        List<Map.Entry<String, Long>> top = new ArrayList<>();
        for (Map.Entry<String, Long> e : after.entrySet()) { e.setValue(e.getValue() - before.getOrDefault(e.getKey(), 0L)); top.add(e); }
        top.sort((x, y) -> Long.compare(y.getValue(), x.getValue()));
        for (int i = 0; i < Math.min(8, top.size()); i++) b.append(String.format(Locale.US, " %s %.2f;", top.get(i).getKey(), top.get(i).getValue() * 10 / s / 1000));
        b.append("\n    asked for by:").append(who);
        long look = look();
        b.append("\n    one look's picture: ").append(look).append(" ms");
        say(b.toString());
        Emu.sleep(25_000);                              // (the renderer lets go after 20 s: every case starts it anew)
    }

    private void say(String line) { log.append(line).append('\n'); android.util.Log.i(Emu.TAG, line); }

    private long look() throws Exception {
        String key = "asset:textlab/looks/gold-crown.text.json";
        JSONObject look = TextLookShelf.load(app, key);
        TitleLook t = TitleLook.of(key, "Gold Crown", look.toString());
        t.light = TitleLook.STILL;
        long from = android.os.SystemClock.uptimeMillis();
        StudioTextLab.Frame f = StudioTextLab.get(app).renderBlocking("joybrush:text", t, "Joy", t.settledMs("Joy", 3000), 160, 170_000, null);
        long ms = android.os.SystemClock.uptimeMillis() - from;
        return f == null ? -ms : ms;
    }

    /** Processor time of this app's threads, by name (numbers dropped), in hundredths of a second. */
    private static Map<String, Long> threads() {
        Map<String, Long> m = new TreeMap<>();
        File[] all = new File("/proc/self/task").listFiles();
        if (all != null) for (File t : all) {
            try (BufferedReader r = new BufferedReader(new FileReader(new File(t, "stat")))) {
                String l = r.readLine();
                m.merge(l.substring(l.indexOf('(') + 1, l.lastIndexOf(')')).replaceAll("[0-9]+", "#"), of(l), Long::sum);
            } catch (Exception gone) { /* a thread that ended */ }
        }
        return m;
    }

    private static long ticks(String stat) { try { return of(Emu.shell("cat " + stat)); } catch (Exception e) { return 0; } }
    private static long of(String l) { String[] p = l.substring(l.lastIndexOf(')') + 2).trim().split("\\s+"); return Long.parseLong(p[11]) + Long.parseLong(p[12]); }

    private static View find(View v, Class<?> c) {
        if (c.isInstance(v)) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View f = find(((ViewGroup) v).getChildAt(i), c); if (f != null) return f; }
        return null;
    }

    private static void asked(View v, Map<String, Integer> who) {
        if (v.getVisibility() != View.VISIBLE) return;
        boolean kid = false;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) { View k = ((ViewGroup) v).getChildAt(i); kid |= k.isDirty(); asked(k, who); }
        if (!kid && v.isDirty()) who.merge(v.getClass().getSimpleName(), 1, Integer::sum);
    }

    private static void ui(Runnable r) { Emu.ins().runOnMainSync(r); }
}