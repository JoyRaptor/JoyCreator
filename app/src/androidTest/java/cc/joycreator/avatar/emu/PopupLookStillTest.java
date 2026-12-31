package cc.joycreator.avatar.emu;

import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.inspector.WindowInspector;
import android.widget.ImageView;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.dialogkit.JoyDialogCard;
import com.fadcam.ui.library.SheetDrawable;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

/** JoyBrush's marked look plays in the open words pop-up, and stands still from the press of Place until the pop-up has gone. */
@RunWith(AndroidJUnit4.class)
public class PopupLookStillTest extends JoyBrushLooks {
    private static final int GONE = -2, NONE = -1;

    @Test
    public void theMarkedLookStandsStillFromThePress() throws Exception {
        Assume.assumeTrue("SKIPPED: needs Android 10", Build.VERSION.SDK_INT >= 29);
        newDrawing("popup-look-still");
        step("the marked look", () -> {
            String was = kept();
            again("Joy");
            Emu.clickText("TitleScreen look", 15_000);
            check(until(270_000, () -> frame() >= 0), "the marked look's picture is there");
            int before = steps(6000, () -> false);
            check(before > 3, "it plays before the press (" + before + " steps seen)");
            shot("1-before");
            Emu.clickText("=Place", 10_000);
            check(until(20_000, () -> !placeable()), "the press is taken");
            int after = steps(240_000, () -> frame() == GONE);
            check(frame() == GONE, "the pop-up has gone");
            check(after == 0, "the marked look stood still from the press until the pop-up had gone (" + after + " steps seen)");
            check(until(8000, () -> !was.equals(kept())), "the words are on the drawing");
            shot("2-gone");
        });
        end();
    }

    private static int steps(long ms, java.util.function.BooleanSupplier end) {
        long from = SystemClock.uptimeMillis();
        int n = 0, was = frame();
        while (SystemClock.uptimeMillis() - from < ms && !end.getAsBoolean()) {
            Emu.sleep(90);
            int now = frame();
            if (now >= 0 && was >= 0 && now != was) n++;
            was = now;
        }
        return n;
    }

    private static View popup() {
        for (View w : WindowInspector.getGlobalWindowViews()) if (find(w, v -> v instanceof JoyDialogCard) != null) return w;
        return null;
    }

    /** The pop-up is there and its button can be pressed. */
    private static boolean placeable() {
        boolean[] yes = {false};
        Emu.ins().runOnMainSync(() -> {
            View w = popup(), b = w == null ? null : find(w, v -> v.getId() == android.R.id.button1);
            yes[0] = b != null && b.isEnabled();
        });
        return yes[0];
    }

    /** Which drawing of the marked look is shown; {@link #NONE} when there is no picture of it, {@link #GONE} when the pop-up is not there. */
    private static int frame() {
        int[] f = {GONE};
        Emu.ins().runOnMainSync(() -> {
            View w = popup();
            if (w == null) return;
            f[0] = NONE;
            View pic = find(w, v -> v instanceof ImageView && v.isShown() && ((ImageView) v).getDrawable() instanceof SheetDrawable);
            if (pic == null) return;
            Drawable d = ((ImageView) pic).getDrawable();
            try { f[0] = field(SheetDrawable.class, "frame").getInt(d); } catch (Exception e) { throw new AssertionError(e); }
        });
        return f[0];
    }
}