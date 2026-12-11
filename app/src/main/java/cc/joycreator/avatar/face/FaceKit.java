package cc.joycreator.avatar.face;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.appcompat.widget.TooltipCompat;

import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;

import cc.joycreator.avatar.ui.RoomChip;
import cc.joycreator.avatar.ui.RoomType;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * The face mask card's small parts (FACE-2): the room's chips, words, a slider that makes its change when the finger lifts (one
 * undo step a slide), a tick box for on/off, and the name box. Greys only from {@link Studio}; every control has a hover label.
 */
final class FaceKit {
    private FaceKit() {}

    interface Value {
        void set(double v);
    }

    interface Words {
        String of(double v);
    }

    static int px(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** ON = solid cyan with the label punched out; off = the zinc pill. */
    static TextView chip(Context c, String text, boolean on, String hover, View.OnClickListener tap) {
        TextView t = RoomChip.make(c, text, on, hover, tap);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) t.getLayoutParams();
        lp.topMargin = px(c, 4);
        lp.rightMargin = px(c, 6);
        return t;
    }

    static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        return r;
    }

    /** A row of chips that scrolls sideways (it fades at its edge, never a cut chip). */
    static HorizontalScrollView scroll(LinearLayout r) {
        HorizontalScrollView hs = RoomChip.fadeEdges(new HorizontalScrollView(r.getContext()));
        hs.addView(r);
        return hs;
    }

    static TextView label(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(11);
        t.setTextColor(Studio.INK_FAINT);
        t.setPadding(0, px(c, 10), 0, px(c, 2));
        return RoomType.label(t);
    }

    static TextView body(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(SheetKit.DESC_SP);
        t.setTextColor(Studio.INK_DIM);
        t.setPadding(0, px(c, 4), 0, px(c, 6));
        return RoomType.body(t);
    }

    /** A heading inside the card (a step of a pose, the turn box). */
    static TextView heading(Context c, String s) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(13);
        t.setTextColor(Studio.INK);
        t.setPadding(0, px(c, 10), 0, 0);
        return RoomType.heading(t);
    }

    /**
     * A slider from {@code min} to {@code max} by {@code step}: its words follow the finger ({@code live} too, when given: a view
     * change, no step); {@code done} makes the change when the finger lifts.
     */
    static View slider(Context c, String title, double now, double min, double max, double step, String hover, Words words, Value live, Value done) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(c);
        t.setTextSize(12);
        t.setTextColor(Studio.INK_DIM);
        t.setText(title + "  " + words.of(now));
        row.addView(t, new LinearLayout.LayoutParams(px(c, 150), LinearLayout.LayoutParams.WRAP_CONTENT));
        int n = (int) Math.round((max - min) / step);
        SeekBar sb = new SeekBar(c);
        sb.setMax(n);
        sb.setProgress((int) Math.round((Math.max(min, Math.min(max, now)) - min) / step));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean user) {
                double v = min + p * step;
                t.setText(title + "  " + words.of(v));
                if (user && live != null) live.set(v);
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                if (done != null) done.set(Math.round((min + s.getProgress() * step) * 1000) / 1000.0);
            }
        });
        TooltipCompat.setTooltipText(sb, hover);
        sb.setContentDescription(hover);
        row.addView(sb, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    /** On/off is a tick box (the owner, 11-21), with its hover label. */
    static CompoundButton tick(Context c, String text, boolean on, String hover, java.util.function.Consumer<Boolean> set) {
        CompoundButton b = SheetKit.tickBox(c);
        b.setText(text);
        b.setTextColor(Studio.INK);
        b.setChecked(on);
        TooltipCompat.setTooltipText(b, hover);
        b.setContentDescription(hover);
        b.setOnCheckedChangeListener((v, now) -> set.accept(now));
        return b;
    }

    /** The room's own name box (a Studio dialog with one line); {@code done} only when OK is pressed. */
    static void askName(Context c, int title, String now, java.util.function.Consumer<String> done) {
        EditText name = new EditText(c);
        name.setSingleLine(true);
        name.setText(now);
        name.setSelectAllOnFocus(true);
        com.fadcam.ui.faditor.StudioDialog.builder(c).kind(DialogKind.NAME).setTitle(title).setView(name)
                .setPositiveButton(android.R.string.ok, (d, w) -> done.accept(name.getText().toString().trim()))
                .setNegativeButton(android.R.string.cancel, null).show();
    }
}
