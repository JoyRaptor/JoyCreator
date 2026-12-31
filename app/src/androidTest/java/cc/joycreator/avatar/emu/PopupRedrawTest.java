package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.inspector.WindowInspector;

import androidx.appcompat.app.AlertDialog;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.dialogkit.DialogBenchActivity;
import com.fadcam.ui.dialogkit.DialogJoybot;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyDialog;
import com.fadcam.ui.dialogkit.JoyDialogCard;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.lobby.JoybotView;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Joybot in a pop-up moves all the time. How often the pop-up is drawn for it is counted and said, and how much of it he asks to
 * have drawn again must be his own place, not the whole window. That area is worked out by Android's own rule (a view its parent
 * does not cut counts as the whole window, and each cutting box on the way up makes it smaller), not measured: Android tells a
 * test nothing of what the graphics chip drew. He is looked at meanwhile: there in every picture, and somewhere else in each.
 */
@RunWith(AndroidJUnit4.class)
public class PopupRedrawTest extends EdgeChecks {
    private static final int SECONDS = 10;

    @Test
    public void heAsksForHisOwnPlaceOnly() throws Exception {
        Assume.assumeTrue("SKIPPED: needs Android 10", Build.VERSION.SDK_INT >= 29);
        Emu.turn();
        out = Emu.dir("popup-redraw");
        DialogBenchActivity a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "sheet_studio"));
        until(30_000, () -> windows() > 1);
        Emu.sleep(800);
        for (int i = 0; i < 3 && windows() > 1; i++) { back(); until(10_000, () -> windows() == 1); }
        // SCRATCH: with and without his box, there and back again on one machine (without it the share's check is red, as it must be)
        for (boolean on : new boolean[]{false, true, true, false}) for (DialogKind k : new DialogKind[]{DialogKind.YES_NO, DialogKind.WORDS}) {
            String name = k.name().toLowerCase(Locale.ROOT) + (on ? "-box" : "-nobox");
            step(name, () -> { com.fadcam.ui.dialogkit.DialogStage.scratchOn = on; popup(a, k, name); });
        }
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private static int windows() {
        int[] n = {0};
        Emu.ins().runOnMainSync(() -> n[0] = WindowInspector.getGlobalWindowViews().size());
        return n[0];
    }

    private void popup(DialogBenchActivity a, DialogKind k, String name) throws Exception {
        AlertDialog d = ui(() -> StudioDialog.builder(a).kind(k).setTitle("Split the clip here?").setMessage("One undo puts it back.")
                .setPositiveButton("Split", null).setNegativeButton("Keep it", null).show());
        try {
            View window = d.getWindow().getDecorView();
            DialogJoybot bot = ui(() -> ((JoyDialog) d).stage().joybot());
            JoyDialogCard card = ui(() -> ((JoyDialog) d).stage().card());
            for (int i = 1; i <= 4; i++) shot(name + "-coming-" + i);
            check(until(30_000, () -> seated(bot, card)), name + ": he is in his seat");
            Emu.sleep(1500);
            List<Bitmap> in = new ArrayList<>();
            for (int i = 0; i < 12; i++) in.add(his(bot));
            count(window, bot, name);

            ui(() -> { d.hide(); return null; });
            Emu.sleep(1500);
            ui(() -> { d.show(); return null; });
            Emu.sleep(750);
            check(until(30_000, () -> seated(bot, card)), name + ": he is back in his seat");
            Emu.sleep(1500);
            for (int i = 0; i < 8; i++) in.add(his(bot));
            count(window, bot, name + ", away and back");

            // for the eye: what flies furthest off him, none of it may end on a straight edge
            ui(() -> { bot.bot().trick(JoybotView.TRICK_ROLL); bot.bot().say("oopsies!"); return null; });
            for (int i = 1; i <= 3; i++) shot(name + "-roll-" + i);
            ui(() -> { bot.bot().trick(JoybotView.TRICK_FLIP); bot.bot().say("wheee!"); return null; });
            for (int i = 1; i <= 3; i++) shot(name + "-flip-" + i);
            ui(() -> { bot.setVisibility(View.INVISIBLE); return null; });
            Emu.sleep(3000);
            Bitmap bare = his(bot);
            int least = 1000;
            for (Bitmap b : in) least = Math.min(least, off(bare, b));
            check(least > 60, name + ": he is there in every one of " + in.size() + " pictures (at least " + least + " of 1000 places are his)");
        } finally {
            ui(() -> { d.dismiss(); return null; });
            Emu.sleep(700);
        }
    }

    private static boolean seated(DialogJoybot b, View card) {
        boolean[] ok = {false};
        Emu.ins().runOnMainSync(() -> ok[0] = b.isShown() && b.bot().isShown() && b.getAlpha() == 1f && b.getScaleX() == 1f && b.getTranslationX() == 0f
                && b.getTranslationY() == 0f && b.bot().getScaleX() == 1f && card.getScaleX() == 1f && card.getAlpha() > .999f);
        return ok[0];
    }

    private void count(View window, DialogJoybot bot, String name) throws Exception {
        int[] draws = {0};
        ViewTreeObserver.OnDrawListener on = () -> draws[0]++;
        long from = SystemClock.uptimeMillis();
        ui(() -> { window.getViewTreeObserver().addOnDrawListener(on); return null; });
        Emu.sleep(SECONDS * 1000L);
        ui(() -> { window.getViewTreeObserver().removeOnDrawListener(on); return null; });
        double s = (SystemClock.uptimeMillis() - from) / 1000.0;
        Rect asks = ui(() -> asked(bot, window));
        double share = asks.width() * 100.0 * asks.height() / Math.max(1, window.getWidth() * window.getHeight());
        String said = String.format(Locale.ROOT, "%s: drawn %d times in %.1f s; each time he asks for %d x %d of %d x %d, %.0f%% of the window (worked out, not measured)",
                name, draws[0], s, asks.width(), asks.height(), window.getWidth(), window.getHeight(), share);
        android.util.Log.i(Emu.TAG, "REDRAWS " + said);
        check(share < 40, said);
        Bitmap was = his(bot);
        int least = 1000;
        for (int i = 0; i < 6; i++) {
            Emu.sleep(400);
            Bitmap now = his(bot);
            least = Math.min(least, off(was, now));
            was = now;
        }
        check(least > 5, name + ": he moves from each look to the next (at least " + least + " of 1000 places changed)");
    }

    /** What of the window is drawn again when he changes, by Android's rule. */
    private static Rect asked(DialogJoybot bot, View window) {
        int far = 1 << 20;
        Rect r = new Rect(-far, -far, far, far);
        for (View v = bot; v != window; v = (View) v.getParent()) {
            if (((ViewGroup) v.getParent()).getClipChildren() && !r.intersect(0, 0, v.getWidth(), v.getHeight())) return new Rect();
            r.offset(v.getLeft(), v.getTop());
        }
        return r.intersect(0, 0, window.getWidth(), window.getHeight()) ? r : new Rect();
    }

    /** His place on the screen. */
    private static Bitmap his(DialogJoybot b) throws Exception {
        Rect r = MessageChecks.rect(b);
        Bitmap s = Emu.screen().copy(Bitmap.Config.ARGB_8888, false);
        if (!r.intersect(0, 0, s.getWidth(), s.getHeight())) throw new AssertionError("he is off the screen");
        return Bitmap.createBitmap(s, r.left, r.top, r.width(), r.height());
    }

    private static int off(Bitmap a, Bitmap b) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) return 1000;
        int n = 0, all = 0;
        for (int y = 0; y < a.getHeight(); y += 2) for (int x = 0; x < a.getWidth(); x += 2) {
            all++;
            if (JoyBrushDaily.apart(a.getPixel(x, y), b.getPixel(x, y)) > 24) n++;
        }
        return n * 1000 / all;
    }
}
