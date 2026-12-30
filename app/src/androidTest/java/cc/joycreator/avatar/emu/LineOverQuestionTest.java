package cc.joycreator.avatar.emu;

import android.app.Dialog;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogBenchActivity;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;

import org.junit.After;
import org.junit.Assert;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;

/**
 * A line that says what goes on ("Preparing animated slides (2)…") is still up when a question opens: it lay partly on the
 * question's own buttons (SlideFilmAskTest, full-1). It never meets their boxes, whichever came first. Pictures:
 * files/avatar-emu/line-over-question.
 */
@RunWith(AndroidJUnit4.class)
public class LineOverQuestionTest extends MessageChecks {
    private String letters;

    @After public void usualLetters() {
        if (letters != null) Emu.shell(letters.isEmpty() || letters.equals("null") ? "settings delete system font_scale" : "settings put system font_scale " + letters);
    }

    @Test public void aLineKeepsOffTheQuestionsButtons() throws Exception {
        Emu.turn();
        out = Emu.dir("line-over-question");
        letters = String.valueOf(Emu.shell("settings get system font_scale")).trim();
        stay(true);
        for (String at : new String[] {"1.0 upright", "2.0 upright", "1.0 sideways", "2.0 sideways"}) {
            step(at, () -> look(at.substring(0, 3), at.endsWith("sideways"), at.replace(' ', '-')));
        }
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private void look(String size, boolean sideways, String name) throws Exception {
        Emu.shell("settings put system font_scale " + size);
        Emu.sleep(3000);
        a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "sheet_studio"));
        after(() -> ui(() -> { a.finish(); return null; }));
        bare();
        ui(() -> { a.setRequestedOrientation(sideways ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT); return null; });
        reach("the screen held " + (sideways ? "sideways" : "upright"), () -> {
            View v = a.getWindow().getDecorView();
            return v.getWidth() > v.getHeight() == sideways;
        });
        Emu.sleep(1500);
        String line = app.getString(R.string.studio_export_preparing_slides, 2);

        ui(() -> { JoyToast.makeText(a, line, JoyToast.LENGTH_SHORT).show(); return null; });
        message(line);
        Dialog d = question();
        clear(name + "-line-first", line, d);
        hush();

        ui(() -> { JoyToast.makeText(a, line, JoyToast.LENGTH_SHORT).show(); return null; });
        clear(name + "-question-first", line, d);
        ui(() -> { d.dismiss(); return null; });
        hush();
    }

    private Dialog question() throws Exception {
        Dialog d = ui(() -> mine(StudioDialog.builder(a).kind(DialogKind.WARN_MISSING).setTitle("Something is missing")
                .setMessage("This couldn't be drawn, and the film can't be made without it:\nCard at 0:02\nClosing title, at 0:04")
                .setPositiveButton("Try again", null).setNegativeButton("Cancel", null).show()));
        reach("the question's two buttons", () -> {
            try {
                return ui(() -> buttons(d)).size() == 2;
            } catch (Exception e) {
                return false;
            }
        });
        Emu.sleep(1500);
        return d;
    }

    private void clear(String what, String line, Dialog d) throws Exception {
        message(line);
        standsStill();
        shot(what);
        Rect said = seen();
        check(ui(d::isShowing), what + ": (the question is up)");
        for (View b : ui(() -> buttons(d))) {
            Rect r = box(b);
            boolean off = !Rect.intersects(said, r);
            check(off, what + ": the line " + said + " is off '" + ((Button) b).getText() + "' " + r + (off ? "" : " OVER IT"));
        }
        Rect all = box(ui(() -> d.getWindow().getDecorView()));
        check(all.contains(said), what + ": all of the line is on the screen (" + said + ", " + all + ")");
    }

    /** Until the line has stood where it is for a whole second. */
    private static void standsStill() throws Exception {
        long end = System.currentTimeMillis() + PATIENCE;
        Rect was = seen();
        for (long since = System.currentTimeMillis(); System.currentTimeMillis() - since < 1000; ) {
            if (System.currentTimeMillis() > end) throw new NotReached("a line that stands still");
            Emu.sleep(150);
            Rect now = seen();
            if (!now.equals(was)) since = System.currentTimeMillis();
            was = now;
        }
    }

    /** What is seen of the line, without the empty edge its shadow falls on. */
    private static Rect seen() throws Exception {
        View c = message("").getChildAt(0);
        Rect r = box(c);
        return new Rect(r.left + c.getPaddingLeft(), r.top + c.getPaddingTop(), r.right - c.getPaddingRight(), r.bottom - c.getPaddingBottom());
    }

    private static Rect box(View v) throws Exception {
        return ui(() -> {
            int[] at = new int[2];
            v.getLocationOnScreen(at);
            return new Rect(at[0], at[1], at[0] + v.getWidth(), at[1] + v.getHeight());
        });
    }

    private static List<View> buttons(Dialog d) {
        List<View> l = new ArrayList<>();
        gather(d.getWindow().getDecorView(), l);
        return l;
    }

    private static void gather(View v, List<View> l) {
        if (v.getVisibility() != View.VISIBLE) return;
        if (v instanceof Button && v.getHeight() > 0 && ((Button) v).getText().length() > 0) l.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) gather(((ViewGroup) v).getChildAt(i), l);
    }
}