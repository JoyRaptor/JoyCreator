package com.fadcam.forensics.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.Gravity;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogGeometry;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.library.LibraryViews;
import com.fadcam.ui.lobby.SlantDrawable;
import com.fadcam.ui.type.Type;

import java.util.Locale;

/** All, people, vehicles, pets and objects, each with how many there are: the Library's chips, in Detect's own kinds. */
@SuppressLint("ViewConstructor")
final class MomentChips extends HorizontalScrollView {

    interface Choice { void type(@Nullable KindStyle type); }

    private final Chip[] chips = new Chip[KindStyle.values().length + 1];

    MomentChips(@NonNull Context c, @NonNull Choice choice) {
        super(c);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        LinearLayout row = new LinearLayout(c);
        row.setPadding(SheetKit.dp(c, 12), 0, SheetKit.dp(c, 12), 0);
        addView(row);
        int[] ids = {R.id.chip_gallery_all, R.id.chip_gallery_person, R.id.chip_gallery_vehicle, R.id.chip_gallery_pet, R.id.chip_gallery_object};
        for (int i = 0; i < chips.length; i++) {
            KindStyle k = i == 0 ? null : KindStyle.values()[i - 1];
            chips[i] = new Chip(c, k);
            chips[i].box.setId(ids[i]);
            chips[i].box.setOnClickListener(v -> choice.type(k));
            row.addView(chips[i].box);
        }
    }

    /** {@code counts}: of each kind, in {@link KindStyle}'s order. */
    void show(@NonNull int[] counts, @Nullable KindStyle chosen) {
        int all = 0;
        for (int n : counts) all += n;
        for (Chip chip : chips) chip.show(chip.kind == null ? all : counts[chip.kind.ordinal()], chip.kind == chosen);
    }

    private static final class Chip {
        final KindStyle kind;
        final LinearLayout box;
        final TextView sign, name, count;

        Chip(Context c, KindStyle kind) {
            this.kind = kind;
            box = new LinearLayout(c);
            box.setGravity(Gravity.CENTER_VERTICAL);
            int side = SheetKit.dp(c, DialogGeometry.LEAN) / 2 + SheetKit.dp(c, 8);
            box.setPadding(side, 0, side, 0);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, SheetKit.dp(c, 34));
            p.setMarginEnd(SheetKit.dp(c, 3));
            box.setLayoutParams(p);
            box.setClickable(true);
            box.setFocusable(true);
            SheetKit.press(box);
            sign = LibraryViews.glyph(c, 15, Studio.INK_DIM);
            sign.setText(kind == null ? "apps" : kind.sign);
            sign.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            box.addView(sign, new LinearLayout.LayoutParams(SheetKit.dp(c, 18), SheetKit.dp(c, 18)));
            name = LibraryViews.line(c, 12, Studio.INK_DIM, false, Type.MEDIUM);
            name.setText(kind == null ? R.string.forensics_filter_all : kind.name);
            name.setPadding(SheetKit.dp(c, 5), 0, SheetKit.dp(c, 6), 0);
            box.addView(name);
            count = LibraryViews.line(c, 10, Studio.INK_FAINT, true, Type.MEDIUM);
            box.addView(count);
        }

        void show(int n, boolean on) {
            Context c = box.getContext();
            boolean none = n == 0 && kind != null;
            int from = !on ? Studio.RAISED : kind == null ? Studio.ARMED_LIGHT : kind.from;
            int to = !on ? Studio.RAISED : kind == null ? Studio.ARMED : kind.to;
            box.setBackground(new SlantDrawable(from, to, SheetKit.dp(c, DialogGeometry.LEAN), SheetKit.dp(c, DialogGeometry.ROUND_OVER), kind == null, false));
            sign.setTextColor(on ? Studio.GROUND : none ? Studio.INK_OFF : kind == null ? Studio.INK_DIM : kind.from);
            name.setTextColor(on ? Studio.GROUND : none ? Studio.INK_OFF : Studio.INK_DIM);
            Type.body(name, on ? Type.SEMIBOLD : Type.MEDIUM);
            count.setText(String.format(Locale.getDefault(), "%d", n));
            count.setTextColor(on ? Studio.alpha(Studio.GROUND, 0xB3) : none ? Studio.INK_OFF : Studio.INK_FAINT);
            box.setSelected(on);
            SheetKit.label(box, c.getString(R.string.forensics_filter_with_count, name.getText(), n));
        }
    }
}
