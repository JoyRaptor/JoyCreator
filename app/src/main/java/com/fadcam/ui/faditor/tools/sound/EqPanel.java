package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.EqBand;
import com.fadcam.ui.faditor.audio.fx.EqLive;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

/** EQ-1: what an EQ card holds: the graph, the picked point's shape, Before / After, and starting points by problem. */
final class EqPanel implements EqGraphView.Edit {
    private static final String SPECTRUM = "eq_live_spectrum";
    private static final int[] SHAPE_NAME = {R.string.eq1_peak, R.string.eq1_low_shelf, R.string.eq1_high_shelf,
            R.string.eq1_low_cut, R.string.eq1_high_cut};

    private final Context ctx;
    private final SoundEffectsTab.StackRef clip;
    private final SoundEffectsTab.CardHost host;
    private final int index;
    @Nullable private final CardKeys.Time time;
    private final SharedPreferences prefs;
    private final EqGraphView graph;
    private final EqShapeButton[] shapes = new EqShapeButton[EqBand.TYPES];
    private TextView hear;
    private View remove;
    @Nullable private AudioFxStack before;
    private boolean spectrum;

    private EqPanel(Context ctx, SoundEffectsTab.StackRef clip, SoundEffectsTab.CardHost host, int index, @Nullable CardKeys.Time time) {
        this.time = time;
        this.ctx = ctx;
        this.clip = clip;
        this.host = host;
        this.index = index;
        prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(ctx);
        spectrum = prefs.getBoolean(SPECTRUM, true);
        if (card().live == null) {
            card().live = new EqLive();
            host.refreshCards();   // hand the wire to the sound playing now
        }
        graph = new EqGraphView(ctx, this);
    }

    @NonNull
    static View build(@NonNull Context ctx, @NonNull SoundEffectsTab.StackRef clip, @NonNull SoundEffectsTab.CardHost host, int index,
                      @Nullable CardKeys.Time time) {
        return new EqPanel(ctx, clip, host, index, time).view();
    }

    @NonNull private AudioFxCard card() {
        AudioFxCard c = clip.getOrCreateAudioFx().get(index);
        return c == null ? new AudioFxCard("eq", 0) : c;   // the card went (undo) a moment before its view does
    }

    private View view() {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(0, 0, dp(4), 0);
        col.addView(graph, wide(2));
        col.addView(pointRow(), wide(2));

        PairSwitch ab = new PairSwitch(ctx, ctx.getString(R.string.vox3_switch_before), ctx.getString(R.string.vox3_switch_after),
                !live().before, right -> {
            live().before = !right;
            graph.invalidate();
        });
        ab.setTooltipText(ctx.getString(R.string.eq1_ab_hover));
        col.addView(ab, wide(2));

        LinearLayout ticks = new LinearLayout(ctx);
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        ticks.addView(tick(R.string.eq1_spectrum, R.string.eq1_spectrum_hover, spectrum, on -> {
            spectrum = on;
            prefs.edit().putBoolean(SPECTRUM, on).apply();
            graph.invalidate();
        }), half);
        ticks.addView(tick(R.string.eq1_linear, R.string.eq1_linear_hover, card().get("linear") > 0.5f, on ->
                SoundEffectsTab.changeStack(ctx, clip, host, ctx.getString(R.string.eq1_linear),
                        s -> s.setParam(index, "linear", on ? 1 : 0))), new LinearLayout.LayoutParams(half));
        col.addView(ticks, wide(0));

        col.addView(ObjectDrawer.Kit.sectionLabel(ctx, ctx.getString(R.string.eq1_starters)), wide(2));
        ChipFlow chips = new ChipFlow(ctx, dp(4));
        for (String key : EqScale.STARTERS) {
            String name = starterName(ctx, key), what = starterHover(ctx, key);
            TextView chip = ObjectDrawer.Kit.chip(ctx, name);
            chip.setTooltipText(what);
            chip.setContentDescription(name + ". " + what);
            chip.setOnClickListener(v -> start(key));
            chips.addView(chip, ObjectDrawer.Kit.chipLp(ctx));
        }
        col.addView(chips, wide(0));
        changed();
        return col;
    }

