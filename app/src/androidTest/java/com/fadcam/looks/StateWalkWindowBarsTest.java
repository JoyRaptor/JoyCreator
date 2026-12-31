package com.fadcam.looks;

import android.view.View;
import android.view.WindowInsets;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * STATE walk, Studio fills the screen: Android's clock and buttons stay away while a window of Studio's own is open, and after it.
 * They lay over the top bar and the tool row under "Export failed" (12-31).
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkWindowBarsTest {
    @Test public void noBarsOverStudio() throws Exception {
        try (StateWalkMaskHand h = new StateWalkMaskHand("walk-window-bars")) {
            h.open(StateWalkMaskHand.film("window bars", 1000));
            h.letGo();
            h.look.step("studio-alone", () -> none(h, "studio-alone"));
            h.look.step("export-failed", () -> {
                Look.call(h.a, "exportUiOnError", "Your project is safe.", null);
                window(h, "export-failed", h.look.want(Look.app().getString(R.string.studio_ui_close), 8000));
            });
            h.look.step("rename", () -> {
                h.look.tap(h.a.findViewById(R.id.editor_title));
                window(h, "rename", h.look.want(Look.app().getString(R.string.studio_ui_cancel), 8000));
            });
            h.look.step("export", () -> {
                h.look.tap(h.a.findViewById(R.id.btn_export));
                h.look.want("Export now", 15_000);
                window(h, "export", h.look.want(Look.app().getString(android.R.string.cancel), 8000));
            });
            h.look.step("film-shape-sheet", () -> {
                Look.call(h.a, "showCanvasPicker");
                window(h, "film-shape-sheet", null);
            });
            h.end();
        }
    }

    /** The bars with the window open, then closed ({@code close} null: by Back). Both are looked at before either is judged. */
    private static void window(StateWalkMaskHand h, String name, View close) throws Exception {
        Look.sleep(2500);
        List<String> wrong = new ArrayList<>(bars(h, name + "-open"));
        if (close != null) h.look.tap(close); else Look.back();
        Look.sleep(2500);
        wrong.addAll(bars(h, name + "-closed"));
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }

    private static void none(StateWalkMaskHand h, String name) throws Exception {
        List<String> wrong = bars(h, name);
        if (!wrong.isEmpty()) throw new AssertionError(wrong.toString());
    }

    private static List<String> bars(StateWalkMaskHand h, String name) throws Exception {
        List<String> up = new ArrayList<>();
        int[] windows = {0};
        Look.main(() -> {
            for (View r : Look.roots()) {
                windows[0]++;
                WindowInsets in = r.getRootWindowInsets();
                if (in == null) continue;
                if (in.isVisible(WindowInsets.Type.statusBars())) up.add(name + ": the clock's bar is up");
                if (in.isVisible(WindowInsets.Type.navigationBars())) up.add(name + ": the buttons' bar is up");
            }
        });
        h.look.info(name + ": " + windows[0] + " window(s), " + (up.isEmpty() ? "no bars" : String.valueOf(up)));
        h.look.shot(name);
        return up;
    }
}
