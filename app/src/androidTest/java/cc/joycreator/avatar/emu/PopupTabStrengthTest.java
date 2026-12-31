package cc.joycreator.avatar.emu;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Build;
import android.view.View;

import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.dialogkit.DialogBenchActivity;
import com.fadcam.ui.dialogkit.DialogGeometry;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyDialog;
import com.fadcam.ui.dialogkit.JoyDialogCard;
import com.fadcam.ui.faditor.StudioDialog;

import org.junit.Assert;
import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.util.Locale;

/**
 * The slanted tab on a pop-up's top edge is the full magenta to violet every time it is on the screen: as the pop-up opened, after
 * it was away and came back, and after the card has grown. On frosted glass (Android 12 and newer) it was now and then drawn
 * at half strength. Where Android has no blur the card is solid; the tab is measured there just the same.
 */
@RunWith(AndroidJUnit4.class)
public class PopupTabStrengthTest extends MessageChecks {
    /** How far a colour may be off, of 255 (the half-strength tab is off by more than 100). */
    private static final int OFF = 12;
    private static final int ROUNDS = 2;
    private static final DialogKind[] KINDS = {DialogKind.EXPORT, DialogKind.YES_NO, DialogKind.DELETE, DialogKind.WARN_PHONE,
            DialogKind.FORK, DialogKind.HELP, DialogKind.NOTICE};

    private JoyDialogCard card;
    private int pictures, half;

    @Test
    public void theTabIsAlwaysFull() throws Exception {
        Assume.assumeTrue("SKIPPED: needs Android 10", Build.VERSION.SDK_INT >= 29);
        Emu.turn();
        out = Emu.dir("popup-tab-strength");
        a = open(DialogBenchActivity.class, new Intent().putExtra("kind", "sheet_studio"));   // (it opens one sheet, and Back closes it)
        bare();
        for (int r = 1; r <= ROUNDS; r++) {
            for (DialogKind k : KINDS) {
                String name = r + "-" + k.name().toLowerCase(Locale.ROOT);
                step(name, () -> look(name, k));
            }
        }
        int all = ROUNDS * KINDS.length * 4;
        check(pictures == all, pictures + " of " + all + " pictures were taken");
        check(half == 0, half + " of " + pictures + " pictures have the tab at half strength");
        Assert.assertEquals(log.toString(), 0, fails);
    }

    private void look(String name, DialogKind k) throws Exception {
        AlertDialog d = mine(ui(() -> {
            com.fadcam.ui.dialogkit.JoyDialogBuilder b = StudioDialog.builder(a).kind(k).setTitle("Split the clip here?")
                    .setMessage("One undo puts it back.").setPositiveButton("Split", null);
            if (k != DialogKind.NOTICE && k != DialogKind.HELP) b.setNegativeButton("Keep it", null);
            if (k == DialogKind.FORK) b.setNeutralButton("Cancel", null);
            return b.show();
        }));
        card = ui(() -> ((JoyDialog) d).stage().card());
        still();
        tab(name + "-1-open", "as it opened");

        // Away and back, as when the app itself was away: Android then draws the whole card anew in one go. The words stay one line:
        // a card that is laid out anew is drawn a second time by itself, and that hides the fault.
        for (int i = 1; i <= 2; i++) {
            String words = i == 1 ? "It was changed while it was away." : "And changed once more.";
            ui(() -> { d.hide(); return null; });
            Emu.sleep(1000);
            ui(() -> { d.setMessage(words); d.show(); return null; });
            still();
            tab(name + "-2-back-" + i, "away and back, time " + i);
        }

        int was = ui(() -> card.getHeight());
        ui(() -> { d.setMessage("One undo puts it back.\nThe clip becomes two at 0:12.4.\nNothing else in the film moves."); return null; });
        reach("a card that has grown", () -> card.getHeight() > was);
        still();
        tab(name + "-3-grown", "after the card has grown");
    }

    /** Until the card has popped in and, where Android has blur, stands on its glass. */
    private void still() throws Exception {
        boolean glass = Build.VERSION.SDK_INT >= 31;
        reach(glass ? "a card on glass that stands still" : "a card that stands still", () -> {
            boolean[] ok = {false};
            Emu.ins().runOnMainSync(() -> ok[0] = card.isShown() && card.getHeight() > 0 && card.getAlpha() > .999f && card.getScaleX() == 1f
                    && card.getScaleY() == 1f && card.isSolid() != glass && !card.isLayoutRequested());
            return ok[0];
        });
        Emu.sleep(1500);                                                       // (the glass fades in, and drawn is not yet on the screen)
    }

    /** Takes a picture and measures the tab on it at five places along its middle, against its own two colours. */
    private void tab(String name, String when) throws Exception {
        float d = card.getResources().getDisplayMetrics().density;
        int from = ContextCompat.getColor(a, com.fadcam.R.color.s_room_sprite), to = ContextCompat.getColor(a, com.fadcam.R.color.s_room_avatar);
        int[] at = new int[2];
        RectF w = ui(() -> { card.getLocationOnScreen(at); return card.wallRect(); });
        boolean solid = ui(() -> card.isSolid());
        Bitmap s = Emu.screen().copy(Bitmap.Config.ARGB_8888, false);
        pictures++;
        Emu.save(s, new File(out, name + ".png"));

        float tw = DialogGeometry.TAB_W * d, th = DialogGeometry.TAB_H * d, down = th / 2;
        float left = at[0] + w.left + DialogGeometry.TAB_LEFT * d, top = at[1] + w.top - DialogGeometry.TAB_RISE * d;
        int y = Math.round(top + down);
        int beside = s.getPixel(Math.round(left + tw + 6 * d), y);
        double strength = 0;
        int most = 0;
        for (int i = 1; i <= 5; i++) {
            float along = tw * i / 6.5f;
            float t = (along * tw + down * th) / (tw * tw + th * th);          // how far along the slanted run of colour this place is
            int is = s.getPixel(Math.round(left + along), y);
            double over = 0, under = 0;
            for (int shift = 0; shift <= 16; shift += 8) {
                double c0 = from >> shift & 255, want = c0 + ((to >> shift & 255) - c0) * t, got = is >> shift & 255, bare = beside >> shift & 255;
                most = Math.max(most, (int) Math.round(Math.abs(got - want)));
                over += (got - bare) * (want - bare);
                under += (want - bare) * (want - bare);
            }
            strength += over / under / 5;
        }
        s.recycle();
        if (strength > .35 && strength < .65) half++;
        check(most <= OFF, String.format(Locale.ROOT, "%s, %s: the tab is at %.0f %% of its strength, off by at most %d of 255 (%s card)", name, when, strength * 100, most, solid ? "solid" : "glass"));
    }
}
