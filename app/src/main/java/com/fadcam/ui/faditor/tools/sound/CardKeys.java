package com.fadcam.ui.faditor.tools.sound;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;

import com.fadcam.R;
import com.fadcam.ui.faditor.KeyframeDiamondControl;
import com.fadcam.ui.faditor.ObjectMenuSheet;
import com.fadcam.ui.faditor.audio.fx.AudioFxCard;
import com.fadcam.ui.faditor.audio.fx.AudioFxTypes;

import java.util.List;

/**
 * EQ-1b: a sound card's keys, with the Studio's own diamond and carets. One key holds the whole card's setting at that
 * moment, and the sound travels from one key to the next.
 */
final class CardKeys {
    /** The clip a card is on, on its own clock. */
    interface Time {
        long now();
        void go(long clipMs);
        long lengthMs();
        /** Run {@code r} whenever the playhead moves, for as long as the card is shown. */
        void follow(@NonNull Runnable r);
    }

    private CardKeys() {}

    static boolean canKey(@NonNull AudioFxCard c) {
        AudioFxTypes.Type t = c.type();
        if (c.hasStretch()) return false;   // its ends say when
        if (t != null) for (AudioFxTypes.Param p : t.params) if (p.keyed) return true;
        return false;
    }

    /** "The same all the way through" / "3 keys", and the diamond. */
    @NonNull
    static View row(@NonNull Context ctx, @NonNull SoundEffectsTab.StackRef clip, @NonNull SoundEffectsTab.CardHost host,
                    int index, @NonNull String name, @NonNull Time time) {
        LinearLayout row = new LinearLayout(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView say = SoundEffectsTab.cardNote(ctx, "");
        row.addView(say, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        KeyframeDiamondControl diamond = new KeyframeDiamondControl(ctx);
        Runnable[] show = new Runnable[1];
        diamond.bind(new ObjectMenuSheet.Prop("soundCard" + index, name, 0f, 1f, v -> "", ph -> 0f, (v, ph) -> { },
                ph -> card(clip, index).keyNear(time.now()) != null,
                () -> change(ctx, clip, host, index, R.string.eq1_undo_key_add, name, show[0], c -> c.addKey(time.now())),
                () -> step(card(clip, index).keyTimes(), time, -1),
                () -> step(card(clip, index).keyTimes(), time, 1),
                () -> change(ctx, clip, host, index, R.string.eq1_undo_key_remove, name, show[0], c -> {
                    Long k = c.keyNear(time.now());
                    if (k != null) c.removeKey(k);
                }),
                () -> card(clip, index).hasKeys(), null, null)
                .withSpan(ph -> time.now() >= 0 && time.now() <= time.lengthMs()), new KeyframeDiamondControl.Host() {
            @Override public long playheadMs() { return time.now(); }
            @Override public void onFocus() { }
            @Override public void onAction() { show[0].run(); }
        });
        diamond.setTooltipText(ctx.getString(R.string.eq1_key_hover));
        row.addView(diamond);
        show[0] = () -> {
            int n = card(clip, index).keyTimes().size();
            String words = n == 0 ? ctx.getString(R.string.eq1_no_keys) : n == 1 ? ctx.getString(R.string.eq1_one_key)
                    : ctx.getString(R.string.eq1_keys, n);
            if (!words.contentEquals(say.getText())) say.setText(words);
            diamond.refresh(time.now());
        };
        show[0].run();
        time.follow(show[0]);
        return row;
    }

    private interface Change { void on(@NonNull AudioFxCard c); }

    private static void change(Context ctx, SoundEffectsTab.StackRef clip, SoundEffectsTab.CardHost host, int index, int label,
                               String name, Runnable after, Change change) {
        SoundEffectsTab.changeStack(ctx, clip, host, ctx.getString(label, name), s -> {
            AudioFxCard c = s.get(index);
            if (c != null) change.on(c);
        });
        after.run();
    }

    private static AudioFxCard card(SoundEffectsTab.StackRef clip, int index) {
        AudioFxCard c = clip.getOrCreateAudioFx().get(index);
        return c == null ? new AudioFxCard("", 0) : c;
    }

    private static void step(List<Long> keys, Time time, int way) {
        long now = time.now();
        Long to = null;
        for (Long k : keys) {
            if (way > 0 && k > now + 5) { to = k; break; }
            if (way < 0 && k < now - 5) to = k;
        }
        if (to != null) time.go(to);
    }
}
