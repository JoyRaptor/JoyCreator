package com.fadcam.ui.faditor.sprite;

import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.Collection;
import java.util.function.Consumer;

/**
 * DEBUG ONLY. What the SpriteLab bench reads from a live SpriteLab without changing it: its fields (by reflection, the
 * screen keeps them private), the preview's pixels as they are on screen (PixelCopy), and a strip of the bench with no
 * control in it where a real swipe can start without pressing anything.
 */
final class LabPeek {
    private LabPeek() {}

    static Object field(SpriteSheetEditorActivity lab, String name) {
        try {
            java.lang.reflect.Field f = SpriteSheetEditorActivity.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(lab);
        } catch (Exception e) {
            return null;
        }
    }

    /** The pane showing: "slice", "play", "clips" or "out" ("?" when it cannot be read). */
    static String pane(SpriteSheetEditorActivity lab) {
        Object o = field(lab, "labSection");
        return o instanceof String ? (String) o : "?";
    }

    /** The pinned onion frame of the sheet held on screen (-1 none, -2 unreadable). */
    static int anchor(SpriteSheetEditorActivity lab) {
        Object o = field(lab, "sheet");
        return o instanceof SpriteSheet ? ((SpriteSheet) o).getOnionAnchor() : -2;
    }

    /** How many Undo presses the screen holds (-1 unreadable). */
    static int undoDepth(SpriteSheetEditorActivity lab) {
        Object o = field(lab, "undoStack");
        return o instanceof Collection ? ((Collection<?>) o).size() : -1;
    }

    /** The frame the preview shows (the roll's current cell; -1 unreadable). */
    static int rollAt(SpriteSheetEditorActivity lab) {
        Object o = field(lab, "labCur");
        return o instanceof Integer ? (Integer) o : -1;
    }

    static View preview(SpriteSheetEditorActivity lab) {
        Object o = field(lab, "preview");
        return o instanceof View ? (View) o : null;
    }

    static View benchScroll(SpriteSheetEditorActivity lab) {
        Object o = field(lab, "benchScroll");
        return o instanceof View ? (View) o : null;
    }

    /** The part of the view on screen, in window pixels, or null when none of it is. */
    static Rect visible(View v) {
        Rect r = new Rect();
        return v != null && v.getGlobalVisibleRect(r) && !r.isEmpty() ? r : null;
    }

    /** The window's own top-left on the screen (window pixels plus this are screen pixels, what `input` uses). */
    static int[] windowOrigin(SpriteSheetEditorActivity lab) {
        int[] at = new int[2];
        lab.getWindow().getDecorView().getLocationOnScreen(at);
        return at;
    }

    /**
     * The window's pixels inside {@code r} as the screen shows them (null on failure or before Android 8). The answer
     * comes back on the main thread.
     */
    static void copy(SpriteSheetEditorActivity lab, Rect r, Consumer<int[]> done) {
        Handler main = new Handler(Looper.getMainLooper());
        if (r != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) copyNow(lab, r, done, main);
        else main.post(() -> done.accept(null));
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private static void copyNow(SpriteSheetEditorActivity lab, Rect r, Consumer<int[]> done, Handler main) {
        Bitmap b = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888);
        PixelCopy.request(lab.getWindow(), r, b, result -> {
            int[] px = null;
            if (result == PixelCopy.SUCCESS) {
                px = new int[b.getWidth() * b.getHeight()];
                b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
            }
            b.recycle();
            done.accept(px);
        }, main);
    }

    /**
     * The tallest strip across the bench (window pixels: {top, bottom}) that no control covers, so a swipe along its
     * middle starts on nothing a finger could press or drag. Null when there is none at least 4 pixels tall.
     */
    static int[] quietBand(View bench) {
        Rect box = visible(bench);
        if (box == null) return null;
        boolean[] busy = new boolean[box.height()];
        if (bench instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) bench;
            for (int i = 0; i < g.getChildCount(); i++) mark(g.getChildAt(i), box, busy);
        }
        int bestTop = -1, bestLen = 0, runTop = -1;
        for (int y = 2; y <= busy.length - 2; y++) {
            boolean free = y < busy.length - 2 && !busy[y];
            if (free && runTop < 0) runTop = y;
            if (!free && runTop >= 0) {
                if (y - runTop > bestLen) { bestLen = y - runTop; bestTop = runTop; }
                runTop = -1;
            }
        }
        return bestLen >= 4 ? new int[]{box.top + bestTop, box.top + bestTop + bestLen} : null;
    }

    /** Mark the rows of every control under {@code v}: anything pressable, typable, sideways-scrolling or custom drawn. */
    private static void mark(View v, Rect box, boolean[] busy) {
        if (!v.isShown()) return;
        boolean control = v.isClickable() || v.isLongClickable() || v instanceof EditText || v instanceof HorizontalScrollView
                || !(v instanceof ViewGroup) && v.getClass() != TextView.class && v.getClass() != ImageView.class
                && v.getClass() != View.class;
        if (control) {
            Rect r = visible(v);
            if (r == null) return;
            for (int y = Math.max(r.top, box.top); y < Math.min(r.bottom, box.bottom); y++) busy[y - box.top] = true;
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) mark(g.getChildAt(i), box, busy);
        }
    }
}
