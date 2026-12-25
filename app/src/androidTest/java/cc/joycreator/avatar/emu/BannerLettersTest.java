package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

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
 * The message banner's buttons in the phone's larger letters: their word is never shaved, and they take a touch 48 dp tall. In
 * the usual letters nothing looks different. Pictures: files/avatar-emu/banner-letters.
 */
@RunWith(AndroidJUnit4.class)
public class BannerLettersTest extends EdgeChecks {
    private FragmentActivity a;
    private String was;
    private int taps;

    @After public void usualLetters() {
        if (was != null) Emu.shell(was.isEmpty() || was.equals("null") ? "settings delete system font_scale" : "settings put system font_scale " + was);
    }

    @Test public void buttonsAreWholeInEveryLetterSize() throws Exception {
        Emu.turn();
        out = Emu.dir("banner-letters");
        was = String.valueOf(Emu.shell("settings get system font_scale")).trim();
        for (String size : new String[] {"1.0", "1.3", "2.0"}) step("letters " + size, () -> letters(size));
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private void letters(String size) throws Exception {
        Emu.shell("settings put system font_scale " + size);
        Emu.sleep(3000);
        a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "undo"));
        Emu.sleep(1500);
        float scale = ui(() -> a.getResources().getConfiguration().fontScale);
        check(Math.abs(scale - Float.parseFloat(size)) < .01f, size + ": (the letters are that size: " + scale + ")");

        whole(size, "undo", () -> JoyToast.done(a, "Taken away", JoyToast.LENGTH_LONG).action("Undo", () -> taps++).show());
        if (size.equals("1.0")) {
            float dp = a.getResources().getDisplayMetrics().density;
            View undo = buttons().get(0);
            check(Math.abs(undo.getHeight() - 36 * dp) <= 1, "1.0: Undo is 36 dp tall, as ever (" + undo.getHeight() / dp + ")");
            for (int side : new int[] {-1, 1}) {
                ui(() -> { JoyToast.done(a, "Taken away", JoyToast.LENGTH_LONG).action("Undo", () -> taps++).show(); return null; });
                Emu.sleep(900);
                Rect r = rect(buttons().get(0));
                int had = taps;
                long t = android.os.SystemClock.uptimeMillis();
                float y = side < 0 ? r.top - 5 * dp : r.bottom + 5 * dp;
                Emu.touch(t, t, android.view.MotionEvent.ACTION_DOWN, r.exactCenterX(), y);
                Emu.touch(t, t + 60, android.view.MotionEvent.ACTION_UP, r.exactCenterX(), y);
                check(until(2000, () -> taps == had + 1), "1.0: a touch 5 dp " + (side < 0 ? "above" : "below") + " Undo presses it, once");
            }
        }
        whole(size, "long", () -> JoyToast.makeText(a, "This one comes from the web", JoyToast.LENGTH_LONG).action("Save a copy here", () -> { }).show());
        whole(size, "three", () -> JoyToast.done(a, "Your film is ready", JoyToast.LENGTH_LONG).first("Share", () -> { })
                .action("Watch", () -> { }).action2("Library", () -> { }).show());
        ui(() -> { JoyBanner.cancelShowing(); a.finish(); return null; });
        Emu.sleep(800);
    }

    /** Says it, takes the picture, and looks at each of its buttons. */
    private void whole(String size, String name, Runnable say) throws Exception {
        ui(() -> { say.run(); return null; });
        Emu.sleep(1000);
        shot(name + "-" + size);
        List<Button> all = buttons();
        check(!all.isEmpty(), size + ": " + name + " has its buttons");
        for (Button b : all) {
            String what = size + ": '" + b.getText() + "' ";
            check(ui(() -> b.getLayout() != null && b.getLayout().getHeight() <= b.getHeight() - b.getTotalPaddingTop() - b.getTotalPaddingBottom()),
                    what + "is not shaved at the top or bottom (" + b.getHeight() + " px tall, its word " + b.getLayout().getHeight() + ")");
        }
    }

    private static List<Button> buttons() throws Exception {
        return ui(() -> {
            List<Button> l = new ArrayList<>();
            ViewGroup b = JoyBanner.showing();
            if (b != null) find(b, v -> { if (v instanceof Button) l.add((Button) v); return false; });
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
