package cc.joycreator.avatar.emu;

import android.view.View;
import android.view.ViewGroup;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

/** Measures only, do not land: what the ways to make Joybot cheaper would save, set from the outside; he moves as he does now. */
@RunWith(AndroidJUnit4.class)
public class JoybotCostWaysTest extends JoybotCosts {
    @Test
    public void ways() throws Exception { cost(this::cases); }

    private void cases() throws Exception {
        measure("1 as it is");
        shot("1");
        ui(() -> room(true));
        measure("2 a box round him with room for all he does, three times his own, and nothing drawn outside it");
        shot("2");
        ui(() -> { room(false); card.setLayerType(View.LAYER_TYPE_HARDWARE, null); });
        measure("3 the card kept as one ready picture");
        shot("3");
        ui(() -> room(true));
        measure("4 both");
        shot("4");
        ui(() -> { room(false); card.setLayerType(View.LAYER_TYPE_NONE, null); bot.setVisibility(View.INVISIBLE); });
        measure("5 Joybot out of sight");
    }

    private int l, t, w, h;

    /** His box grown by his own size on every side, he himself staying where he is; the stage keeps each child inside its box. */
    private void room(boolean on) {
        ViewGroup stage = (ViewGroup) bot.getParent();
        if (on) { l = bot.getLeft(); t = bot.getTop(); w = bot.getWidth(); h = bot.getHeight(); }
        int mx = on ? w : 0, my = on ? h : 0;
        stage.setClipChildren(on);
        bot.measure(View.MeasureSpec.makeMeasureSpec(w + 2 * mx, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h + 2 * my, View.MeasureSpec.EXACTLY));
        bot.layout(l - mx, t - my, l + w + mx, t + h + my);
        for (int i = 0; i < bot.getChildCount(); i++) {   // (set by hand: a layout asked for would put the old box back)
            View v = bot.getChildAt(i);
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
            v.layout(mx, my, mx + w, my + h);
        }
    }
}