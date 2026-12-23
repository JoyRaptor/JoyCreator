package com.fadcam.ui.faditor;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.widget.NestedScrollView;

import com.fadcam.R;
import com.fadcam.ui.faditor.tools.SnapSettings;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.materialswitch.MaterialSwitch;

/**
 * The magnet's panel: hold the magnet to choose WHAT snaps and HOW STRONGLY (JoyRaptor,
 * 2026-09-24). The magnet itself is the master switch at the top; each row below keeps its own
 * setting when the magnet is off, so turning the magnet back on restores exactly what was set.
 * Everything writes {@link SnapSettings} straight away; there is nothing to confirm.
 */
public class SnapSettingsSheet extends BottomSheetDialogFragment {

    /**
     * The rows shown, in order. A kind is listed only once a surface really reads it: a
     * switch that changes nothing is worse than no switch.
     */
    static final SnapSettings.Kind[] SHOWN = {
            SnapSettings.Kind.TIMELINE_EDGES,
            SnapSettings.Kind.BEATS,
            SnapSettings.Kind.CANVAS,
            SnapSettings.Kind.OBJECTS,
            SnapSettings.Kind.ROTATION,
    };

    @NonNull
    public static SnapSettingsSheet newInstance() { return new SnapSettingsSheet(); }

    @Override
    public int getTheme() { return R.style.CustomBottomSheetDialogTheme; }

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        Dialog dialog = super.onCreateDialog(savedInstanceState);
        SheetKit.install(dialog, null);
        return dialog;
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        final Context ctx = requireContext();
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(0, 0, 0, SheetKit.dp(ctx, 20));

        SheetKit.Header header = SheetKit.header(ctx, getString(R.string.snap_title), null);
        header.addTrailing(SheetKit.closeButton(ctx, this::dismiss));
        root.addView(header.view);

