package com.fadcam.forensics.ui;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.fadcam.forensics.ui.view.SlantChip;
import com.fadcam.ui.faditor.SheetKit;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.ChipGroup;

import java.util.Locale;
import java.util.Map;

/**
 * What Detect's gallery shows and in what order: the order, one card for each moment, only the surest, films that are
 * still here or gone, and which kinds of thing. Every change shows on the wall behind it at once. Opened by the
 * gallery through its child fragment manager; the gallery holds the choices ({@link MomentSieve}).
 */
public final class MomentSheet extends BottomSheetDialogFragment {

    /** The gallery behind the sheet. */
    interface Wall {
        @NonNull MomentSieve sieve();
        @NonNull Map<String, Integer> kinds();
        int newMoments();
        void sieveChanged();
        void allSeen();
    }

    private LinearLayout content;
    /** In the title line, so it is on screen however long the list of kinds is. */
    private TextView all;

    @Override
    public int getTheme() { return R.style.CustomBottomSheetDialogTheme; }

    @NonNull
    @Override
    public Dialog onCreateDialog(@Nullable Bundle state) {
        Dialog dialog = super.onCreateDialog(state);
        SheetKit.install(dialog, null);
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle state) {
        Context c = requireContext();
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        SheetKit.Header header = SheetKit.header(c, getString(R.string.detect_sheet_title), null);
        all = SheetKit.pillButton(c, getString(R.string.detect_show_all), false, v -> {
            Wall wall = wall();
            if (wall == null) return;
            wall.sieve().showAll();
            changed();
        });
        header.addTrailing(all);
        header.addTrailing(SheetKit.closeButton(c, this::dismiss));
        root.addView(header.view);
        NestedScrollView scroll = new NestedScrollView(c);
        content = new LinearLayout(c);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll);
        fill();
        return SheetKit.fitNavBar(root);
    }

    @Nullable
    private Wall wall() {
        return getParentFragment() instanceof Wall ? (Wall) getParentFragment() : null;
    }

    private void changed() {
        Wall wall = wall();
        if (wall == null) return;
        wall.sieveChanged();
        fill();
    }

    private void fill() {
        Wall wall = wall();
        if (wall == null || content == null) return;
        Context c = requireContext();
        MomentSieve s = wall.sieve();
        content.removeAllViews();
        all.setVisibility(s.holdsBack() ? View.VISIBLE : View.INVISIBLE);

        content.addView(SheetKit.sectionLabel(c, getString(R.string.detect_sheet_order), 0));
        ChipGroup order = chips(c);
        orderChip(order, s, MomentSieve.Order.NEWEST, R.string.detect_order_newest);
        orderChip(order, s, MomentSieve.Order.OLDEST, R.string.detect_order_oldest);
        orderChip(order, s, MomentSieve.Order.SUREST, R.string.detect_order_surest);
        orderChip(order, s, MomentSieve.Order.MOST_PICTURES, R.string.detect_order_most);
        content.addView(order);

        content.addView(SheetKit.sectionLabel(c, getString(R.string.detect_sheet_show), 0));
        content.addView(tick(c, R.string.detect_one_card, R.string.detect_one_card_note, "layers",
                s.oneCardPerMoment, on -> s.oneCardPerMoment = on));
        content.addView(tick(c, R.string.detect_only_sure, R.string.detect_only_sure_note, "verified",
                s.onlySure, on -> s.onlySure = on));

        content.addView(SheetKit.sectionLabel(c, getString(R.string.detect_sheet_film), 0));
        ChipGroup film = chips(c);
        filmChip(film, s, MomentSieve.Film.ANY, R.string.detect_film_any);
        filmChip(film, s, MomentSieve.Film.HERE, R.string.detect_film_here);
        filmChip(film, s, MomentSieve.Film.GONE, R.string.detect_film_gone);
        content.addView(film);

        Map<String, Integer> kinds = wall.kinds();
        if (kinds.size() > 1 || !s.kinds.isEmpty()) {
            content.addView(SheetKit.sectionLabel(c, getString(R.string.detect_sheet_kinds), 0));
            ChipGroup group = chips(c);
            for (String kind : s.kinds) if (!kinds.containsKey(kind)) kinds.put(kind, 0);     // chosen, now none left
            for (Map.Entry<String, Integer> k : kinds.entrySet()) {
                String name = k.getKey().substring(0, 1).toUpperCase(Locale.getDefault()) + k.getKey().substring(1);
                group.addView(chip(group, name + "  " + k.getValue(), s.kinds.contains(k.getKey()), v -> {
                    if (!s.kinds.remove(k.getKey())) s.kinds.add(k.getKey());
                    changed();
                }));
            }
            content.addView(group);
        }

        int fresh = wall.newMoments();
        if (fresh > 0) {
            ChipGroup row = chips(c);
            row.setPadding(row.getPaddingLeft(), SheetKit.dp(c, 14), row.getPaddingRight(), 0);
            row.addView(SheetKit.pillButton(c, getResources().getQuantityString(R.plurals.detect_mark_seen, fresh, fresh), false, v -> {
                wall.allSeen();
                fill();
            }));
            content.addView(row);
        }
    }

    private ChipGroup chips(Context c) {
        ChipGroup g = new ChipGroup(c);
        g.setChipSpacingHorizontal(SheetKit.dp(c, 3));
        g.setChipSpacingVertical(SheetKit.dp(c, 6));
        g.setPadding(SheetKit.dp(c, 12), SheetKit.dp(c, 2), SheetKit.dp(c, 12), SheetKit.dp(c, 4));
        return g;
    }

    private SlantChip chip(ChipGroup g, CharSequence text, boolean on, View.OnClickListener tap) {
        SlantChip chip = (SlantChip) getLayoutInflater().inflate(R.layout.detect_sheet_chip, g, false);
        chip.setText(text);
        chip.setCheckable(true);
        chip.setChecked(on);
        SheetKit.label(chip, text);
        chip.setOnClickListener(tap);
        return chip;
    }

    private void orderChip(ChipGroup g, MomentSieve s, MomentSieve.Order order, int text) {
        g.addView(chip(g, getString(text), s.order == order, v -> {
            s.order = order;
            changed();
        }));
    }

    private void filmChip(ChipGroup g, MomentSieve s, MomentSieve.Film film, int text) {
        g.addView(chip(g, getString(text), s.film == film, v -> {
            s.film = film;
            changed();
        }));
    }

    private interface Set { void to(boolean on); }

    private View tick(Context c, int title, int note, String icon, boolean on, Set set) {
        MaterialCheckBox box = SheetKit.tickBox(c);
        box.setChecked(on);
        SheetKit.label(box, getString(title));
        LinearLayout row = SheetKit.detailRow(c, icon, com.fadcam.ui.faditor.Studio.INK_DIM,
                getString(title), getString(note), box, true);
        row.setOnClickListener(v -> box.toggle());
        box.setOnCheckedChangeListener((b, now) -> {
            set.to(now);
            row.post(this::changed);
        });
        return row;
    }
}
