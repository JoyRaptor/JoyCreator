package com.fadcam.ui.faditor.util;

import android.app.Activity;
import android.app.Dialog;
import android.net.Uri;
import android.widget.FrameLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.model.Clip;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The wait while GIFs for the film's track become films ({@link GifFilm}): a card with a bar and Cancel. What was made waits here for the
 * clip it is for ({@link #clip}), so whoever adds pictures asks {@link #first} and, once it is done, goes its usual way a second time.
 */
@UiThread
public final class GifWait {
    private final Activity a;
    private final Executor work;
    private final Map<Uri, GifFilm.Made> made = new HashMap<>();

    public GifWait(@NonNull Activity a, @NonNull Executor work) {
        this.a = a;
        this.work = work;
    }

    /**
     * Whether some of these are GIFs that are not ready yet. Then they are made ready and {@code then} runs; after Cancel, or when one
     * cannot be read, nothing of them is left and {@code others} gets the rest, if there is any.
     *
     * @param film gives the film's picture, {width, height}, or null when it is not known; asked only when there is a GIF
     * @param cancelled what is said after Cancel when nothing came of it at all
     */
    public boolean first(@NonNull List<Uri> pictures, @NonNull File dir, long atLeastMs, @NonNull Supplier<int[]> film, @StringRes int cancelled,
                         @NonNull Runnable then, @Nullable Consumer<List<Uri>> others) {
        List<Uri> gifs = new ArrayList<>();
        for (Uri p : pictures) if (!made.containsKey(p) && !gifs.contains(p) && GifFilm.isGif(a, p)) gifs.add(p);
        if (gifs.isEmpty()) return false;
        int[] size = film.get();
        boolean[] stop = {false};
        LinearProgressIndicator bar = new LinearProgressIndicator(a);
        Dialog card = card(a, bar, stop);
        work.execute(() -> {
            Map<Uri, GifFilm.Made> now = new HashMap<>();
            boolean[] bad = {false};
            try {
                for (Uri g : gifs) {
                    int nth = now.size();
                    int[] shown = {-1};
                    GifFilm.Made m = GifFilm.of(a.getApplicationContext(), g, dir, atLeastMs, size, done -> {
                        int to = Math.round(1000 * (nth + done) / gifs.size());
                        if (to >= shown[0] + 10) {
                            shown[0] = to;
                            a.runOnUiThread(() -> bar.setProgressCompat(to, false));
                        }
                        return !stopped(stop);
                    });
                    if (m == null) {
                        bad[0] = true;
                        break;
                    }
                    now.put(g, m);
                }
            } catch (CancellationException e) {
                synchronized (stop) { stop[0] = true; }
            }
            a.runOnUiThread(() -> {
                boolean gone = a.isFinishing() || a.isDestroyed();
                if (!gone && card.isShowing()) card.dismiss();
                if (gone || bad[0] || stopped(stop)) {
                    for (GifFilm.Made m : now.values()) m.file.delete();
                    if (gone) return;
                    List<Uri> rest = new ArrayList<>(pictures);
                    rest.removeAll(gifs);
                    boolean more = others != null && !rest.isEmpty();
                    if (more) others.accept(rest);
                    if (stopped(stop)) JoyToast.done(a, more ? R.string.gif_film_left_out : cancelled, Toast.LENGTH_LONG).show();
                    else JoyToast.error(a, R.string.gif_film_unreadable, Toast.LENGTH_LONG).show();
                    return;
                }
                made.putAll(now);
                for (GifFilm.Made m : now.values()) {
                    if (!m.stoodStill) continue;
                    JoyToast.warn(a, R.string.gif_film_stands, Toast.LENGTH_LONG).show();
                    break;
                }
                then.run();
            });
        });
        return true;
    }

    /** The card, shown: {@code bar} runs to 1000, and Cancel sets {@code stop}. */
    @NonNull
    static Dialog card(@NonNull Activity a, @NonNull LinearProgressIndicator bar, @NonNull boolean[] stop) {
        bar.setMax(1000);
        FrameLayout around = new FrameLayout(a);
        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
        around.setPadding(pad, pad, pad, pad);
        around.addView(bar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        Dialog card = StudioDialog.builder(a).kind(DialogKind.WORKING)
                .setTitle(R.string.gif_film_making)
                .setView(around)
                .setNegativeButton(android.R.string.cancel, (d, w) -> { synchronized (stop) { stop[0] = true; } })
                .setCancelable(false)
                .create();
        card.show();
        return card;
    }

    static boolean stopped(boolean[] stop) { synchronized (stop) { return stop[0]; } }

    /** What was made of {@code picked}, once; null when it was no GIF. */
    @Nullable
    public GifFilm.Made take(@NonNull Uri picked) { return made.remove(picked); }

    /**
     * The clip for {@code picked}: its film when it is a GIF that moves, its still when it is one that does not, else {@code still} itself.
     *
     * @param gif the GIF as the project keeps it
     */
    @NonNull
    public Clip clip(@NonNull Uri picked, @NonNull Uri gif, @NonNull Clip still) {
        GifFilm.Made m = take(picked);
        if (m == null) return still;
        if (m.moves()) return m.clip(gif);
        Clip c = still.relinked(Uri.fromFile(m.file));
        c.setGif(gif);
        return c;
    }
}