package com.fadcam.ui.faditor.layers;

import android.content.Context;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.model.SoundGroups;

/**
 * W1-P020: the "Sound group" sheet a sound lane's menu opens. Pick a group for the lane (or none,
 * or a new one), and set that group's level and mute. Changes are heard at once; the whole visit
 * is one undo step (the host records it from the snapshot it is handed back).
 */
public final class SoundGroupSheet {

    public interface Host {
        /** Something changed: push the new volumes to the live players. */
        void onLive();
        /** The sheet closed; {@code before} is the groups as they were when it opened. */
        void onClosed(@NonNull SoundGroups before);
    }

    private SoundGroupSheet() {}

    public static void show(@NonNull Context c, @NonNull SoundGroups groups, @NonNull String laneId,
                            @NonNull Host host) {
        final SoundGroups before = groups.copy();
        float d = c.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);
        LinearLayout root = new LinearLayout(c);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, Math.round(4 * d), pad, pad);
        LinearLayout choices = new LinearLayout(c);
        choices.setOrientation(LinearLayout.VERTICAL);
        root.addView(choices);
        LinearLayout controls = new LinearLayout(c);
        controls.setOrientation(LinearLayout.VERTICAL);
        root.addView(controls);

        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            choices.removeAllViews();
            controls.removeAllViews();
            String mine = groups.groupOf(laneId);
            choices.addView(row(c, d, c.getString(R.string.studio_sound_group_none), mine == null, () -> {
                groups.send(laneId, null);
                host.onLive();
                rebuild[0].run();
            }));
            for (SoundGroups.Group g : groups.all()) {
                final String name = g.name;
                int lanes = groups.lanesOf(name).size();
                String label = c.getResources().getQuantityString(R.plurals.studio_sound_group_row, lanes, name, lanes);
                choices.addView(row(c, d, label, name.equals(mine), () -> {
                    groups.send(laneId, name);
                    host.onLive();
                    rebuild[0].run();
                }));
            }
            choices.addView(row(c, d, c.getString(R.string.studio_sound_group_new), false,
                    () -> askName(c, groups.nextName(c.getString(R.string.studio_sound_group_word)), name -> {
                        groups.send(laneId, name);
                        host.onLive();
                        rebuild[0].run();
                    })));
            if (mine != null) addGroupControls(c, d, controls, groups, mine, host);
        };
        rebuild[0].run();

        StudioDialog.builder(c)
                .setTitle(R.string.studio_sound_group_title)
                .setMessage(R.string.studio_sound_group_message)
                .setView(root)
                .setPositiveButton(R.string.studio_ui_done, null)
                .setOnDismissListener(di -> host.onClosed(before))
                .show();
    }

    private static void addGroupControls(@NonNull Context c, float d, @NonNull LinearLayout parent,
                                         @NonNull SoundGroups groups, @NonNull String name, @NonNull Host host) {
        SoundGroups.Group g = groups.group(name);
        if (g == null) return;
        TextView level = new TextView(c);
        level.setTextColor(Studio.INK_DIM);
        level.setTextSize(12f);
        level.setPadding(0, Math.round(12 * d), 0, Math.round(2 * d));
        int pct = Math.round(g.getLevel() * 100f);
        level.setText(c.getString(R.string.studio_sound_group_level, name, pct));
        parent.addView(level);
        SeekBar bar = new SeekBar(c);
        bar.setMax(Math.round(SoundGroups.MAX_LEVEL * 100f));
        bar.setProgress(pct);
        bar.setContentDescription(c.getString(R.string.studio_sound_group_level, name, pct));
        bar.setTooltipText(c.getString(R.string.studio_sound_group_level_hover));
        com.fadcam.ui.faditor.tools.ObjectDrawer.Kit.styleSlider(bar);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                // Snap to 100% within 3 points, so "back to normal" is easy to find by feel.
                int v = Math.abs(p - 100) <= 3 ? 100 : p;
                groups.setLevel(name, v / 100f);
                level.setText(c.getString(R.string.studio_sound_group_level, name, v));
                s.setContentDescription(level.getText());
                host.onLive();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { }
            @Override public void onStopTrackingTouch(SeekBar s) { }
        });
        parent.addView(bar);
        com.google.android.material.checkbox.MaterialCheckBox mute = SheetKit.tickBox(c);
        mute.setText(R.string.studio_sound_group_mute);
        mute.setChecked(g.isMuted());
        mute.setTooltipText(c.getString(R.string.studio_sound_group_mute_hover));
        mute.setOnCheckedChangeListener((b, on) -> {
            groups.setMuted(name, on);
            host.onLive();
        });
        parent.addView(mute);
    }

    private interface Named { void use(@NonNull String name); }

    private static void askName(@NonNull Context c, @NonNull String suggested, @NonNull Named done) {
        float d = c.getResources().getDisplayMetrics().density;
        int pad = Math.round(16 * d);
        LinearLayout box = new LinearLayout(c);
        box.setPadding(pad, pad, pad, pad);
        EditText input = new EditText(c);
        input.setTextColor(Studio.INK);
        input.setSingleLine(true);
        input.setText(suggested);
        input.setSelectAllOnFocus(true);
        input.setHint(R.string.studio_sound_group_name_hint);
        box.addView(input, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        StudioDialog.builder(c)
                .setTitle(R.string.studio_sound_group_new)
                .setView(box)
                .setPositiveButton(R.string.studio_ui_done, (di, w) -> {
                    String name = input.getText().toString().trim();
                    done.use(name.isEmpty() ? suggested : name);
                })
                .setNegativeButton(R.string.studio_ui_cancel, null)
                .show();
    }

    @NonNull
    private static TextView row(@NonNull Context c, float d, @NonNull String label, boolean on,
                                @Nullable Runnable tap) {
        TextView t = new TextView(c);
        t.setText(on ? "✓ " + label : label);
        t.setTextColor(on ? Studio.ARMED : Studio.INK);
        t.setTextSize(14f);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setMinHeight(Math.round(44 * d));
        t.setPadding(Math.round(4 * d), 0, Math.round(4 * d), 0);
        android.util.TypedValue tv = new android.util.TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        t.setBackgroundResource(tv.resourceId);
        t.setTooltipText(label);
        if (tap != null) t.setOnClickListener(v -> tap.run());
        return t;
    }
}
