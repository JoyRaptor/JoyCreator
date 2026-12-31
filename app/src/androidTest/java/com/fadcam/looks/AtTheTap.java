package com.fadcam.looks;

import android.app.Activity;
import android.graphics.Rect;
import android.os.ParcelFileDescriptor;
import android.view.View;
import android.view.ViewGroup;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyBanner;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Who gets a tap: a picture just before it, and by Android's own list (the one it hands touches out by, other apps' windows and the
 * phone's bars too) every window in sight that lies on that point, topmost first. The app's own views alone cannot tell this.
 */
final class AtTheTap {
    private static final Pattern NAME = Pattern.compile("name='([^']*)'"), REACH = Pattern.compile("touchableRegion=(\\S+)"),
            BOX = Pattern.compile("\\[(-?\\d+),(-?\\d+)\\]\\[(-?\\d+),(-?\\d+)\\]");

    private AtTheTap() { }

    /** Told in the log and photographed; nothing is changed or waited for. The first window told is the one that gets the tap. */
    static void tell(Look look, Activity a, View button) throws Exception {
        Rect r = Look.placeNow(button);
        int x = r.centerX(), y = r.centerY();
        look.shot("at-the-tap");
        StringBuilder all = new StringBuilder();
        int n = 0;
        for (String line : windows()) {
            Matcher name = NAME.matcher(line), reach = REACH.matcher(line);
            if (!name.find() || !reach.find()) continue;
            all.append("\n    ").append(line);
            Matcher box = BOX.matcher(reach.group(1));
            boolean on = false;
            while (box.find()) on |= new Rect(at(box, 1), at(box, 2), at(box, 3), at(box, 4)).contains(x, y);
            if (on) look.info("at the tap " + x + "," + y + ", window " + ++n + ": " + name.group(1) + (line.contains("NOT_TOUCHABLE") ? " (lets touches through)" : "") + " reach " + reach.group(1));
        }
        if (n == 0) look.info("at the tap " + x + "," + y + ": no window found in Android's list");
        look.info("all windows in sight:" + all);
        StringBuilder own = new StringBuilder();
        Look.main(() -> {
            List<View> roots = Look.roots();
            for (int i = roots.size() - 1; i >= 0; i--) {
                View root = roots.get(i), v = deepest(root, x, y);
                own.append("\n    ").append(root.getClass().getSimpleName()).append(root.hasWindowFocus() ? " (has the focus)" : "").append(' ').append(Look.place(root).toShortString()).append(": ").append(v == null ? "nothing there" : name(v));
            }
            View page = a.findViewById(R.id.export_progress_overlay);
            own.append("\n    the export's page is ").append(page != null && page.isShown() ? "in front" : "away").append(", a notice is ").append(JoyBanner.showing() == null ? "not up" : "up, " + Look.place(JoyBanner.showing()).toShortString());
        });
        look.info("the app's own views there, newest window first:" + own);
    }

    /**
     * Beside a walk, until that Studio is gone: each moment a window (the phone's bars too) comes, goes or changes the place it takes
     * touches in, and each moment the app is told the bars are there or not. It only looks, about twice a second, and touches nothing.
     */
    static void watch(Look look, Activity a) {
        Thread t = new Thread(() -> {
            String was = "";
            while (!a.isDestroyed()) {
                try {
                    StringBuilder s = new StringBuilder();
                    for (String line : windows()) {
                        Matcher name = NAME.matcher(line), reach = REACH.matcher(line);
                        if (name.find() && reach.find()) s.append("\n    ").append(name.group(1)).append(line.contains("NOT_TOUCHABLE") ? " (lets touches through) " : " ").append(reach.group(1));
                    }
                    Look.main(() -> {
                        for (View r : Look.roots()) {
                            WindowInsetsCompat i = ViewCompat.getRootWindowInsets(r);
                            s.append("\n    told to ").append(r.getClass().getSimpleName()).append(r.hasWindowFocus() ? " (focus)" : "").append(": clock ").append(i == null ? "?" : i.isVisible(WindowInsetsCompat.Type.statusBars()))
                                    .append(", buttons ").append(i == null ? "?" : i.isVisible(WindowInsetsCompat.Type.navigationBars())).append(", asks ").append(Integer.toHexString(r.getWindowSystemUiVisibility()));
                        }
                        View page = a.findViewById(R.id.export_progress_overlay);
                        s.append("\n    the export's page ").append(page != null && page.isShown() ? "in front" : "away");
                    });
                    String is = s.toString();
                    if (!is.equals(was)) look.info("WATCH" + is);
                    was = is;
                    Thread.sleep(400);
                } catch (Exception e) {
                    look.info("WATCH stopped: " + e);
                    return;
                }
            }
        }, "bars-watch");
        t.setDaemon(true);
        t.start();
    }

    /** Android's own lines for the windows in sight, topmost first. */
    private static List<String> windows() throws Exception {
        List<String> out = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new ParcelFileDescriptor.AutoCloseInputStream(
                Look.ins().getUiAutomation().executeShellCommand("dumpsys input"))))) {
            for (String line; (line = in.readLine()) != null; ) if (line.contains("visible=true") && line.contains("touchableRegion=")) out.add(line.trim());
        }
        return out;
    }

    private static int at(Matcher m, int g) { return Integer.parseInt(m.group(g)); }

    private static View deepest(View v, int x, int y) {
        if (v.getVisibility() != View.VISIBLE || !Look.place(v).contains(x, y)) return null;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View hit = deepest(g.getChildAt(i), x, y);
                if (hit != null) return hit;
            }
        }
        return v;
    }

    private static String name(View v) {
        String id = "no id";
        try { if (v.getId() != View.NO_ID) id = v.getResources().getResourceEntryName(v.getId()); } catch (android.content.res.Resources.NotFoundException e) { id = "id " + v.getId(); }
        return v.getClass().getSimpleName() + " " + id + " " + Look.place(v).toShortString();
    }
}
