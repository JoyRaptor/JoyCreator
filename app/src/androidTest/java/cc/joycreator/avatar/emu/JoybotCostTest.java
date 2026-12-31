package cc.joycreator.avatar.emu;

import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Measures only, do not land: what of Joybot's pop-up costs, one thing taken away at a time ({@link JoybotCosts}). */
@RunWith(AndroidJUnit4.class)
public class JoybotCostTest extends JoybotCosts {
    @Test
    public void cost() throws Exception { cost(this::cases); }

    private void cases() throws Exception {
        float dim = lp.dimAmount;
        measure("1 as it is");
        ui(() -> bot.setVisibility(View.INVISIBLE));
        measure("2 Joybot out of sight");
        ui(() -> bot.setVisibility(View.VISIBLE));
        ui(() -> clip(true));
        measure("3 Joybot's drawing kept inside his own box");
        ui(() -> clip(false));
        if (Build.VERSION.SDK_INT < 31) {
        ui(() -> wall.setVisibility(View.INVISIBLE));
        measure("4 the card's painted wall out of sight");
        ui(() -> wall.setVisibility(View.VISIBLE));
        ui(() -> { lp.flags &= ~WindowManager.LayoutParams.FLAG_DIM_BEHIND; relay(); });
        measure("5 the screen behind not dimmed");
        ui(() -> { lp.flags |= WindowManager.LayoutParams.FLAG_DIM_BEHIND; lp.dimAmount = dim; relay(); });
        }
        if (Build.VERSION.SDK_INT >= 31 && (lp.flags & WindowManager.LayoutParams.FLAG_BLUR_BEHIND) != 0) {
            ui(() -> { lp.flags &= ~WindowManager.LayoutParams.FLAG_BLUR_BEHIND; relay(); });
            measure("6 the screen behind not blurred");
            ui(() -> { lp.flags |= WindowManager.LayoutParams.FLAG_BLUR_BEHIND; relay(); });
            View glass = ((ViewGroup) ((ViewGroup) wall.getParent()).getChildAt(0)).getChildAt(0);
            ui(() -> glass.setRenderEffect(null));
            measure("7 the card's glass not blurred");
        }
        if (Build.VERSION.SDK_INT < 31) measure("8 as it is, once more");
    }
}
