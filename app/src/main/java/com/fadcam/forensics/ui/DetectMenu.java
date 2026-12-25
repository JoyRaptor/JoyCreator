package com.fadcam.forensics.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.forensics.ui.view.SlantChip;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.ChipGroup;

/**
 * Detect's menu: what happened when, all pictures as one file, and how the wall looks. The look changes behind the sheet at
 * once, and what Detect keeps is said at its foot (FR1-d5). Opened through the child fragment manager of a {@link Room}.
 */
public final class DetectMenu extends BottomSheetDialogFragment {

    interface Room {
        void openActivity();
        void openExport();
        @Nullable ForensicsGalleryFragment wall();
    }

    private LinearLayout pins;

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
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(c);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(c, 16));
        SheetKit.Header header = SheetKit.header(c, getString(R.string.forensic_intelligence_title), null);
        TextView close = SheetKit.closeButton(c, this::dismiss);
        close.setId(R.id.detect_menu_close);
        header.addTrailing(close);
        root.addView(header.view);
        NestedScrollView scroll = new NestedScrollView(c);
        LinearLayout all = new LinearLayout(c);
        all.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(all);
        root.addView(scroll);

        all.addView(door(c, "timeline", R.string.forensics_insights_title, R.string.detect_menu_activity_note, Room::openActivity));
        all.addView(door(c, "archive", R.string.detect_export_title, R.string.detect_menu_export_note, Room::openExport));

        all.addView(SheetKit.sectionLabel(c, getString(R.string.detect_menu_look), 0));
        all.addView(tick(c, "visibility_off", R.string.detect_menu_cover, R.string.detect_menu_cover_note,
                prefs.isLabHideThumbnailsEnabled(), on -> {
                    prefs.setLabHideThumbnailsEnabled(on);
                    ForensicsGalleryFragment wall = wall();
                    if (wall != null) wall.refreshHideThumbnails(on);
                }));
        boolean board = prefs.sharedPreferences.getBoolean(ForensicsGalleryAdapter.PREF_PINBOARD, false);
        all.addView(tick(c, "push_pin", R.string.smart_detection_pinboard_title, R.string.smart_detection_pinboard_note, board, on -> {
            prefs.sharedPreferences.edit().putBoolean(ForensicsGalleryAdapter.PREF_PINBOARD, on).apply();
            pins.setVisibility(on ? View.VISIBLE : View.GONE);
            ForensicsGalleryFragment wall = wall();
            if (wall != null) wall.refreshPinboard(on);
        }));
        pins = new LinearLayout(c);
        pins.setOrientation(LinearLayout.VERTICAL);
        pins.setVisibility(board ? View.VISIBLE : View.GONE);
        pins(c);
        all.addView(pins);

        TextView about = SheetKit.subtitle(c, getString(R.string.detect_menu_about));
        about.setSingleLine(false);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(SheetKit.dp(c, 18), SheetKit.dp(c, 14), SheetKit.dp(c, 18), 0);
        all.addView(about, p);
        return SheetKit.fitNavBar(root);
    }

    @Nullable
    private Room room() {
        return getParentFragment() instanceof Room ? (Room) getParentFragment() : null;
    }

    @Nullable
    private ForensicsGalleryFragment wall() {
        return room() == null ? null : room().wall();
    }

    private interface Way { void go(@NonNull Room room); }

    private View door(Context c, String icon, int title, int note, Way way) {
        LinearLayout row = SheetKit.detailRow(c, icon, Studio.INK_DIM, getString(title), getString(note), SheetKit.chevron(c), true);
        row.setOnClickListener(v -> {
            Room room = room();
            dismiss();
            if (room != null) way.go(room);
        });
        return row;
    }

    private interface Set { void to(boolean on); }

    private static View tick(Context c, String icon, int title, int note, boolean on, Set set) {
        MaterialCheckBox box = SheetKit.tickBox(c);
        box.setChecked(on);
        SheetKit.label(box, c.getString(title));
        LinearLayout row = SheetKit.detailRow(c, icon, Studio.INK_DIM, c.getString(title), c.getString(note), box, true);
        row.setOnClickListener(v -> box.toggle());
        box.setOnCheckedChangeListener((b, now) -> set.to(now));
        return row;
    }

    /** The pinboard's clips and tapes, each with its picture. */
    private void pins(Context c) {
        ForensicsGalleryFragment wall = wall();
        if (wall == null) return;
        ChipGroup g = new ChipGroup(c);
        g.setSingleSelection(false);
        g.setChipSpacingHorizontal(SheetKit.dp(c, 3));
        g.setChipSpacingVertical(SheetKit.dp(c, 6));
        g.setPadding(SheetKit.dp(c, 12), SheetKit.dp(c, 6), SheetKit.dp(c, 12), SheetKit.dp(c, 4));
        SlantChip black = pin(g, R.string.forensics_clip_black, R.drawable.binder_clip_glossy_black_asset);
        SlantChip red = pin(g, R.string.forensics_clip_red, R.drawable.binder_clip_red_asset);
        SlantChip torn = pin(g, R.string.forensics_tape_torn, R.drawable.forensics_index_tape);
        SlantChip classic = pin(g, R.string.forensics_tape_classic, R.drawable.forensics_index_tape_alt);
        Runnable show = () -> {
            boolean isRed = ForensicsGalleryAdapter.CLIP_STYLE_RED.equals(wall.getClipStyle());
            boolean isClassic = ForensicsGalleryAdapter.TAPE_STYLE_CLASSIC.equals(wall.getTapeStyle());
            black.setChecked(!isRed);
            red.setChecked(isRed);
            torn.setChecked(!isClassic);
            classic.setChecked(isClassic);
        };
        clip(black, wall, ForensicsGalleryAdapter.CLIP_STYLE_BLACK, show);
        clip(red, wall, ForensicsGalleryAdapter.CLIP_STYLE_RED, show);
        tape(torn, wall, ForensicsGalleryAdapter.TAPE_STYLE_TORN, show);
        tape(classic, wall, ForensicsGalleryAdapter.TAPE_STYLE_CLASSIC, show);
        show.run();
        pins.addView(g);
    }

    private static void clip(SlantChip chip, ForensicsGalleryFragment wall, String style, Runnable show) {
        chip.setOnClickListener(v -> {
            wall.applyClipStyleFromHost(style);
            show.run();
        });
    }

    private static void tape(SlantChip chip, ForensicsGalleryFragment wall, String style, Runnable show) {
        chip.setOnClickListener(v -> {
            wall.applyTapeStyleFromHost(style);
            show.run();
        });
    }

    private SlantChip pin(ChipGroup g, int name, int picture) {
        SlantChip chip = (SlantChip) getLayoutInflater().inflate(R.layout.detect_sheet_chip, g, false);
        chip.setText(name);
        chip.setCheckable(true);
        Drawable d = ResourcesCompat.getDrawable(getResources(), picture, requireContext().getTheme());
        if (d != null) chip.setPicture(d);
        SheetKit.label(chip, getString(name));
        g.addView(chip);
        return chip;
    }
}
