package cc.joycreator.avatar.emu;

import android.graphics.Rect;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * JB-boardicon: two Animation boards side by side, the first near the tool strip. Opened again neither is selected, and each has its
 * icon: never under the strip or the layer column, never on the other board; a tap on it opens its frames. Strip left and right, column
 * shut and open, the phone upright and lying.
 */
@RunWith(AndroidJUnit4.class)
public class JoyBrushBoardIconTest extends JoyBrushWalkHand {
    private List<Object> boards() throws Exception {
        List<Object> all = new ArrayList<>();
        for (Object b : (Iterable<?>) call(call(get(jb, "canvas"), "getBoardDocument"), "getBoards"))
            if (String.valueOf(call(b, "getKind")).equals("ANIMATION")) all.add(b);
        return all;
    }

    private View icon(Object board) throws Exception {
        String words = call(board, "getName") + ", animation board.";
        return seen(v -> String.valueOf(v.getContentDescription()).startsWith(words));
    }

    private static Rect place(View v) {
        int[] at = new int[2];
        Rect r = new Rect();
        Emu.ins().runOnMainSync(() -> { v.getLocationOnScreen(at); r.set(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight()); });
        return r;
    }

    /** Where a board lies on the screen. */
    private Rect onScreen(Object board) throws Exception {
        Object r = call(board, "getRect"), view = call(get(jb, "canvas"), "getView");
        float x = ((Number) call(r, "getX")).floatValue(), y = ((Number) call(r, "getY")).floatValue();
        kotlin.Pair<?, ?> a = (kotlin.Pair<?, ?>) call(view, "docToScreen", x, y),
            b = (kotlin.Pair<?, ?>) call(view, "docToScreen", x + ((Number) call(r, "getW")).floatValue(), y + ((Number) call(r, "getH")).floatValue());
        return new Rect(Math.round((Float) a.getFirst()), Math.round((Float) a.getSecond()), Math.round((Float) b.getFirst()), Math.round((Float) b.getSecond()));
    }

    /** Each board has its icon in a free place. */
    private void icons(String shot, String when) throws Exception {
        still();
        shot(shot);
        float d = jb.getResources().getDisplayMetrics().density;
        for (Object b : boards()) {
            String who = when + ", \"" + call(b, "getName") + "\"";
            View v = icon(b);
            check(v != null, who + " has its icon");
            if (v == null) continue;
            Rect touch = place(v);                                                          // (40 dp to touch, 18 dp to see)
            Rect r = new Rect(touch.centerX() - Math.round(9 * d), touch.centerY() - Math.round(9 * d), touch.centerX() + Math.round(9 * d), touch.centerY() + Math.round(9 * d));
            check(new Rect(0, 0, screenBox().width(), screenBox().height()).contains(r), who + ": on the screen, " + r);
            for (String field : new String[]{"strip", "column"}) {
                View over = (View) get(jb, field);
                if (over.isShown() && over.getAlpha() > 0) check(!Rect.intersects(place(over), r), who + ": not under the " + field + " " + place(over) + ", " + r);
            }
            for (Object o : boards()) check(!Rect.intersects(onScreen(o), r), who + ": not on \"" + call(o, "getName") + "\" " + onScreen(o) + ", " + r);
        }
    }

    private void board(double x0, double y0, double x1, double y1) {
        press("Tools — ");
        press("=Animation board");
        drag(x0, y0, x1, y1);
        Emu.clickText("=Apply", 10_000);
        Emu.sleep(5000);
    }

    @Test
    public void everyBoardKeepsItsIcon() throws Exception {
        newDrawing("jb-board-icon");
        step("two Animation boards", () -> {
            colour(ROSE);                                                                   // (the strip is wider with recent colours)
            board(.25, .32, .5, .55);
            board(.58, .32, .83, .55);
            check(boards().size() == 2, "there are two: " + boards().size());
            shot("1-made");
        });
        step("left and opened again", () -> {
            leaveAndReopen();
            icons("2-reopened", "opened again");
        });
        step("a tap on the first one's icon", () -> {
            View v = icon(boards().get(0));
            if (v == null) throw new AssertionError("there is no icon to tap");
            Emu.tap(v);
            Emu.sleep(3000);
            shot("3-opened");
            check(seen("Frame 1.") != null, "opens its frames");
            press(call(boards().get(0), "getName") + ", animation board.");
            check(seen("Frame 1.") == null, "and one more lets go of it");
        });
        step("the layer column open", () -> {
            layers(true);
            shot("4-column");
            for (Object b : boards()) {                                                     // (beside the column a board may have no free place at all)
                View v = icon(b);
                log.append(call(b, "getName")).append(v == null ? " has no icon beside the open column\n" : " has its icon\n");
                View c = (View) get(jb, "column");
                float d = jb.getResources().getDisplayMetrics().density;
                if (v != null) { Rect t = place(v); t.inset(Math.round(11 * d), Math.round(11 * d)); check(!Rect.intersects(place(c), t), "never under the column: " + t + ", " + place(c)); }
            }
            layers(false);
        });
        step("the strip at the right", () -> {
            Rect s = place((View) get(jb, "strip"));
            double w = screenBox().width(), h = screenBox().height(), x = (s.left + 22 * jb.getResources().getDisplayMetrics().density) / w, y = (s.top + 11 * jb.getResources().getDisplayMetrics().density) / h;
            drag(x, y, .96, y);
            check(place((View) get(jb, "strip")).left > w / 2, "the strip is at the right: " + place((View) get(jb, "strip")));
            icons("5-strip-right", "strip at the right");
        });
        step("the phone lying", () -> {
            Emu.ins().getUiAutomation().setRotation(android.app.UiAutomation.ROTATION_FREEZE_90);
            try {
                check(until(15_000, () -> screenBox().width() > screenBox().height()), "the phone lies");
                Emu.sleep(4000);
                icons("6-lying", "lying");
            } finally {
                Emu.ins().getUiAutomation().setRotation(android.app.UiAutomation.ROTATION_FREEZE_0);
                Emu.sleep(4000);
            }
        });
        end();
    }
}