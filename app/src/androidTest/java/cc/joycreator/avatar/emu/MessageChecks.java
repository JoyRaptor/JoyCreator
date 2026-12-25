package cc.joycreator.avatar.emu;

import android.app.Dialog;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.inspector.WindowInspector;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;

import com.fadcam.ui.dialogkit.JoyBanner;

import org.junit.After;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * What the tests of the app's messages share, so that a slow machine is not taken for a slow app: a message stays up until
 * it has been looked at, a test waits for the message and not for a time, one that never comes is a FAIL that says
 * "not reached" (never a silent pass), and a step that breaks off closes its own sheets.
 */
abstract class MessageChecks extends EdgeChecks {
    /** Only how long a test waits before it gives up; nothing is as slow as this. */
    static final long PATIENCE = 30_000;

    FragmentActivity a;
    private final List<Dialog> sheets = new ArrayList<>();
    private final List<Step> back = new ArrayList<>();

    static final class NotReached extends AssertionError {
        NotReached(String what) { super("not reached: " + what); }
    }

    /**
     * Someone may ask Android for more time to read and to take action, and the app keeps to it: that is how a message stays
     * here for a minute. False: the app's own times.
     */
    static void stay(boolean on) {
        for (String who : new String[] {"interactive", "non_interactive"}) {
            Emu.shell("settings put secure accessibility_" + who + "_ui_timeout_ms " + (on ? 60_000 : 0));
        }
        Emu.sleep(1500);                                                       // (Android tells the app a moment later)
    }

    @After public void usualTime() { stay(false); }

    static void reach(String what, BooleanSupplier s) {
        if (!until(PATIENCE, s)) throw new NotReached(what);
    }

    /** The message that says so, once it stands still and has been drawn. */
    static ViewGroup message(String words) {
        ViewGroup[] b = {null};
        reach("the message \"" + (words.length() > 40 ? words.substring(0, 40) + "\u2026" : words) + "\"", () -> {
            Emu.ins().runOnMainSync(() -> {
                ViewGroup v = JoyBanner.showing();
                View card = v == null ? null : v.getChildAt(0);
                boolean there = card != null && v.isAttachedToWindow() && card.getHeight() > 0 && card.getAlpha() > .999f && Math.abs(card.getScaleX() - 1f) < .001f
                        && find(v, t -> t instanceof TextView && ((TextView) t).getText().toString().contains(words)) != null;
                b[0] = there ? v : null;
            });
            return b[0] != null;
        });
        Emu.sleep(400);                                                        // (laid out is not yet on the glass)
        return b[0];
    }

    /** Until the message has stood where it is, as large as it is, for a whole second. */
    static void settled() throws Exception {
        long end = System.currentTimeMillis() + PATIENCE;
        Rect was = card();
        for (long since = System.currentTimeMillis(); System.currentTimeMillis() - since < 1000; ) {
            if (System.currentTimeMillis() > end) throw new NotReached("a message that stands still");
            Emu.sleep(150);
            Rect now = card();
            if (!now.equals(was)) since = System.currentTimeMillis();
            was = now;
        }
    }

    /** Where the keyboard begins, or 0 when it is not up. */
    static int keyboardTop() {
        for (android.view.accessibility.AccessibilityWindowInfo w : Emu.ins().getUiAutomation().getWindows()) {
            if (w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            Rect r = new Rect();
            w.getBoundsInScreen(r);
            return r.top;
        }
        return 0;
    }

    /** What is seen of the message, without the empty edge its shadow falls on. */
    static Rect card() throws Exception {
        View c = message("").getChildAt(0);
        Rect r = rect(c);
        return new Rect(r.left + c.getPaddingLeft(), r.top + c.getPaddingTop(), r.right - c.getPaddingRight(), r.bottom - c.getPaddingBottom());
    }

    static Rect rect(View v) throws Exception {
        return ui(() -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        });
    }

    /** Takes the message away and waits until none is left. */
    static void hush() {
        Emu.ins().runOnMainSync(JoyBanner::cancelShowing);
        reach("no message is left", () -> messages() == 0);
    }

    static int messages() {
        int[] n = {0};
        Emu.ins().runOnMainSync(() -> {
            for (View w : WindowInspector.getGlobalWindowViews()) if (find(w, v -> v.getId() == com.fadcam.R.id.dialogkit_banner) != null) n[0]++;
        });
        return n[0];
    }

    static int windowCount() {
        int[] n = {0};
        Emu.ins().runOnMainSync(() -> n[0] = WindowInspector.getGlobalWindowViews().size());
        return n[0];
    }

    /** The bench wears the app's theme only for its sheets: it has opened one, and Back closes it. One Back at a time: a second closes the bench. */
    void bare() {
        reach("the bench's own sheet", () -> windowCount() > 1);
        Emu.sleep(800);
        for (int i = 0; i < 3 && windowCount() > 1; i++) {
            back();
            until(PATIENCE / 3, () -> windowCount() == 1);
        }
        reach("the bench with nothing open", () -> windowCount() == 1 && !a.isFinishing());
    }

    <D extends Dialog> D mine(D d) {
        sheets.add(d);
        return d;
    }

    /** What this step has changed and must be put back, also when it breaks off. */
    void after(Step s) { back.add(s); }

    @Override
    void step(String what, Step s) {
        super.step(what, s);
        try {
            List<Step> now = new ArrayList<>(back);
            back.clear();
            for (Step b : now) b.run();
            Emu.ins().runOnMainSync(() -> {
                for (Dialog d : sheets) if (d.isShowing()) d.dismiss();
                sheets.clear();
                JoyBanner.cancelShowing();
            });
            reach("no message is left", () -> messages() == 0);
        } catch (Throwable t) {
            check(false, "after " + what + " (" + t + ")");
        }
    }
}
