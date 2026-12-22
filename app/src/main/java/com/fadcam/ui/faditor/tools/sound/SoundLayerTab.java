package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.audio.fx.AudioFxStack;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;
import com.fadcam.ui.faditor.model.AdjustmentLayer;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

import java.util.ArrayList;
import java.util.List;

/**
 * GEN-1: an adjustment layer's Sound tab: the same cards a clip has, for all the sound beneath the layer while it lasts.
 * Not Tone or noise: a sound of its own belongs on a lane, where it is made once.
 */
public final class SoundLayerTab {
    public interface Host extends SoundEffectsTab.CardHost {
        long playheadMs();
        void seekTo(long timelineMs);
        long totalMs();
    }

    private static final String[] OFFERED = {AudioFxTypes.EQ, AudioFxTypes.REVERB, AudioFxTypes.ECHO};

    private SoundLayerTab() {}

    @NonNull
    public static View build(@NonNull Context ctx, @NonNull AdjustmentLayer layer, @NonNull Host host) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(8 * ctx.getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad / 2, pad, pad);
        List<Runnable> ticks = new ArrayList<>();
        CardKeys.Time time = new CardKeys.Time() {
            @Override public long now() { return host.playheadMs() - layer.soundKeysFromMs(); }
            @Override public void go(long ms) { host.seekTo(layer.soundKeysFromMs() + ms); }
            @Override public long lengthMs() {
                return (layer.getDurationMs() > 0 ? layer.getEndMs() : host.totalMs()) - layer.soundKeysFromMs();
            }
            @Override public void follow(@NonNull Runnable r) { ticks.add(r); }
        };
        String[] shown = {""};
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            root.removeAllViews();
            ticks.clear();
            AudioFxStack s = layer.getAudioFx();
            shown[0] = SoundEffectsTab.cardsShown(s);
            root.addView(ObjectDrawer.Kit.note(ctx, ctx.getString(s.isEmpty() ? R.string.gen1_layer_empty : R.string.gen1_layer_note)));
            for (int i = 0; i < s.size(); i++) root.addView(SoundEffectsTab.liveCard(ctx, layer::getAudioFx, host, fill, i, s.size(), time));
            ChipFlow chips = new ChipFlow(ctx, pad / 2);
            for (String id : OFFERED) {
                SoundEffectCatalog.Entry e = SoundEffectCatalog.forCardType(id);
                if (e == null) continue;
                String name = SoundEffectsTab.entryName(ctx, e.key), hover = SoundEffectsTab.entryHover(ctx, e.key);
                TextView chip = ObjectDrawer.Kit.chip(ctx, SoundEffectsTab.withIcon(ctx, SoundEffectsTab.entryIcon(e.key), name));
                chip.setTooltipText(hover);
                chip.setContentDescription(name + ". " + hover);
                chip.setOnClickListener(v -> {
                    SoundEffectsTab.changeStack(ctx, layer::getAudioFx, host, ctx.getString(R.string.aud1_fx_undo_add, name), x -> x.add(id));
                    fill[0].run();
                });
                chips.addView(chip, ObjectDrawer.Kit.chipLp(ctx));
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = pad;
            root.addView(chips, lp);
        };
        fill[0].run();
        root.setTag(R.id.faditor_tag_row_refresh, (Runnable) () -> {
            if (!SoundEffectsTab.cardsShown(layer.getAudioFx()).equals(shown[0])) fill[0].run();
            else for (Runnable r : ticks) r.run();
        });
        return root;
    }
}
