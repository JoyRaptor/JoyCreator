package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.fragment.app.FragmentActivity;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.dialogkit.DialogBenchActivity;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.dialogkit.JoyToast;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * The message banner's buttons in the phone's larger letters, on a phone as it is and 360 dp wide, with the app's own
 * sentences: their word is never cut, they are whole on the screen, and they take a touch 48 dp tall. In the usual letters
 * nothing looks different: 1.0-undo.png beside ToastOnTopTest's 9-undo.png (the same message). Pictures: files/avatar-emu/banner-letters.
 */
@RunWith(AndroidJUnit4.class)
public class BannerLettersTest extends MessageChecks {
    private String was;
    private int taps;

    @After public void usualLetters() {
        if (was != null) Emu.shell(was.isEmpty() || was.equals("null") ? "settings delete system font_scale" : "settings put system font_scale " + was);
    }

    @Test public void buttonsAreWholeInEveryLetterSize() throws Exception {
        Emu.turn();
        out = Emu.dir("banner-letters");
        was = String.valueOf(Emu.shell("settings get system font_scale")).trim();
        stay(true);
        for (String size : new String[] {"1.0", "1.3", "2.0"}) step("letters " + size, () -> letters(size, false));
        for (String size : new String[] {"1.0", "2.0"}) step("letters " + size + ", 360 dp wide", () -> letters(size, true));
        Assert.assertEquals(log.toString(), 0, fails);
    }

    /** A long sentence gets its lines, a far too long one ends in an ellipsis, and the buttons stay whole: a small phone, upright and sideways. */
    @Test public void aLongMessageLeavesTheButtonsWhole() throws Exception {
        Emu.turn();
        out = Emu.dir("banner-letters");
        was = String.valueOf(Emu.shell("settings get system font_scale")).trim();
        Emu.shell("wm size 720x1280");
        Emu.shell("wm density 320");
        stay(true);
        for (String size : new String[] {"1.0", "2.0"}) for (boolean sideways : new boolean[] {false, true}) {
            String at = size + (sideways ? " sideways" : " upright");
            step(at, () -> longOnes(size, sideways, at));
        }
        Assert.assertEquals(log.toString(), 0, fails);
    }

