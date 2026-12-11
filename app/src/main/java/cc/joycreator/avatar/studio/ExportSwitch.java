package cc.joycreator.avatar.studio;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import java.util.function.IntConsumer;

/**
 * The pilot's {@code .seg} switch (tools/avatarlab/index.html): equals side by side in one raised pill, the chosen one solid cyan
 * with its words cut out to the ground colour (house rule: a sliding switch for equal choices, never tick boxes). Lane F, checklist
 * item 40: Export's Joy Creator file / One frame / Video.
 */
public final class ExportSwitch {
    private ExportSwitch() {}

    /** The segments, in order; {@code pick} hears the index of the one tapped (it is lit before {@code pick} runs). */
    @NonNull
    public static LinearLayout build(@NonNull Context c, @NonNull String[] labels, @NonNull String[] hovers, int chosen,
                                     @NonNull IntConsumer pick) {
        LinearLayout track = new LinearLayout(c);
        int two = SheetKit.dp(c, 2);
        track.setPadding(two, two, two, two);
        track.setBackground(pill(Studio.RAISED, c));
        TextView[] segs = new TextView[labels.length];
        for (int i = 0; i < labels.length; i++) {
            final int k = i;
            TextView t = new TextView(c);
            t.setText(labels[i]);
            t.setSingleLine(true);
            t.setGravity(Gravity.CENTER);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            com.fadcam.ui.type.Type.body(t, com.fadcam.ui.type.Type.SEMIBOLD);
            int side = SheetKit.dp(c, 12);
            t.setPadding(side, 0, side, 0);
            TooltipCompat.setTooltipText(t, hovers[i]);
            t.setContentDescription(labels[i] + ": " + hovers[i]);
            SheetKit.press(t);
            t.setOnClickListener(v -> {
                paint(c, segs, k);
                pick.accept(k);
            });
            segs[i] = t;
            track.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, SheetKit.dp(c, 32)));      // Studio's chip height (look ruling 12-11: was 28)
        }
        paint(c, segs, chosen);
        return track;
    }

    private static void paint(Context c, TextView[] segs, int on) {
        for (int i = 0; i < segs.length; i++) {
            boolean lit = i == on;
            segs[i].setSelected(lit);
            segs[i].setTextColor(lit ? Studio.GROUND : Studio.INK_DIM);
            segs[i].setBackground(lit ? pill(Studio.ARMED, c) : null);
        }
    }

    private static GradientDrawable pill(int fill, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(SheetKit.dp(c, 999));
        return g;
    }
}
