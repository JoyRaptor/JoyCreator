package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.audio.bus.AudioGroup;
import com.fadcam.ui.faditor.audio.bus.AudioGroups;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.tools.ObjectDrawer;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * W1-P020 / AUD-1: the GROUP section at the foot of the Sound tab. A sound group gives whole
 * lanes one volume, one mute and one set of effect cards (engine: {@code audio/bus/}). This
 * section sends the clip's lane (or, for a video clip and picture-in-picture, the film's own
 * sound) to a group, makes a new one, and edits the chosen group: volume, mute, effect cards
 * (the same cards as the Effects tab), rename and remove. Every press is one undo step: the whole
 * group set is snapshotted around it. Group volume and mute are heard at once; group effect cards
 * play in the export and stems only (Media3 cannot put an effect on a sub-mix), and it says so.
 */
public final class SoundGroupSection {

    private SoundGroupSection() {}

    /** What the section needs from the editor. */
    public interface Host extends SoundEffectsTab.CardHost {
        /** The project's groups (the live object, edited in place). */
        @NonNull AudioGroups groups();
        /** Push group volume and mute to every playing sound. */
        void applyGroupGains();
    }

    /**
     * @param source the routing key: {@link AudioGroups#laneSource} of a sound clip's lane, or
     *               {@link AudioGroups#FILM} for a video clip's or picture-in-picture's sound
     */
    @NonNull
    public static View build(@NonNull Context ctx, @NonNull String source, @NonNull Host host) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(ctx, 8);
        root.setPadding(pad, dp(ctx, 10), pad, dp(ctx, 8));
        final Runnable[] fill = new Runnable[1];
        final String[] shown = {""};
        fill[0] = () -> {
            root.removeAllViews();
            shown[0] = host.groups().toJson().toString();
            fillInto(ctx, root, source, host, fill);
        };
        fill[0].run();
        // Undo and redo change the groups behind the drawer: redraw only when they did.
        root.setTag(R.id.faditor_tag_row_refresh, (Runnable) () -> {
            if (!host.groups().toJson().toString().equals(shown[0])) fill[0].run();
        });
        return root;
    }

    private static void fillInto(@NonNull Context ctx, @NonNull LinearLayout root, @NonNull String source,
                                 @NonNull Host host, @NonNull Runnable[] fill) {
        AudioGroups groups = host.groups();
        root.addView(ObjectDrawer.Kit.sectionLabel(ctx, ctx.getString(R.string.p020_group_title)));
        boolean film = AudioGroups.FILM.equals(source);
        root.addView(ObjectDrawer.Kit.note(ctx, ctx.getString(film ? R.string.p020_group_note_film
                : R.string.p020_group_note_lane)));

        AudioGroup current = groups.groupOf(source);
        LinearLayout chips = new LinearLayout(ctx);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(chips);

        TextView none = chip(ctx, ctx.getString(R.string.p020_group_none),
                ctx.getString(film ? R.string.p020_group_none_hover_film : R.string.p020_group_none_hover));
        ObjectDrawer.Kit.setChipOn(none, current == null);
        none.setOnClickListener(v -> {
            if (groups.groupOf(source) == null) return;
            change(ctx, host, ctx.getString(R.string.p020_group_undo_route), gs -> gs.route(source, null));
            fill[0].run();
        });
        chips.addView(none, ObjectDrawer.Kit.chipLp(ctx));
        for (AudioGroup g : groups.groups()) {
            final String id = g.id;
            TextView c = chip(ctx, g.getName(), ctx.getString(R.string.p020_group_send_hover, g.getName()));
            ObjectDrawer.Kit.setChipOn(c, current != null && current.id.equals(id));
            c.setOnClickListener(v -> {
                AudioGroup now = groups.groupOf(source);
                if (now != null && now.id.equals(id)) return;
                change(ctx, host, ctx.getString(R.string.p020_group_undo_route), gs -> gs.route(source, id));
                fill[0].run();
            });
            chips.addView(c, ObjectDrawer.Kit.chipLp(ctx));
        }
        TextView add = chip(ctx, ctx.getString(R.string.p020_group_new), ctx.getString(R.string.p020_group_new_hover));
        add.setOnClickListener(v -> {
            String name = ctx.getString(R.string.p020_group_default_name, groups.size() + 1);
            change(ctx, host, ctx.getString(R.string.p020_group_undo_new), gs -> {
                AudioGroup made = gs.add(name);
                gs.route(source, made.id);
            });
            fill[0].run();
        });
        chips.addView(add, ObjectDrawer.Kit.chipLp(ctx));
        root.addView(scroll);

        if (current == null) return;
        final String gid = current.id;
        root.addView(volumeRow(ctx, host, gid));

        com.google.android.material.checkbox.MaterialCheckBox mute = com.fadcam.ui.faditor.SheetKit.tickBox(ctx);
        mute.setText(R.string.p020_group_mute);
        mute.setChecked(current.isMuted());
        String muteHover = ctx.getString(R.string.p020_group_mute_hover, current.getName());
        mute.setTooltipText(muteHover);
        mute.setContentDescription(muteHover);
        mute.setOnCheckedChangeListener((b, checked) -> {
            change(ctx, host, ctx.getString(R.string.p020_group_mute), gs -> {
                AudioGroup g = gs.get(gid);
                if (g != null) g.setMuted(checked);
            });
            fill[0].run();
        });
        root.addView(mute);

        // The group's effect cards: the same cards as the Effects tab, on the group's stack.
        root.addView(ObjectDrawer.Kit.sectionLabel(ctx, ctx.getString(R.string.p020_group_effects, current.getName())));
        AudioFxStack fx = current.getAudioFx();
        SoundEffectsTab.StackRef ref = () -> {
            AudioGroup g = host.groups().get(gid);
            return g != null ? g.getAudioFx() : new AudioFxStack();
        };
        SoundEffectsTab.CardHost cards = new SoundEffectsTab.CardHost() {
            @Override public void recordUndo(@NonNull String label, @NonNull Runnable redo, @NonNull Runnable undo) {
                host.recordUndo(label, redo, undo);
            }
            @Override public void refreshCards() { }   // group cards are heard in the export only
            @Override public void onChanged() { host.onChanged(); }
        };
        int n = fx.size();
        for (int i = 0; i < n; i++) root.addView(SoundEffectsTab.liveCard(ctx, ref, cards, fill, i, n, null));
        if (fx.hasActive()) root.addView(ObjectDrawer.Kit.note(ctx, ctx.getString(R.string.p020_group_export_only)));
        LinearLayout addRow = new LinearLayout(ctx);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        for (SoundEffectCatalog.Entry e : SoundEffectCatalog.all()) {
            if (e.kind != SoundEffectCatalog.Kind.LIVE || SoundEffectCatalog.STEP_BACK.equals(e.ref)) continue;
            String name = SoundEffectsTab.entryName(ctx, e.key);
            TextView c = chip(ctx, "+ " + name, ctx.getString(R.string.p020_group_add_fx_hover, name));
            c.setOnClickListener(v -> {
                SoundEffectsTab.changeStack(ctx, ref, cards, ctx.getString(R.string.aud1_fx_undo_add, name),
                        s -> s.add(e.ref));
                fill[0].run();
            });
            addRow.addView(c, ObjectDrawer.Kit.chipLp(ctx));
        }
        root.addView(addRow);

        LinearLayout tools = new LinearLayout(ctx);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setPadding(0, dp(ctx, 8), 0, 0);
        TextView rename = chip(ctx, ctx.getString(R.string.p020_group_rename),
                ctx.getString(R.string.p020_group_rename_hover, current.getName()));
        rename.setOnClickListener(v -> askName(ctx, host, gid, fill));
        tools.addView(rename, ObjectDrawer.Kit.chipLp(ctx));
        TextView remove = chip(ctx, ctx.getString(R.string.p020_group_remove),
                ctx.getString(R.string.p020_group_remove_hover, current.getName()));
        remove.setOnClickListener(v -> {
            change(ctx, host, ctx.getString(R.string.p020_group_remove), gs -> gs.remove(gid));
            fill[0].run();
        });
        tools.addView(remove, ObjectDrawer.Kit.chipLp(ctx));
        root.addView(tools);
    }

    /** Group volume, 0 to 200 %, one undo step per drag. */
    @NonNull
    private static View volumeRow(@NonNull Context ctx, @NonNull Host host, @NonNull String gid) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String label = ctx.getString(R.string.p020_group_volume);
        row.addView(ObjectDrawer.Kit.rowLabel(ctx, label, 64));
        SeekBar bar = new SeekBar(ctx);
        ObjectDrawer.Kit.styleSlider(bar);
        bar.setMax(200);
        AudioGroup g0 = host.groups().get(gid);
        float v0 = g0 == null ? 1f : g0.getVolume();
        bar.setProgress(Math.round(v0 * 100f));
        TextView value = ObjectDrawer.Kit.rowLabel(ctx, ctx.getString(R.string.aud1_value_pct, Math.round(v0 * 100f)), 56);
        value.setGravity(Gravity.END);
        bar.setTooltipText(label);
        bar.setContentDescription(label + " " + value.getText());
        // A drag moves the group live and records one undo step when it ends (record()).
        final AudioGroups[] before = new AudioGroups[1];
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                if (!fromUser) return;
                AudioGroup g = host.groups().get(gid);
                if (g == null) return;
                g.setVolume(p / 100f);
                value.setText(ctx.getString(R.string.aud1_value_pct, p));
                s.setContentDescription(label + " " + value.getText());
                host.applyGroupGains();
            }
            @Override public void onStartTrackingTouch(SeekBar s) { before[0] = host.groups().copy(); }
            @Override public void onStopTrackingTouch(SeekBar s) {
                AudioGroups was = before[0];
                before[0] = null;
                AudioGroups after = host.groups().copy();
                if (was == null || was.equals(after)) return;
                record(host, label, was, after);
                host.onChanged();
            }
        });
        row.addView(bar, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(value);
        return row;
    }

    private static void askName(@NonNull Context ctx, @NonNull Host host, @NonNull String gid,
                                @NonNull Runnable[] fill) {
        AudioGroup g = host.groups().get(gid);
        if (g == null) return;
        final android.widget.EditText input = new android.widget.EditText(ctx);
        input.setSingleLine(true);
        input.setText(g.getName());
        input.setSelectAllOnFocus(true);
        StudioDialog.builder(ctx).kind(DialogKind.NAME)
                .setTitle(R.string.p020_group_rename)
                .setView(input)
                .setPositiveButton(R.string.p020_group_rename_ok, (dlg, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) return;
                    change(ctx, host, ctx.getString(R.string.p020_group_rename), gs -> {
                        AudioGroup x = gs.get(gid);
                        if (x != null) x.setName(name);
                    });
                    fill[0].run();
                })
                .setNegativeButton(R.string.universal_cancel, null)
                .show();
    }

    private interface GroupsChange { void apply(@NonNull AudioGroups g); }

    /** One undo step around a change to the group set; heard at once. */
    private static void change(@NonNull Context ctx, @NonNull Host host, @NonNull String label,
                               @NonNull GroupsChange c) {
        // The undo step is recorded by record() below, around the whole change.
        AudioGroups before = host.groups().copy();
        c.apply(host.groups());
        AudioGroups after = host.groups().copy();
        if (before.equals(after)) return;
        record(host, label, before, after);
        host.applyGroupGains();
        host.onChanged();
    }

    private static void record(@NonNull Host host, @NonNull String label,
                               @NonNull AudioGroups before, @NonNull AudioGroups after) {
        host.recordUndo(label,
                () -> { host.groups().copyFrom(after); host.applyGroupGains(); host.onChanged(); },
                () -> { host.groups().copyFrom(before); host.applyGroupGains(); host.onChanged(); });
    }

    @NonNull
    private static TextView chip(@NonNull Context ctx, @NonNull String text, @NonNull String hover) {
        TextView c = ObjectDrawer.Kit.chip(ctx, text);
        c.setTooltipText(hover);
        c.setContentDescription(hover);
        return c;
    }

    private static int dp(@NonNull Context ctx, float v) {
        return Math.round(v * ctx.getResources().getDisplayMetrics().density);
    }
}
