package com.fadcam.looks;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.InputType;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.EditText;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, the three boxes for a time (rows 103 and 324, and the jump by the clock): each opens the number pad, and "0:01.2"
 * touched on its keys stands in the box as that; a comma is kept and counts as a point, a letter is not taken. The jump goes there,
 * and the single frame is the one of that moment.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkTimeBoxesTest {
    private static final double SLACK = 1.5;
    private StateWalkMaskHand h;

    private EditText box(int hint) {
        String says = Look.app().getString(hint);
        return (EditText) h.look.waitFor("the box " + says, v -> v instanceof EditText && v.isShown() && says.contentEquals(String.valueOf(((EditText) v).getHint())), 8000);
    }

    private static Rect key(AccessibilityNodeInfo n, String says) {
        if (n == null) return null;
        if (says.contentEquals(String.valueOf(n.getContentDescription()))) {
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            return r;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            Rect r = key(n.getChild(i), says);
            if (r != null) return r;
        }
        return null;
    }

    /** One key of the keyboard on the screen, touched where it stands. On a busy machine the keyboard was not drawn for over 6 s (run 53028243040). */
    private static void touch(char c) {
        String says = c == ':' ? "Colon" : String.valueOf(c);
        UiAutomation ui = Look.ins().getUiAutomation();
        long until = SystemClock.uptimeMillis() + 20_000;
        do {
            for (AccessibilityWindowInfo w : ui.getWindows()) {
                Rect r = w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD ? key(w.getRoot(), says) : null;
                if (r == null) continue;
                Look.tapAt(r.exactCenterX(), r.exactCenterY());
                return;
            }
            Look.sleep(300);
        } while (SystemClock.uptimeMillis() < until);
        throw new AssertionError("the keyboard has no key \"" + says + "\"");
    }

    /**
     * The keys of {@code says}, each after the box shows the one before. Touched faster than the app answers the keyboard, they come
     * in another order in a plain box of Android's too (run 53033531672). A key that is lost or misplaced is still red.
     */
    private void type(String what, EditText e, String says) {
        for (int n = 1; n <= says.length(); n++) {
            touch(says.charAt(n - 1));
            Look.sleep(150);
            stands(what + ", key " + n, e, says.substring(0, n));
        }
    }

    private void stands(String what, EditText e, String due) {
        for (int i = 0; i < 25 && !due.contentEquals(e.getText()); i++) Look.sleep(200);       // the keyboard may be slow with its last key
        String is = e.getText().toString();
        h.look.info(what + ": the box says \"" + is + "\"");
        if (!due.equals(is)) throw new AssertionError(what + ": the box says \"" + is + "\", not \"" + due + "\"");
    }

    private static void clear(EditText e) {
        Look.main(() -> { e.setText(""); e.requestFocus(); });
        Look.sleep(500);
    }

    /** The keys of the pad, then keys sent as from a keyboard; at the end the box says {@code last}. */
    private void write(String name, EditText e, String last) throws Exception {
        Look.main(() -> e.requestRectangleOnScreen(new Rect(0, 0, e.getWidth(), e.getHeight()), true));
        Look.sleep(700);
        h.look.tap(e);
        Look.sleep(2000);
        clear(e);
        if (e.getInputType() != (InputType.TYPE_CLASS_DATETIME | InputType.TYPE_DATETIME_VARIATION_TIME)) throw new AssertionError(name + ": the box asks for keyboard " + e.getInputType());
        type(name + ", touched", e, "0:01.2");
        h.look.shot(name + "-pad");
        clear(e);
        Look.ins().sendStringSync("a0:01,2b");
        Look.sleep(800);
        stands(name + ", with a comma and letters", e, "0:01,2");
        if (last.equals("0:01,2")) return;
        clear(e);
        type(name + ", at last", e, last);
    }

    /** The sheet, or a box, that a step left standing: under it the walk's end would wait for ever, the robot beside it never rests. */
    private void away() {
        for (int i = 0; i < 6; i++) {
            View[] up = {null};
            Look.main(() -> up[0] = Look.first(v -> Look.says(v, "Export now", true) || Look.says(v, Look.app().getString(R.string.faditor_jump_to_time), true)));
            if (up[0] == null) return;
            Look.back();
            Look.sleep(1200);
        }
    }

    private void jump(StateWalkEditHand e, String name, String time, long due) throws Exception {
        away();
        h.letGo();
        h.playhead(3000);
        h.look.tap((View) Look.get(h.a, "timeCurrent"));
        EditText b = box(R.string.studio_ui_m_ss);
        write(name, b, time);
        h.look.tap(h.look.want(Look.app().getString(android.R.string.ok), 6000));
        Look.sleep(2500);
        long at = e.s.head();
        h.look.info(name + ": typed \"" + time + "\", the playhead is at " + at);
        if (Math.abs(at - due) > 40) throw new AssertionError("typed \"" + time + "\", the playhead is at " + at);
    }

    @Test public void allThree() throws Exception {
        UiAutomation ui = Look.ins().getUiAutomation();
        AccessibilityServiceInfo info = ui.getServiceInfo();
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
        ui.setServiceInfo(info);
        try (StateWalkMaskHand hand = new StateWalkMaskHand("walk-time-boxes")) {
            h = hand;
            StateWalkEditHand e = new StateWalkEditHand(h);
            StateWalkTitleHand t = new StateWalkTitleHand(h);
            e.s.ownFilms();
            h.open(StateWalkShapeHand.films("time boxes", "A4000 B2000"));
            h.look.step("1-jump-to-a-point", () -> jump(e, "1-jump", "0:01.2", 1200));
            h.look.step("2-jump-to-a-comma", () -> jump(e, "2-jump", "0:01,2", 1200));
            h.look.step("3-jump-to-seconds", () -> jump(e, "3-jump", "4.5", 4500));
            h.look.step("4-the-frame-of-that-moment", () -> {
                away();
                h.letGo();
                h.playhead(3000);
                String path = t.export("4-frame", () -> {
                    h.press(h.look.want(Look.app().getString(R.string.export_frame), 6000));
                    Look.sleep(900);
                    View label = h.look.want(Look.app().getString(R.string.export_frame_time), 6000);
                    Look.main(() -> label.requestRectangleOnScreen(new Rect(0, 0, label.getWidth(), label.getHeight() * 3), true));
                    Look.sleep(600);
                    write("4-frame", box(R.string.export_time_hint), "0:01.2");
                });
                Bitmap b = e.picture(path, "4-frame-saved");
                e.s.isDue("4-frame-saved", b, 1200, SLACK);
            });
            h.look.step("5-the-range", () -> {
                away();
                h.letGo();
                h.playhead(3000);
                t.openExport();
                View c = h.look.want("Custom", 6000);
                Look.main(() -> c.requestRectangleOnScreen(new Rect(0, 0, c.getWidth(), c.getHeight()), true));
                Look.sleep(900);
                Rect row = Look.placeNow((View) c.getParent().getParent());
                for (int i = 0; i < 4 && Look.placeNow(c).right > row.right; i++) {      // the row of chips goes on past the sheet's edge
                    Look.swipe(row.right - 0.15f * row.width(), row.exactCenterY(), row.left + 0.15f * row.width(), row.exactCenterY(), 500);
                    Look.sleep(900);
                }
                h.look.tap(c);
                Look.sleep(1000);
                EditText from = (EditText) h.look.waitFor("From", v -> v instanceof EditText && Look.says(v, "From:", false), 6000);
                write("5-from", from, "0:01,2");
                h.look.want("Exports 00:04", 5000);
                h.look.shot("5-range");
            });
            away();
            h.end();
        }
    }
}
