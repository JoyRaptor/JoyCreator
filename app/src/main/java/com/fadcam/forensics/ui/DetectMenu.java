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
import com.fadcam.ui.faditor.Studio;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.ChipGroup;

import java.util.Locale;

/**
 * Detect's menu: what happened when, all pictures as one file, and how the wall looks. The look changes behind the sheet at
 * once, and what Detect keeps is said at its foot (FR1-d5). Opened through the child fragment manager of a {@link Room}.
 */
public final class DetectMenu extends BottomSheetDialogFragment {

    interface Room {
        void openActivity();
        void openExport();
        /** How our own wall looks; null in the classic gallery, which is then asked as a {@link ClassicWall}. */
        @Nullable WallLook look();
        void lookChanged();
        /** Another wall was chosen: the room shows it. */
        void wallChosen();
    }

    /** The classic gallery's own look, set from this menu while that gallery is the one that opens. */
    interface ClassicWall {
        boolean pinboard();
        void pinboard(boolean on);
        boolean covered();
        void covered(boolean on);
        void chooseClip();
        void chooseTape();
    }

    private LinearLayout look;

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
        look = new LinearLayout(c);
        look.setOrientation(LinearLayout.VERTICAL);
        fill(c);
        all.addView(look);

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

    /** Everything about how the wall looks. A tap shows on the wall behind the sheet at once. */
    private void fill(Context c) {
        Room room = room();
        if (room == null) return;
        WallLook w = room.look();
        look.removeAllViews();
        if (w == null) {
            classic(c, room);
            choices(c, room);
            return;
        }
        ChipGroup looks = chips(c);
        chip(looks, getString(R.string.detect_look_cards), w.look == WallLook.Look.CARDS, () -> w.look = WallLook.Look.CARDS);
        chip(looks, getString(R.string.detect_look_pictures), w.look == WallLook.Look.PICTURES, () -> w.look = WallLook.Look.PICTURES);
        chip(looks, getString(R.string.smart_detection_pinboard_title), w.look == WallLook.Look.PINBOARD, () -> w.look = WallLook.Look.PINBOARD);
        look.addView(looks);
        if (w.look == WallLook.Look.PINBOARD) {
            ChipGroup pins = chips(c);
            chip(pins, getString(R.string.forensics_clip_black), !w.redClip, () -> w.redClip = false).setPicture(new PinArt.Clip(c, false));
            chip(pins, getString(R.string.forensics_clip_red), w.redClip, () -> w.redClip = true).setPicture(new PinArt.Clip(c, true));
            chip(pins, getString(R.string.forensics_tape_torn), !w.wholeTape, () -> w.wholeTape = false).setPicture(new PinArt.Tape(c, true));
            chip(pins, getString(R.string.forensics_tape_classic), w.wholeTape, () -> w.wholeTape = true).setPicture(new PinArt.Tape(c, false));
            look.addView(pins);
        }
        look.addView(SheetKit.sectionLabel(c, getString(R.string.detect_look_across), 0));
        ChipGroup across = chips(c);
        for (int i = 1; i <= WallLook.MOST_ACROSS; i++) {
            int n = i;
            int shown = WallLook.onAWall(n, getResources().getConfiguration().screenWidthDp);
            chip(across, String.format(Locale.getDefault(), "%d", shown), w.across == n, () -> w.across = n);
        }
        look.addView(across);
        look.addView(SheetKit.sectionLabel(c, getString(R.string.detect_look_headings), 0));
        ChipGroup bands = chips(c);
        chip(bands, getString(R.string.detect_look_days), !w.byMonth, () -> w.byMonth = false);
        chip(bands, getString(R.string.detect_look_months), w.byMonth, () -> w.byMonth = true);
        look.addView(bands);
        look.addView(tick(c, "visibility_off", R.string.detect_menu_cover, R.string.detect_menu_cover_note, w.covered, on -> {
            w.covered = on;
            room.lookChanged();
        }));
        choices(c, room);
    }

    /** The classic gallery's look: covered pictures, the pinboard and, on it, the clip and the tape. */
    private void classic(Context c, Room room) {
        if (!(room instanceof ClassicWall)) return;
        ClassicWall wall = (ClassicWall) room;
        look.addView(tick(c, "visibility_off", R.string.detect_menu_cover, R.string.detect_menu_cover_note, wall.covered(), wall::covered));
        look.addView(tick(c, "push_pin", R.string.smart_detection_pinboard_title, R.string.smart_detection_pinboard_note, wall.pinboard(), on -> {
            wall.pinboard(on);
            fill(requireContext());
        }));
        if (!wall.pinboard()) return;
        look.addView(way(c, "attach_file", R.string.forensics_clip_style_title, wall::chooseClip));
        look.addView(way(c, "label", R.string.forensics_tape_style_title, wall::chooseTape));
    }

    private View way(Context c, String icon, int title, Runnable go) {
        LinearLayout row = SheetKit.detailRow(c, icon, Studio.INK_DIM, getString(title), null, SheetKit.chevron(c), true);
        row.setOnClickListener(v -> {
            dismiss();
            go.run();
        });
        return row;
    }

    /** Which wall and which pages open: ours or the classic ones. */
    private void choices(Context c, Room room) {
        look.addView(SheetKit.sectionLabel(c, getString(R.string.detect_choice_heading), 0));
        View wall = tick(c, "grid_view", R.string.detect_choice_wall, R.string.detect_choice_wall_note, DetectChoice.newWall(c), on -> {
            DetectChoice.setNewWall(c, on);
            dismiss();
            room.wallChosen();
        });
        wall.setId(R.id.detect_choice_wall);
        look.addView(wall);
        View pages = tick(c, "history", R.string.detect_choice_pages, R.string.detect_choice_pages_note, DetectChoice.classicPages(c), on -> DetectChoice.setClassicPages(c, on));
        pages.setId(R.id.detect_choice_pages);
        look.addView(pages);
    }

    private static ChipGroup chips(Context c) {
        ChipGroup g = new ChipGroup(c);
        g.setChipSpacingHorizontal(SheetKit.dp(c, 3));
        g.setChipSpacingVertical(SheetKit.dp(c, 6));
        g.setPadding(SheetKit.dp(c, 12), SheetKit.dp(c, 4), SheetKit.dp(c, 12), SheetKit.dp(c, 6));
        return g;
    }

    private SlantChip chip(ChipGroup g, String name, boolean on, Runnable choose) {
        SlantChip chip = (SlantChip) getLayoutInflater().inflate(R.layout.detect_sheet_chip, g, false);
        chip.setText(name);
        chip.setCheckable(true);
        chip.setChecked(on);
        SheetKit.label(chip, name);
        chip.setOnClickListener(v -> {
            Room room = room();
            if (room == null) return;
            choose.run();
            room.lookChanged();
            fill(requireContext());
        });
        g.addView(chip);
        return chip;
    }
}