        NestedScrollView scroll = new NestedScrollView(ctx);
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll);

        // The magnet, as the first row: the same switch the transport button flips.
        final java.util.List<View> kindRows = new java.util.ArrayList<>();
        com.google.android.material.checkbox.MaterialCheckBox master = SheetKit.tickBox(ctx);
        master.setChecked(SnapSettings.master(ctx));
        SheetKit.label(master, getString(R.string.snap_master));
        master.setOnCheckedChangeListener((b, on) -> {
            SnapSettings.setMaster(ctx, on);
            for (View r : kindRows) r.setAlpha(on ? 1f : 0.45f);
        });
        content.addView(line(ctx, R.string.snap_master, R.string.snap_master_desc, null, master));

        for (SnapSettings.Kind k : SHOWN) {
            View row = kindRow(ctx, k);
            row.setAlpha(SnapSettings.master(ctx) ? 1f : 0.45f);
            kindRows.add(row);
            content.addView(row);
        }
        TextView hint = SheetKit.subtitle(ctx, getString(R.string.snap_hold_hint));
        content.addView(hint);
        return SheetKit.fitNavBar(root);
    }

    /**
     * One line: the name (hold it for what it does), Gentle / Normal / Strong where the surface reads a strength, and
     * the tick. Rotation has its angle steps on a second line.
     */
    @NonNull
    private View kindRow(@NonNull Context ctx, @NonNull SnapSettings.Kind k) {
        com.google.android.material.checkbox.MaterialCheckBox sw = SheetKit.tickBox(ctx);
        sw.setChecked(SnapSettings.kindOn(ctx, k));
        SheetKit.label(sw, getString(titleOf(k)));

        // Strength only where the surface reads it (SnapSettings.reach); elsewhere the chips
        // would be controls that change nothing.
        LinearLayout chips = null;
        if (SnapSettings.hasStrength(k)) {
            chips = new LinearLayout(ctx);
            chips.setOrientation(LinearLayout.HORIZONTAL);
            final int[] labels = {R.string.snap_gentle, R.string.snap_normal, R.string.snap_strong};
            final TextView[] strength = new TextView[labels.length];
            for (int i = 0; i < labels.length; i++) {
                final int s = i;
                TextView c = smallChip(ctx, getString(labels[i]), getString(R.string.snap_strength_desc, getString(labels[i])));
                c.setOnClickListener(v -> {
                    SnapSettings.setStrength(ctx, k, s);
                    for (int j = 0; j < strength.length; j++) SheetKit.setChipSelected(strength[j], j == s);
                });
                SheetKit.setChipSelected(c, SnapSettings.strength(ctx, k) == s);
                strength[i] = c;
                chips.addView(c);
            }
        }

        LinearLayout block = line(ctx, titleOf(k), descOf(k), chips, sw);
        LinearLayout steps = null;
        if (k == SnapSettings.Kind.ROTATION) {
            steps = new LinearLayout(ctx);
            steps.setOrientation(LinearLayout.HORIZONTAL);
            steps.setGravity(Gravity.END);
            final TextView[] stepChips = new TextView[SnapSettings.ROTATION_STEPS.length];
            for (int i = 0; i < stepChips.length; i++) {
                final int deg = SnapSettings.ROTATION_STEPS[i];
                final int idx = i;
                TextView c = smallChip(ctx, deg + "°", getString(R.string.snap_rotation_step_desc, deg));
                c.setOnClickListener(v -> {
                    SnapSettings.setRotationStepDeg(ctx, deg);
                    for (int j = 0; j < stepChips.length; j++) {
                        SheetKit.setChipSelected(stepChips[j], j == idx);
                    }
                });
                SheetKit.setChipSelected(c, SnapSettings.rotationStepDeg(ctx) == deg);
                stepChips[i] = c;
                steps.addView(c);
            }
            block.addView(steps, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        // The chips dim with their tick.
        final View[] chipRows = {chips, steps};
        for (View r : chipRows) if (r != null) r.setAlpha(sw.isChecked() ? 1f : 0.45f);
        sw.setOnCheckedChangeListener((b, on) -> {
            SnapSettings.setKindOn(ctx, k, on);
            for (View r : chipRows) if (r != null) r.setAlpha(on ? 1f : 0.45f);
        });
        return block;
    }

    /** A card with one line: name, the choices if any, the tick. A second line may be added under it. */
    @NonNull
    private LinearLayout line(@NonNull Context ctx, int title, int desc, @Nullable View choices, @NonNull View tick) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable(); pill.setColor(Studio.RAISED); pill.setCornerRadius(SheetKit.dp(ctx, 26)); card.setBackground(pill);
        card.setPadding(SheetKit.dp(ctx, 12), SheetKit.dp(ctx, 6), SheetKit.dp(ctx, 8), SheetKit.dp(ctx, 6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(SheetKit.dp(ctx, 12), SheetKit.dp(ctx, 3), SheetKit.dp(ctx, 12), SheetKit.dp(ctx, 3));
        card.setLayoutParams(lp);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(SheetKit.dp(ctx, 40));
        TextView name = new TextView(ctx);
        name.setText(title);
        name.setTextColor(Studio.INK);
        name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f);
        name.setMaxLines(2);
        name.setMinHeight(SheetKit.dp(ctx, 40));
        name.setGravity(Gravity.CENTER_VERTICAL);
        SheetKit.label(name, getString(desc));
        name.setLongClickable(true);
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (choices != null) row.addView(choices);
        row.addView(tick);
        card.addView(row);
        return card;
    }

    @NonNull
    private static TextView smallChip(@NonNull Context ctx, @NonNull String text, @NonNull String hover) {
        TextView c = SheetKit.chip(ctx, text);
        c.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f);
        c.setPadding(SheetKit.dp(ctx, 8), SheetKit.dp(ctx, 4), SheetKit.dp(ctx, 8), SheetKit.dp(ctx, 4));
        SheetKit.label(c, hover);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(SheetKit.dp(ctx, 4));
        c.setLayoutParams(lp);
        return c;
    }

    private static int titleOf(@NonNull SnapSettings.Kind k) {
        switch (k) {
            case TIMELINE_EDGES: return R.string.snap_timeline_edges;
            case BEATS:          return R.string.snap_beats;
            case CANVAS:         return R.string.snap_canvas;
            case OBJECTS:        return R.string.snap_objects;
            default:             return R.string.snap_rotation;
        }
    }

    private static int descOf(@NonNull SnapSettings.Kind k) {
        switch (k) {
            case TIMELINE_EDGES: return R.string.snap_timeline_edges_desc;
            case BEATS:          return R.string.snap_beats_desc;
            case CANVAS:         return R.string.snap_canvas_desc;
            case OBJECTS:        return R.string.snap_objects_desc;
            default:             return R.string.snap_rotation_desc;
        }
    }
}