    /** Right to left, with Arabic words, on the screen as it is: whole, its button at the left. */
    @Test public void rightToLeftIsWholeToo() throws Exception {
        Emu.turn();
        out = Emu.dir("banner-letters");
        was = String.valueOf(Emu.shell("settings get system font_scale")).trim();
        stay(true);
        // "Three pictures of this film are on the card that is not in the phone now", Undo, Watch, Show in the library
        String s = "توجد ثلاث صور من هذا الفيلم على البطاقة غير الموجودة في الهاتف الآن";
        for (String size : new String[] {"1.0", "2.0"}) step("Arabic " + size, () -> {
            Emu.shell("settings put system font_scale " + size);
            Emu.sleep(3000);
            a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "sheet_studio"));
            bare();
            ui(() -> { a.getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL); return null; });
            Emu.sleep(500);
            String at = size + " arabic";
            fits(at, "undo", 1, true, () -> JoyToast.done(a, s, JoyToast.LENGTH_LONG).action("تراجع", () -> { }).show());
            check(ui(() -> JoyBanner.showing().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL), at + ": it is laid out right to left");
            Rect b = rect(buttons().get(0)), w = rect(words());
            check(b.exactCenterX() < w.exactCenterX(), at + ": its button is at the left (button " + b + ", words " + w + ")");
            Rect bot = rect(ui(() -> find(JoyBanner.showing(), v -> v.getClass().getSimpleName().equals("DialogJoybot"))));
            check(bot.left >= w.right + 3 * a.getResources().getDisplayMetrics().density, at + ": Joybot, at the right, keeps clear of the words (" + bot + ")");
            fits(at, "two", 2, true, () -> JoyToast.done(a, s, JoyToast.LENGTH_LONG).action("مشاهدة", () -> { }).action2("إظهار في المكتبة", () -> { }).show());
            ui(() -> { JoyBanner.cancelShowing(); a.finish(); return null; });
            Emu.sleep(800);
        });
        Assert.assertEquals(log.toString(), 0, fails);
    }

    /** Spoken once, with the button's word, on the screen itself and over a sheet. */
    @Test public void itSaysItsButtonAloudOnce() throws Exception {
        Emu.turn();
        out = Emu.dir("banner-letters");
        a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "sheet_studio"));
        reach("the bench's own sheet", () -> !front());
        stay(true);
        List<String> heard = java.util.Collections.synchronizedList(new ArrayList<>());
        Emu.ins().getUiAutomation().setOnAccessibilityEventListener(e -> {
            if (e.getEventType() == android.view.accessibility.AccessibilityEvent.TYPE_ANNOUNCEMENT) heard.add(String.valueOf(e.getText()));
        });
        try {
            Emu.sleep(1000);
            for (boolean over : new boolean[] {true, false}) {
                hush();                                                        // (its window went on standing, and a second Back closed the bench)
                if (!over) bare();
                check(front() != over && !a.isFinishing(), "(a sheet is " + (over ? "" : "not ") + "open)");
                heard.clear();
                ui(() -> { JoyToast.done(a, "Taken away", JoyToast.LENGTH_LONG).action("Undo", () -> { }).show(); return null; });
                message("Taken away");
                check(ui(() -> JoyBanner.showing().getRootView() == a.getWindow().getDecorView()) != over, "(the message stands " + (over ? "over the sheet)" : "on the screen itself)"));
                reach("anything spoken", () -> !heard.isEmpty());
                Emu.sleep(2500);                                               // (time enough for a second one)
                check(heard.size() == 1 && heard.get(0).equals("[Taken away. Undo]"), (over ? "over a sheet" : "on the screen") + ": said once, with Undo: " + heard);
            }
        } finally {
            Emu.ins().getUiAutomation().setOnAccessibilityEventListener(null);
        }
        ui(() -> { JoyBanner.cancelShowing(); a.finish(); return null; });
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private void longOnes(String size, boolean sideways, String at) throws Exception {
        Emu.shell("settings put system font_scale " + size);
        Emu.sleep(3000);
        a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "undo"));
        ui(() -> { a.setRequestedOrientation(sideways ? android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); return null; });
        Emu.sleep(3000);
        a = (FragmentActivity) Emu.resumed();
        boolean wide = ui(() -> a.getResources().getDisplayMetrics().widthPixels > a.getResources().getDisplayMetrics().heightPixels);
        check(wide == sideways, at + ": (the screen is held that way)");
        String s = "Three of the pictures in this film are kept on the card that is not in the phone now, so they show as grey until it is back. ";
        StringBuilder far = new StringBuilder();
        for (int i = 0; i < 12; i++) far.append(s);
        fits(at, "long-undo", 1, size.equals("1.0") ? true : null, () -> JoyToast.warn(a, s.trim(), JoyToast.LENGTH_LONG).action("Undo", () -> { }).show());
        // the longest the app has, as the recorder says it: whole or not, it is written down
        fits(at, "longest-real", 0, null, () -> JoyToast.warn(a, words(com.fadcam.R.string.record_folder_unreachable_kept_inside), JoyToast.LENGTH_LONG).show());
        fits(at, "endless-undo", 1, null,() -> JoyToast.warn(a, far.toString().trim(), JoyToast.LENGTH_LONG).action("Undo", () -> { }).show());
        fits(at, "endless-two", 2, null, () -> JoyToast.done(a, far.toString().trim(), JoyToast.LENGTH_LONG).action("Watch it now", () -> { }).action2("Show in Library", () -> { }).show());
        whole(at.replace(' ', '-'), "two", 2, () -> JoyToast.done(a, "Your film is ready", JoyToast.LENGTH_LONG).action("Watch", () -> { }).action2("Show in Library", () -> { }).show());
        fits(at, "endless-three", 3, null, () -> JoyToast.done(a, far.toString().trim(), JoyToast.LENGTH_LONG).first("Share", () -> { })
                .action("Watch", () -> { }).action2("Show in Library", () -> { }).show());
        ui(() -> { JoyBanner.cancelShowing(); a.finish(); return null; });
        Emu.sleep(800);
    }

    /** {@code all}: true when every word must be there; null when only an honest end is asked. */
    private void fits(String at, String name, int many, Boolean all, Runnable say) throws Exception {
        whole(at.replace(' ', '-'), name, many, say);
        String what = at + ", " + name + ": ";
        TextView t = words();
        boolean[] cut = new boolean[2];
        int[] lines = {0};
        ui(() -> {
            android.text.Layout l = t.getLayout();
            lines[0] = Math.min(l.getLineCount(), t.getMaxLines());
            boolean dots = l.getEllipsisCount(lines[0] - 1) > 0;
            cut[0] = dots || l.getLineEnd(lines[0] - 1) < t.getText().length();
            cut[1] = dots;
            return null;
        });
        if (Boolean.TRUE.equals(all)) check(!cut[0], what + "every word is there (" + lines[0] + " lines)");
        check(cut[0] == cut[1], what + "a message that is cut ends in an ellipsis (" + lines[0] + " lines, " + (cut[0] ? "CUT" : "whole") + ")");
        boolean line = ui(() -> {
            Rect r = new Rect();
            return lines[0] >= 1 && t.getLocalVisibleRect(r) && r.top <= t.getLayout().getLineTop(0) && r.bottom >= t.getLayout().getLineBottom(0);
        });
        check(line, what + "at least its first line is there to read");
        int[] tall = ui(() -> {
            ViewGroup card = (ViewGroup) JoyBanner.showing().getChildAt(0);
            return new int[] {card.getHeight() - card.getPaddingTop() - card.getPaddingBottom(), a.getResources().getDisplayMetrics().heightPixels};
        });
        check(tall[0] <= tall[1] / 2 + 2 || lines[0] == 1, what + "it takes " + 100 * tall[0] / tall[1] + "% of the screen's height, half at most");
    }

    private static TextView words() throws Exception {
        ViewGroup b = message("");
        return ui(() -> (TextView) find(b, v -> v instanceof TextView && !(v instanceof Button)));
    }

    private void letters(String size, boolean narrow) throws Exception {
        Emu.shell("settings put system font_scale " + size);
        if (narrow) {
            int px = Math.min(app.getResources().getDisplayMetrics().widthPixels, app.getResources().getDisplayMetrics().heightPixels);
            Emu.shell("wm density " + Math.round(px * 160f / 360));
        }
        Emu.sleep(3000);
        // the bench wears the app's theme only for its sheets: it opens one, and Back closes it (as ToastOnTopTest does)
        a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "sheet_studio"));
        bare();
        String at = size + (narrow ? "-narrow" : "");
        android.content.res.Configuration c = ui(() -> a.getResources().getConfiguration());
        check(front() && Emu.resumed() == a, at + ": (the bench stands with nothing open)");
        check(Math.abs(c.fontScale - Float.parseFloat(size)) < .01f, at + ": (the letters are that size: " + c.fontScale + ")");
        if (narrow) check(Math.abs(c.screenWidthDp - 360) <= 1, at + ": (the screen is 360 dp wide: " + c.screenWidthDp + ")");
        float dp = ui(() -> a.getResources().getDisplayMetrics().density);

        whole(at, "undo", 1, () -> JoyToast.done(a, "Taken away", JoyToast.LENGTH_LONG).action("Undo", () -> taps++).show());
        if (size.equals("1.0")) {
            int h = buttons().get(0).getHeight();
            check(Math.abs(h - 36 * dp) <= 1, at + ": Undo is 36 dp tall, as ever (" + h / dp + ")");
        }
        for (int side : new int[] {-1, 1}) {
            hush();
            ui(() -> { JoyToast.done(a, "Taken away", JoyToast.LENGTH_LONG).action("Undo", () -> taps++).show(); return null; });
            message("Taken away");
            Rect r = rect(buttons().get(0));
            float beyond = Math.max(0, 48 * dp - r.height()) / 2 - dp;         // 1 dp inside the edge of the 48 dp
            if (beyond <= 0) beyond = -2 * dp;                                   // (it is that tall by itself: just inside the button)
            float y = side < 0 ? r.top - beyond : r.bottom + beyond;
            int had = taps;
            long t = android.os.SystemClock.uptimeMillis();
            Emu.touch(t, t, android.view.MotionEvent.ACTION_DOWN, r.exactCenterX(), y);
            Emu.touch(t, t + 60, android.view.MotionEvent.ACTION_UP, r.exactCenterX(), y);
            until(PATIENCE / 3, () -> taps > had);
            Emu.sleep(500);                                                    // (time enough for a second press)
            check(taps == had + 1, at + ": a touch " + beyond / dp + " dp " + (side < 0 ? "above" : "below") + " Undo presses it once (" + (taps - had) + ")");
        }
        // the app's own sentences, as it says them
        String song = app.getString(com.fadcam.R.string.stf_song_past_film, app.getString(com.fadcam.R.string.stf_minutes, 2, 45));
        whole(at, "song", 1, () -> JoyToast.makeText(a, song, JoyToast.LENGTH_LONG).kind(JoyBanner.Kind.SOUND)
                .action(app.getString(com.fadcam.R.string.stf_song_end_with_film), () -> { }).show());
        whole(at, "song-undo", 1, () -> JoyToast.makeText(a, song, JoyToast.LENGTH_LONG).kind(JoyBanner.Kind.SOUND).action("Undo", () -> { }).show());
        whole(at, "clips", 1, () -> JoyToast.makeText(a, app.getString(com.fadcam.R.string.stf_added_several_before, 12, 10), JoyToast.LENGTH_LONG).kind(JoyBanner.Kind.DONE)
                .action(app.getString(com.fadcam.R.string.stf_move_several_to_end), () -> { }).show());
        whole(at, "web", 1, () -> JoyToast.makeText(a, words(com.fadcam.R.string.slide_web_offer_copy), JoyToast.LENGTH_LONG)
                .action(words(com.fadcam.R.string.slide_web_save_copy), () -> { }).show());
        whole(at, "three", 3, () -> JoyToast.done(a, "Your film is ready", JoyToast.LENGTH_LONG).first("Share", () -> { })
                .action("Watch", () -> { }).action2("Show in Library", () -> { }).show());
        ui(() -> { JoyBanner.cancelShowing(); a.finish(); return null; });
        Emu.sleep(800);
    }

    private String words(int id) { return app.getString(id); }

    /** Nothing of the app's lies over the bench. */
    private static boolean front() { return windowCount() == 1; }

    /** Says it, takes the picture, and looks at each of its buttons: every letter of its word drawn, and all of it on the screen. */
    private void whole(String at, String name, int many, Runnable say) throws Exception {
        hush();
        ui(() -> { say.run(); return null; });
        message("");
        shot(at + "-" + name);
        List<Button> all = buttons();
        check(all.size() == many, at + ", " + name + ": its " + many + " button(s) are there (" + all.size() + ")");
        for (Button b : all) {
            String wrong = ui(() -> {
                android.text.Layout l = b.getLayout();
                if (l == null) return "it was never laid out";
                int w = b.getWidth() - b.getTotalPaddingLeft() - b.getTotalPaddingRight(), h = b.getHeight() - b.getTotalPaddingTop() - b.getTotalPaddingBottom();
                String word = b.getText().toString();
                if (l.getHeight() > h) return "shaved: its word is " + l.getHeight() + " px tall, the room " + h;
                if (l.getLineEnd(l.getLineCount() - 1) < word.length()) return "its last letters are missing";
                for (int i = 0; i < l.getLineCount(); i++) {
                    if (l.getEllipsisCount(i) > 0) return "it ends in dots";
                    if (l.getLineWidth(i) > w + 1) return "line " + i + " is " + l.getLineWidth(i) + " px wide, the room " + w;
                    int end = l.getLineEnd(i);
                    if (end < word.length() && !Character.isWhitespace(word.charAt(end - 1))) return "a word is broken in two";
                }
                Rect r = new Rect();
                if (!b.getGlobalVisibleRect(r) || r.width() < b.getWidth() || r.height() < b.getHeight()) return "part of it is off the screen or covered: " + r + " of " + b.getWidth() + "x" + b.getHeight();
                return null;
            });
            check(wrong == null, at + ", " + name + ": '" + b.getText() + "' is whole" + (wrong == null ? "" : ": " + wrong));
        }
    }

    private static List<Button> buttons() throws Exception {
        ViewGroup b = message("");
        return ui(() -> {
            List<Button> l = new ArrayList<>();
            find(b, v -> { if (v instanceof Button) l.add((Button) v); return false; });
            return l;
        });
    }

    private static Rect rect(View v) throws Exception {
        return ui(() -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        });
    }
}
