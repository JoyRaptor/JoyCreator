package com.fadcam.ui.lobby;

import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The dialog kit's one door into Joybot's animations (UI-DIALOGS).
 *
 * <p>{@link JoybotActs} builds films package-private, and its files belong to the Joybot sprites lane, so the kit
 * asks here instead of forking anything: it names an act from {@code acts.json}, and this plays it on a real
 * {@link JoybotView}, which keeps his hover, calm rings and sparks exactly as the lobby and chat have them.</p>
 */
public final class DialogActs {

    private DialogActs() { }

    /** Play {@code act} on {@code bot} as a loop (way in, then the loop). An unknown act or a failed picture keeps his stills. */
    public static void play(@NonNull JoybotView bot, @NonNull String act, @Nullable Runnable ready) {
        JoybotActs acts = JoybotActs.get(bot.getContext());
        JoybotActs.Act a = acts == null ? null : acts.named(act);
        if (a == null) { if (ready != null) ready.run(); return; }
        Bitmap open = acts.opened(a);
        if (open != null) {
            show(bot, acts, a, open);
            if (ready != null) ready.run();
            return;
        }
        acts.open(a, bot, picture -> {
            // The picture often lands before the pop-up is on screen; JoybotView keeps a film set while detached.
            if (picture != null) show(bot, acts, a, picture);
            if (ready != null) ready.run();
        });
    }

    private static void show(@NonNull JoybotView bot, @NonNull JoybotActs acts, @NonNull JoybotActs.Act a, @NonNull Bitmap picture) {
        bot.setFilm(acts.film(a, picture));
        // His calm thruster on his seat: the faint plasma rings the chat and lobby show while he rests.
        bot.markArrived();
    }
}
