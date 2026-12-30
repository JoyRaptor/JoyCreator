package cc.joycreator.library;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

/** P124: the first tab of a card that lies on top of the video: its words, and My online library. */
public final class CardTab {
    private CardTab() { }

    @NonNull
    public static View build(@NonNull Context c, @NonNull Runnable words, @NonNull Runnable library) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        float d = c.getResources().getDisplayMetrics().density;
        v.setPadding(Math.round(11 * d), 0, Math.round(11 * d), Math.round(10 * d));
        LinearLayout row = ObjectDrawer.Kit.row(c);
        row.addView(chip(c, R.string.card_words, R.string.card_words_tip, words), ObjectDrawer.Kit.chipLp(c));
        row.addView(chip(c, R.string.card_way_in, R.string.card_way_in_tip, library), ObjectDrawer.Kit.chipLp(c));
        v.addView(row);
        return v;
    }

    @NonNull
    private static TextView chip(@NonNull Context c, int says, int tip, @NonNull Runnable does) {
        TextView t = ObjectDrawer.Kit.chip(c, c.getString(says));
        ObjectDrawer.Kit.describe(t, c.getString(tip));
        t.setOnClickListener(x -> does.run());
        return t;
    }
}
