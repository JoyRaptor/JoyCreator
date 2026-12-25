package cc.joycreator.avatar.emu;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inspector.WindowInspector;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogBenchActivity;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SlideCodeBottomSheet;
import com.fadcam.ui.faditor.StudioDialog;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * A message said while a sheet, dialog or pop-up is open stands above it, where it is seen (12-25: "Copied" was drawn on
 * the screen behind the sheet). Read from the windows themselves, lowest first, so it builds and runs on older code too:
 * there the first rows fail. Pictures: files/avatar-emu/toast-on-top.
 */
@RunWith(AndroidJUnit4.class)
public class ToastOnTopTest extends MessageChecks {

    private int taps;

    @Test
    public void aMessageIsSeenOverWhateverIsOpen() throws Exception {
        Assume.assumeTrue("SKIPPED: needs Android 10", Build.VERSION.SDK_INT >= 29);
        Emu.turn();
        out = Emu.dir("toast-on-top");
        // the bench wears the app's theme only for its sheets: it opens one, and Back closes it
        a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "sheet_studio"));
        bare();
        check(windows().size() == 1 && Emu.resumed() == a, "(the bench stands with nothing open)");
        step("its own time", this::ownTime);
        stay(true);
        step("nothing open", this::nothingOpen);
        step("the slide code sheet", this::slideCode);
        step("touches go through", this::touches);
        step("a sheet that closes at once", this::closesAtOnce);
        step("a sheet over a message", this::sheetOverMessage);
        step("three on top of each other", this::threeDeep);
        step("a small pop-up", this::popup);
        step("the keyboard", this::keyboard);
        step("a message with a button", this::button);
        step("from the background", this::background);
        step("right to left", this::rightToLeft);
        step("the way of older Android", this::older);
        step("a private sheet", this::privateSheet);
        step("a room without the system bars", this::barsHidden);
        step("a screen that closes", this::closing);
        Assert.assertEquals(log.toString(), 0, fails);
    }

    // ---- the rows ----------------------------------------------------------------------------------

    /** Without anyone asking for more time: it comes, and goes by itself. Every other row keeps its message up until it has been looked at. */
    private void ownTime() throws Exception {
        say("Nobody waits for this");
        reach("a message at its usual time", () -> up("Nobody waits for this") != null);
        check(until(PATIENCE, () -> count() == 0), "(1) a message goes away by itself");
    }

    private void nothingOpen() throws Exception {
        say("Nothing is open");
        message("Nothing is open");
        check(up("Nothing is open") != null, "(1) with nothing open the message shows");
        check(inScreen(), "(1) and it is part of the screen itself, as ever");
        shot("1-nothing-open");
        gone("(1)");
        PopupWindow probe = ui(() -> {                                      // as KeyboardLift does, to measure the keyboard
            PopupWindow p = new PopupWindow(new View(a), 0, ViewGroup.LayoutParams.MATCH_PARENT);
            p.setFocusable(false);
            p.showAtLocation(a.getWindow().getDecorView(), Gravity.NO_GRAVITY, 0, 0);
            return p;
        });
        Emu.sleep(300);
        say("Only a probe is open");
        check(until(PATIENCE, () -> up("Only a probe is open") != null) && inScreen(), "(1) a pop-up of no width covers nothing");
        ui(() -> { probe.dismiss(); return null; });
        gone("(1)");
    }

    private void slideCode() throws Exception {
        SlideCodeBottomSheet s = SlideCodeBottomSheet.newInstance();
        s.setInitialHtml("<html><body><h1>TEST</h1></body></html>");
        ui(() -> { s.showNow(a.getSupportFragmentManager(), "code"); mine(s.requireDialog()); return null; });
        Emu.sleep(1200);
        String copy = app.getString(R.string.studio_slidecode_copy_all), said = app.getString(R.string.studio_slidecode_copied);
        View b = ui(() -> find(s.requireDialog().getWindow().getDecorView(), v -> v instanceof TextView && copy.contentEquals(((TextView) v).getText())));
        Emu.tap(b);
        check(until(PATIENCE, () -> up(said) != null), "(2) Copy all says it copied");
        check(until(PATIENCE, () -> onTop(said)), "(2) and that stands above the sheet" + order());
        message(said);
        check(ui(() -> s.requireDialog().getWindow().getDecorView().hasWindowFocus()), "(2) the sheet keeps the focus");
        shot("2-slide-code-copied");
        gone("(2)");
        check(Emu.ins().getUiAutomation().getRootInActiveWindow() != null && Emu.find(copy, 4000) != null, "(2) a screen reader still reads the sheet afterwards");
        ui(() -> { s.dismissAllowingStateLoss(); return null; });
        Emu.sleep(700);
    }

    private void touches() throws Exception {
        Dialog d = sheet("Sheet with a button", true);
        View b = d.findViewById(android.R.id.button1);
        say("The button under this still works");
        check(until(PATIENCE, () -> onTop("The button under this still works")), "(3) the message stands above the sheet");
        message("The button under this still works");
        shot("3-over-a-button");
        Rect card = where();
        int was = taps;
        float[] at = middle(b);
        check(card.contains((int) at[0], (int) at[1]) || Math.abs(card.exactCenterX() - at[0]) < 2, "(3) (the button is where the message stands: " + card + ")");
        touchAt(card.exactCenterX(), card.exactCenterY());
        check(until(PATIENCE / 3, () -> taps > was), "(3) a tap on the message reaches the button under it");
        close(d);
        gone("(3)");
    }

    private void closesAtOnce() throws Exception {
        Dialog d = sheet("Closes at once", false);
        ui(() -> { JoyToast.done(d.getContext(), "Said as it closed", JoyToast.LENGTH_LONG).show(); d.dismiss(); return null; });
        message("Said as it closed");
        check(up("Said as it closed") != null, "(4) the message outlives its sheet");
        check(inScreen(), "(4) and with nothing left open it is part of the screen again");
        shot("4-sheet-closed");
        gone("(4)");
    }

    private void sheetOverMessage() throws Exception {
        say("Said before the sheet");
        Emu.sleep(300);
        Dialog d = sheet("Opened after it", false);
        check(until(PATIENCE, () -> onTop("Said before the sheet")), "(5) a sheet that opens over a message goes under it");
        message("Said before the sheet");
        shot("5-sheet-came-after");
        close(d);
        gone("(5)");
    }

    private void threeDeep() throws Exception {
        Dialog one = sheet("The first sheet", false), two = sheet("The second sheet", false);
        say("Over all three");
        check(until(PATIENCE, () -> onTop("Over all three")), "(6) (the message is up over two sheets)" + order());
        Order seen = new Order();
        Dialog three = ui(() -> { seen.start(); Dialog q = question("A question on top"); seen.over = q.getWindow().getDecorView(); return q; });
        String opened = order();
        boolean top = until(PATIENCE, () -> onTop("Over all three"));
        String judged = order();
        reach("the question, popped up", () -> still(three));
        message("Over all three");
        shot("6-three-deep");
        ui(() -> { seen.stop(); return null; });
        check(top, "(6) the message is above two sheets and a question; as it opened" + opened + ", as judged" + judged);
        check(seen.under <= 2, "(6) and lay under it for no more than a blink: " + seen);
        close(three);
        // one that is closed before Android has put it up: nothing waits for it, and the next one still goes under
        say("Over both again");
        check(until(PATIENCE, () -> onTop("Over both again")), "(6) (the next message is up over two sheets)" + order());
        ui(() -> { Dialog q = question("Closed at once"); q.dismiss(); return null; });
        check(onTop("Over both again"), "(6) a question closed at once leaves it where it was" + order());
        Dialog next = ui(() -> question("The next question"));
        check(until(PATIENCE, () -> onTop("Over both again")), "(6) and it goes above the next one" + order());
        close(next);
        close(two);
        close(one);
        gone("(6)");
    }

    private void popup() throws Exception {
        PopupWindow p = ui(() -> {
            TextView t = new TextView(a);
            t.setText("A small pop-up");
            t.setBackgroundColor(0xFF20242C);
            t.setPadding(60, 60, 60, 60);
            PopupWindow w = new PopupWindow(t, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, true);
            w.showAtLocation(a.getWindow().getDecorView(), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 40);
            return w;
        });
        after(() -> ui(() -> { p.dismiss(); return null; }));
        Emu.sleep(500);
        say("Over a small pop-up");
        check(until(PATIENCE, () -> onTop("Over a small pop-up")), "(7) the message is above a pop-up");
        message("Over a small pop-up");
        shot("7-pop-up");
        ui(() -> { p.dismiss(); return null; });
        gone("(7)");
    }

    private void keyboard() throws Exception {
        Dialog d = sheet("Type here", false);
        EditText field = ui(() -> d.findViewById(android.R.id.edit));
        Emu.tap(field);
        ui(() -> a.getSystemService(android.view.inputmethod.InputMethodManager.class).showSoftInput(field, 0));
        boolean keys = until(PATIENCE, () -> keyboardTop() > 0);
        check(keys, "(8) (the keyboard is up)");
        Emu.sleep(800);
        say("That name is taken");
        check(until(PATIENCE, () -> onTop("That name is taken")), "(8) with the keyboard up the message is above the sheet");
        message("That name is taken");
        shot("8-keyboard");
        Rect card = where(), f = rect(field);
        check(!Rect.intersects(card, f), "(8) it is not over the field: message " + card + ", field " + f);
        check(!keys || card.bottom <= keyboardTop() + 4, "(8) nor behind the keyboard, which starts at " + keyboardTop());
        check(ui(field::hasWindowFocus), "(8) typing goes on in the field");
        close(d);
        gone("(8)");
    }

    private void button() throws Exception {
        Dialog d = sheet("A message with Undo", true);
        boolean[] undone = {false};
        ui(() -> { JoyToast.done(a, "Taken away", JoyToast.LENGTH_SHORT).action("Undo", () -> undone[0] = true).show(); return null; });
        check(until(PATIENCE, () -> onTop("Taken away")), "(9) a message with a button is above the sheet");
        message("Taken away");
        shot("9-undo");
        View b = d.findViewById(android.R.id.button1);
        check(!Rect.intersects(where(), rect(b)), "(9) it stands clear of the sheet's own button");
        int was = taps;
        Emu.tap(b);
        check(until(PATIENCE / 3, () -> taps > was), "(9) the sheet's button works meanwhile");
        View undo = ui(() -> { View u = up("Taken away"); return u == null ? null : find(u, v -> v instanceof Button); });
        Emu.tap(undo);
        check(until(PATIENCE / 3, () -> undone[0]), "(9) Undo works");
        close(d);
        gone("(9)");
    }

    private void background() throws Exception {
        Dialog d = sheet("Something finishes elsewhere", false);
        Thread t = new Thread(() -> JoyToast.done(app, "Finished in the background", JoyToast.LENGTH_SHORT).show());
        t.start();
        t.join();
        check(until(PATIENCE, () -> onTop("Finished in the background")), "(10) with the app's own context, from another thread");
        close(d);
        gone("(10)");
    }

    private void rightToLeft() throws Exception {
        View decor = a.getWindow().getDecorView();
        after(() -> ui(() -> { decor.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE); return null; }));
        ui(() -> { decor.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); return null; });
        Dialog d = sheet("\u05d9\u05de\u05d9\u05df \u05dc\u05e9\u05de\u05d0\u05dc", false);
        ui(() -> { JoyToast.done(a, "\u05d4\u05d5\u05e2\u05ea\u05e7 \u05dc\u05dc\u05d5\u05d7", JoyToast.LENGTH_LONG).show(); return null; });
        message("\u05d4\u05d5\u05e2\u05ea\u05e7");
        shot("11-right-to-left");
        check(ui(() -> { View u = up("\u05d4\u05d5\u05e2\u05ea\u05e7"); return u != null && u.getLayoutDirection() == View.LAYOUT_DIRECTION_RTL; }), "(11) right to left, the card is laid out so too");
        close(d);
        gone("(11)");
    }

    /** Android 9 and older cannot list the windows: the same rows from the app's own list of what opened. */
    private void older() throws Exception {
        java.lang.reflect.Field f = field(Class.forName("com.fadcam.ui.dialogkit.BannerWindow"), "byRegisterOnly");
        f.setBoolean(null, true);
        try {
            step("nothing open, the old way", this::nothingOpen);
            step("the slide code sheet, the old way", this::slideCode);
            step("a sheet over a message, the old way", this::sheetOverMessage);
            step("three on top of each other, the old way", this::threeDeep);
            // a dialog nobody told of: the message is drawn once, on the screen, as before
            Dialog d = ui(() -> { Dialog x = mine(new Dialog(a)); x.setContentView(new TextView(a)); x.show(); return x; });
            say("An unknown dialog");
            message("An unknown dialog");
            check(count() == 1 && inScreen(), "(12) under a dialog it does not know of: once, on the screen itself");
            close(d);
            gone("(12)");
        } finally {
            f.setBoolean(null, false);
        }
    }

    private void privateSheet() throws Exception {
        Dialog d = sheet("A private sheet", false);
        ui(() -> { d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE); return null; });
        Emu.sleep(300);
        say("Said over a private sheet");
        check(until(PATIENCE, () -> onTop("Said over a private sheet")), "(14) the message is above a private sheet");
        check(secret(), "(14) and is as private: no screenshot shows it");
        close(d);
        gone("(14)");
        Dialog e = sheet("An ordinary sheet", false);
        say("Said over an ordinary sheet");
        check(until(PATIENCE, () -> onTop("Said over an ordinary sheet")) && !secret(), "(14) over an ordinary sheet it is not private");
        close(e);
        gone("(14)");
    }

    /** Studio and JoyBrush hide the system bars; Android 11 and older can bring them back for a second window. */
    private void barsHidden() throws Exception {
        after(() -> { bars(a.getWindow(), true); Emu.sleep(500); });
        bars(a.getWindow(), false);
        Dialog d = sheet("No system bars", true);
        bars(d.getWindow(), false);
        View screen = a.getWindow().getDecorView(), sheet = d.getWindow().getDecorView();
        for (int i = 0; i < 30 && (barsSeen(screen) || barsSeen(sheet)); i++) Emu.sleep(100);
        check(!barsSeen(screen) && !barsSeen(sheet), "(15) (the bars are hidden, a sheet is open)");
        Emu.sleep(500);
        say("The bars stay away");
        boolean top = false, seen = false;
        for (long end = System.currentTimeMillis() + PATIENCE; System.currentTimeMillis() < end && !onTop("The bars stay away"); ) seen |= barsSeen(screen) || barsSeen(sheet);
        for (int i = 0; i < 25; i++) {
            top |= onTop("The bars stay away");
            seen |= barsSeen(screen) || barsSeen(sheet);
            if (i == 12) shot("15-no-bars");
            Emu.sleep(60);
        }
        check(top, "(15) the message is above the sheet");
        check(!seen, "(15) the system bars stay hidden while it is up");
        Rect b = rect(d.findViewById(android.R.id.button1)), card = where();
        float x = b.left + 24, y = b.top + 24;
        check(!card.isEmpty() && !card.contains((int) x, (int) y), "(15) (the tap is beside the message: " + card + ", button " + b + ")");
        int was = taps;
        touchAt(x, y);
        check(until(PATIENCE / 3, () -> taps > was), "(15) a tap beside the message reaches the sheet");
        check(!barsSeen(screen) && !barsSeen(sheet), "(15) and the bars are still hidden");
        gone("(15)");
        check(!barsSeen(screen) && !barsSeen(sheet), "(15) also once the message has gone");
        close(d);
    }

    private void closing() throws Exception {
        Dialog d = sheet("The whole screen closes", false);
        ui(() -> { JoyToast.done(a, "Said as the screen closes", JoyToast.LENGTH_LONG).show(); d.dismiss(); a.finish(); JoyToast.done(a, "Said by a closed screen", JoyToast.LENGTH_LONG).show(); return null; });
        check(until(10_000, a::isDestroyed), "(13) the screen closes");
        Emu.sleep(500);
        check(count() == 0, "(13) and no message window is left behind");
        ui(() -> { JoyToast.done(a, "Said after it closed", JoyToast.LENGTH_SHORT).show(); return null; });      // (Android's own toast: nothing to find)
        Emu.sleep(500);
        check(true, "(13) and nothing crashed");
    }

    // ---- helpers -----------------------------------------------------------------------------------

    private void say(String words) throws Exception {
        ui(() -> { JoyToast.makeText(a, words, JoyToast.LENGTH_LONG).show(); return null; });
    }

    private Dialog sheet(String title, boolean button) throws Exception {
        Dialog d = ui(() -> {
            BottomSheetDialog s = mine(new BottomSheetDialog(a, R.style.CustomBottomSheetDialogTheme));
            float dp = a.getResources().getDisplayMetrics().density;
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(40, 40, 40, 40);
            TextView t = new TextView(a);
            t.setText(title);
            t.setTextColor(0xFFFFFFFF);
            col.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(160 * dp)));
            EditText e = new EditText(a);
            e.setId(android.R.id.edit);
            e.setHint("A name");
            col.addView(e);
            if (button) {
                Button b = new Button(a);
                b.setId(android.R.id.button1);
                b.setText("The sheet's own button");
                b.setOnClickListener(v -> taps++);
                col.addView(b, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.round(150 * dp)));
            }
            s.setContentView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            s.getBehavior().setSkipCollapsed(true);
            s.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
            com.fadcam.ui.faditor.SheetKit.install(s, null);       // as the app's own sheets do
            s.show();
            return s;
        });
        Emu.sleep(900);
        return d;
    }

    private Dialog question(String title) {
        return mine(StudioDialog.builder(a).setTitle(title).setMessage("Both sheets are under it.").setPositiveButton("Fine", null).show());
    }

    /** Nothing in it is still growing or fading in. */
    private static boolean still(Dialog d) {
        try {
            return ui(() -> find(d.getWindow().getDecorView(), v -> v.getVisibility() == View.VISIBLE && v.getScaleX() < 1f) == null);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * How the windows lie, looked at by the app's own thread about every frame: each change with its time, and at how many looks
     * the message lay under {@code over} once that was up. Counted in looks, so a slow emulator is not mistaken for a slow app.
     */
    private static final class Order implements Runnable {
        private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
        private final StringBuilder all = new StringBuilder();
        private String last = "";
        private long from;
        private boolean on;
        View over;
        int under, looks;

        void start() { from = android.os.SystemClock.uptimeMillis(); on = true; run(); }
        void stop() { if (on) run(); on = false; main.removeCallbacks(this); all.append(" end +").append(android.os.SystemClock.uptimeMillis() - from).append(" ms"); }

        @Override public void run() {
            if (!on) return;
            main.removeCallbacks(this);
            looks++;
            List<View> l = windows();
            int message = -1;
            for (int i = 0; i < l.size(); i++) if (banner(l.get(i)) != null) message = i;
            if (over != null && over.isAttachedToWindow() && message >= 0 && message < l.indexOf(over)) under++;
            String now = order();
            if (!now.equals(last)) all.append(" +").append(android.os.SystemClock.uptimeMillis() - from).append(" ms").append(now);
            last = now;
            main.postDelayed(this, 16);
        }

        @Override public String toString() { return under + " of " + looks + " looks;" + all; }
    }

    private static void close(Dialog d) throws Exception {
        ui(() -> { d.dismiss(); return null; });
        Emu.sleep(300);
    }

    private static List<View> windows() {
        List<View> l = new ArrayList<>();
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) l.addAll(WindowInspector.getGlobalWindowViews());
        else Emu.ins().runOnMainSync(() -> l.addAll(WindowInspector.getGlobalWindowViews()));
        return l;
    }

    /** Whether the window the message stands in is kept out of screenshots. */
    private static boolean secret() {
        for (View w : windows()) {
            if (banner(w) != null) return (((WindowManager.LayoutParams) w.getLayoutParams()).flags & WindowManager.LayoutParams.FLAG_SECURE) != 0;
        }
        return false;
    }

    private static void bars(android.view.Window w, boolean on) throws Exception {
        ui(() -> {
            androidx.core.view.WindowInsetsControllerCompat c = androidx.core.view.WindowCompat.getInsetsController(w, w.getDecorView());
            c.setSystemBarsBehavior(androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            if (on) c.show(androidx.core.view.WindowInsetsCompat.Type.systemBars());
            else c.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars());
            return null;
        });
    }

    private static boolean barsSeen(View v) throws Exception {
        return ui(() -> {
            androidx.core.view.WindowInsetsCompat i = androidx.core.view.ViewCompat.getRootWindowInsets(v);
            return i != null && (i.isVisible(androidx.core.view.WindowInsetsCompat.Type.statusBars())
                    || i.isVisible(androidx.core.view.WindowInsetsCompat.Type.navigationBars()));
        });
    }

    private static View banner(View root) { return find(root, v -> v.getId() == R.id.dialogkit_banner); }

    /** The banner that says so, wherever it stands. */
    private static View up(String words) {
        for (View w : windows()) {
            View b = banner(w);
            if (b != null && find(b, v -> v instanceof TextView && ((TextView) v).getText().toString().contains(words)) != null) return b;
        }
        return null;
    }

    private static int count() {
        int n = 0;
        for (View w : windows()) if (banner(w) != null) n++;
        return n;
    }

    /** True when it says so once, in the window that came last of all the app's (Android stacks them so). */
    private static boolean onTop(String words) {
        List<View> l = windows();
        View b = up(words);
        return b != null && count() == 1 && !l.isEmpty() && b.getRootView() == l.get(l.size() - 1) && l.size() > 1;
    }

    /** The app's windows as they lie, lowest first, for a line that fails. */
    private static String order() {
        StringBuilder s = new StringBuilder(" [windows:");
        for (View w : windows()) {
            WindowManager.LayoutParams p = (WindowManager.LayoutParams) w.getLayoutParams();
            s.append(' ').append(banner(w) != null ? "MESSAGE in " : "").append(p.getTitle()).append('/').append(p.type).append(w.isAttachedToWindow() ? "" : " (not attached)").append(';');
        }
        return s.append(']').toString();
    }

    private boolean inScreen() {
        for (View w : windows()) if (banner(w) != null) return w == a.getWindow().getDecorView();
        return false;
    }

    private void gone(String row) {
        ui0(com.fadcam.ui.dialogkit.JoyBanner::cancelShowing);
        check(until(PATIENCE, () -> count() == 0), row + " and it goes away, leaving nothing behind");
    }

    private static void ui0(Runnable r) { Emu.ins().runOnMainSync(r); }

    private static Rect rect(View v) throws Exception {
        return ui(() -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        });
    }

    private static float[] middle(View v) throws Exception {
        Rect r = rect(v);
        return new float[] {r.exactCenterX(), r.exactCenterY()};
    }

    /** Where the card of the message is on the screen; with no message there is nothing to judge. */
    private static Rect where() throws Exception { return rect(message("").getChildAt(0)); }

    /** Where the keyboard begins, or 0 when it is not up. */
    private static int keyboardTop() {
        for (android.view.accessibility.AccessibilityWindowInfo w : Emu.ins().getUiAutomation().getWindows()) {
            if (w.getType() != android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue;
            Rect r = new Rect();
            w.getBoundsInScreen(r);
            return r.top;
        }
        return 0;
    }

    private static void touchAt(float x, float y) {
        long t = android.os.SystemClock.uptimeMillis();
        Emu.touch(t, t, android.view.MotionEvent.ACTION_DOWN, x, y);
        Emu.touch(t, t + 60, android.view.MotionEvent.ACTION_UP, x, y);
    }
}