    /** The picked point: its shape, hear it alone, take it away. */
    private View pointRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        for (int type : new int[]{EqBand.LOW_CUT, EqBand.LOW_SHELF, EqBand.PEAK, EqBand.HIGH_SHELF, EqBand.HIGH_CUT}) {
            EqShapeButton g = shapes[type] = new EqShapeButton(ctx, type);
            g.setTooltipText(ctx.getString(SHAPE_NAME[type]));
            g.setContentDescription(ctx.getString(SHAPE_NAME[type]));
            g.setOnClickListener(v -> one(b -> {
                b.type = type;
                if (EqBand.isCut(type)) { b.gainDb = 0; b.q = Math.min(b.q, 0.707); }
            }));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(38), dp(40));
            lp.setMarginEnd(dp(5));
            row.addView(g, lp);
        }
        row.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
        hear = ObjectDrawer.Kit.chip(ctx, SoundEffectsTab.withIcon(ctx, "hearing", ctx.getString(R.string.eq1_hear)));
        hear.setTooltipText(ctx.getString(R.string.eq1_hear_hover));
        hear.setContentDescription(ctx.getString(R.string.eq1_hear_hover));
        hear.setOnClickListener(v -> {
            live().solo = live().solo >= 0 ? -1 : live().selected;
            changed();
        });
        row.addView(hear);
        remove = SoundEffectsTab.removeButton(ctx, ctx.getString(R.string.eq1_remove_hover), () -> one(b -> b.on = false));
        row.addView(remove);
        return row;
    }

    /** One undo step for a change to the picked point. */
    private void one(java.util.function.Consumer<EqBand> change) {
        int i = live().selected;
        EqBand b = bands()[i];
        if (!b.on) return;
        change.accept(b);
        begin();
        set(i, b);
        end();
        if (!b.on) {   // the point went: pick another
            live().solo = -1;
            EqBand[] all = bands();
            for (int k = 0; k < all.length; k++) if (all[k].on) { live().selected = k; break; }
        }
        changed();
    }

    private void start(String key) {
        EqBand[] from = EqScale.starter(key);
        SoundEffectsTab.changeStack(ctx, clip, host, ctx.getString(R.string.eq1_undo_starter, starterName(ctx, key)), s -> {
            AudioFxCard c = s.get(index);
            if (c == null) return;
            for (int i = 0; i < EqBand.MAX; i++) {
                EqBand b = i < from.length ? from[i] : EqBand.of(c, i);
                if (i >= from.length) b.on = false;
                b.to(c, i, now());
            }
        });
        live().selected = 0;
        live().solo = -1;
        changed();
    }

    private interface Ticked { void on(boolean v); }

    private View tick(int words, int hover, boolean on, Ticked t) {
        com.google.android.material.checkbox.MaterialCheckBox box = com.fadcam.ui.faditor.SheetKit.tickBox(ctx);
        box.setText(words);
        box.setTextSize(12);
        box.setTextColor(com.fadcam.ui.faditor.Studio.DRAWER_LABEL);
        box.setChecked(on);
        box.setTooltipText(ctx.getString(hover));
        box.setContentDescription(ctx.getString(words) + ". " + ctx.getString(hover));
        box.setOnCheckedChangeListener((b, v) -> t.on(v));
        return box;
    }

    // ── what the graph asks ──

    @NonNull @Override public EqBand[] bands() { return EqBand.all(card(), now()); }

    /** The playhead on the clip's clock; a group's EQ has none. */
    private long now() { return time == null ? 0 : Math.max(0, time.now()); }

    @NonNull @Override public EqLive live() {
        AudioFxCard c = card();
        if (c.live == null) c.live = new EqLive();
        return c.live;
    }

    @Override public void begin() { before = clip.getOrCreateAudioFx().copy(); }

    @Override public void set(int i, @NonNull EqBand b) {
        b.to(card(), i, now());
        host.refreshCards();
    }

    @Override public void end() {
        AudioFxStack was = before, now = clip.getOrCreateAudioFx().copy();
        before = null;
        if (was == null || now.equals(was)) return;
        host.recordUndo(ctx.getString(R.string.aud1_fx_undo_param, ctx.getString(R.string.aud1_fx_eq)),
                () -> { clip.getOrCreateAudioFx().copyFrom(now); host.refreshCards(); host.onChanged(); },
                () -> { clip.getOrCreateAudioFx().copyFrom(was); host.refreshCards(); host.onChanged(); });
        host.onChanged();
    }

    @Override public void changed() {
        EqLive l = live();
        EqBand b = EqBand.of(card(), l.selected);
        for (int t = 0; t < shapes.length; t++) {
            shapes[t].set(b.on && b.type == t);
            shapes[t].setAlpha(b.on ? 1f : 0.4f);
        }
        if (l.solo >= 0) l.solo = l.selected;
        if (hear.isSelected() != (l.solo >= 0)) ObjectDrawer.Kit.setChipOn(hear, l.solo >= 0);
        remove.setAlpha(b.on ? 1f : 0.4f);
        graph.invalidate();
    }

    @Override public boolean spectrum() { return spectrum; }

    static String starterName(Context ctx, String key) {
        switch (key) {
            case "muddy": return ctx.getString(R.string.eq1_s_muddy);
            case "thin": return ctx.getString(R.string.eq1_s_thin);
            case "far": return ctx.getString(R.string.eq1_s_far);
            case "harsh": return ctx.getString(R.string.eq1_s_harsh);
            case "boomy": return ctx.getString(R.string.eq1_s_boomy);
            case "under": return ctx.getString(R.string.eq1_s_under);
            case "sparkle": return ctx.getString(R.string.eq1_s_sparkle);
            default: return ctx.getString(R.string.eq1_s_phone);
        }
    }

    private static String starterHover(Context ctx, String key) {
        switch (key) {
            case "muddy": return ctx.getString(R.string.eq1_s_muddy_hover);
            case "thin": return ctx.getString(R.string.eq1_s_thin_hover);
            case "far": return ctx.getString(R.string.eq1_s_far_hover);
            case "harsh": return ctx.getString(R.string.eq1_s_harsh_hover);
            case "boomy": return ctx.getString(R.string.eq1_s_boomy_hover);
            case "under": return ctx.getString(R.string.eq1_s_under_hover);
            case "sparkle": return ctx.getString(R.string.eq1_s_sparkle_hover);
            default: return ctx.getString(R.string.eq1_s_phone_hover);
        }
    }

    private LinearLayout.LayoutParams wide(float top) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(top);
        return lp;
    }

    private int dp(float v) { return Math.round(v * ctx.getResources().getDisplayMetrics().density); }
}
