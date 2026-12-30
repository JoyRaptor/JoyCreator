package cc.joycreator.joybot;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.ai.joybot.JoybotSheet;
import com.fadcam.ui.lobby.JoybotActs;
import com.fadcam.ui.lobby.JoybotFilm;
import com.fadcam.ui.lobby.JoybotView;

import java.util.Map;

/** "Joybot's look" in his settings: each look as he really is in it, the picked one ringed. */
public final class LookPicker {

    private LookPicker() {}

    public static void addTo(@NonNull Activity a, @NonNull LinearLayout root) {
        TextView head = words(a, 15f, Studio.INK);
        head.setText(R.string.joybot_look_title);
        head.setPadding(0, SheetKit.dp(a, 16), 0, SheetKit.dp(a, 6));
        root.addView(head);
        LinearLayout row = new LinearLayout(a);
        row.setId(R.id.joybot_look_row);
        root.addView(row);
        TextView when = words(a, 12f, Studio.INK_DIM);
        when.setText(R.string.joybot_look_when);
        when.setPadding(0, SheetKit.dp(a, 6), 0, 0);
        root.addView(when);

        JoybotView clay = card(a, row, JoybotLook.CLAY, R.string.joybot_look_clay);
        card(a, row, JoybotLook.DRAWN, R.string.joybot_look_drawn);
        mark(a, row);
        Context app = a.getApplicationContext();
        new Thread(() -> {
            JoybotActs acts = JoybotActs.shipped(app);
            JoybotActs.Act idle = acts == null ? null : acts.named("idle");
            Bitmap sheet = idle == null ? null : acts.openNow(idle);
            Map<JoybotView.Mood, JoybotFilm> own = JoybotSheet.load(app);
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                if (sheet != null) clay.setFilm(acts.film(idle, sheet));
                if (own.isEmpty()) return;
                JoybotSheet.dress(card(a, row, JoybotLook.OWN, R.string.joybot_look_own), own);
                mark(a, row);
            });
        }, "JoybotLooks").start();
    }

    private static JoybotView card(Activity a, LinearLayout row, JoybotLook look, int name) {
        LinearLayout card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(SheetKit.dp(a, 8), SheetKit.dp(a, 14), SheetKit.dp(a, 8), SheetKit.dp(a, 10));
        card.setTag(look);
        JoybotView him = new JoybotView(a);
        him.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        him.setClickable(false);
        card.addView(him, new LinearLayout.LayoutParams(SheetKit.dp(a, 64), SheetKit.dp(a, 72)));
        TextView t = words(a, 13f, Studio.INK);
        t.setText(name);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, SheetKit.dp(a, 8), 0, 0);
        card.addView(t);
        SheetKit.label(card, a.getString(name));
        SheetKit.press(card);
        card.setOnClickListener(v -> {
            look.wear(a);
            mark(a, row);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (row.getChildCount() > 0) lp.setMarginStart(SheetKit.dp(a, 8));
        row.addView(card, lp);
        return him;
    }

    private static void mark(Activity a, LinearLayout row) {
        JoybotLook now = JoybotLook.now(a);
        // Without a sheet of their own, that choice shows him in clay.
        if (now == JoybotLook.OWN && row.findViewWithTag(JoybotLook.OWN) == null) now = JoybotLook.CLAY;
        for (int i = 0; i < row.getChildCount(); i++) {
            View card = row.getChildAt(i);
            boolean on = card.getTag() == now;
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(SheetKit.dp(a, 18));
            g.setColor(Studio.RAISED);
            if (on) g.setStroke(SheetKit.dp(a, 2), Studio.ARMED);
            card.setBackground(g);
            card.setSelected(on);
        }
    }

    private static TextView words(Context c, float sp, int colour) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(colour);
        return t;
    }
}
