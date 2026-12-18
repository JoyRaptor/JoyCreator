package com.fadcam.ui.player;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.exoplayer.ExoPlayer;

import com.fadcam.FLog;
import com.fadcam.playback.PlayerHolder;
import com.fadcam.ui.library.LibraryEditCopies;
import com.fadcam.ui.library.LibraryItem;
import com.fadcam.ui.player.edit.EditTrail;
import com.fadcam.ui.player.edit.FrameMath;
import com.fadcam.ui.player.edit.QuickEdit;
import com.fadcam.ui.player.edit.QuickEditRunner;
import com.fadcam.ui.player.edit.TrailStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The player's side of the toolkit (PTK-1, owner 12-17): an edit's progress on the player, the player moving on to
 * the new copy, one Undo that takes the copy back, a slider's live preview (where a trim falls, a speed, a tilt), and
 * the answer to Joybot's offer to tidy the copies. Main thread.
 */
final class PlayerEdits {

    private static final String TAG = "PlayerEdits";

    private final PlayerActivity a;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The last offer to tidy (what "keep original + final" would remove). */
    @Nullable private EditTrail.Offer offer;
    private boolean previewing, wasPlaying;

    PlayerEdits(@NonNull PlayerActivity a) { this.a = a; }

    void make(@NonNull QuickEdit e, @NonNull Map<String, Double> values, @NonNull PlayerHands.Then then) {
        final LibraryItem source = a.item;
        final Uri uri = a.uri;
        ExoPlayer p = a.player();
        double playhead = p != null ? p.getCurrentPosition() / 1000.0 : 0;
        FLog.i(TAG, "quick edit " + e.id + " " + values + " at " + playhead + " s on " + source.key);
        a.working(e.label, 0);
        QuickEditRunner.run(a, source, uri, e, values, playhead, new QuickEditRunner.Listener() {
            @Override public void progress(int percent) { a.working(e.label, percent); }

            @Override public void done(@NonNull QuickEditRunner.Outcome o) {
                a.workingDone();
                if (o.copy == null) { then.done(new PlayerHands.Result(o.said, null)); return; }
                final LibraryItem copy = o.copy;
                if (o.offer != null) {
                    offer = o.offer;
                    PlayerHands.followUp(PlayerHands.FollowUp.offer(o.offer));
                }
                if (!a.isFinishing() && !a.isDestroyed()) a.follow(copy);
                then.done(new PlayerHands.Result(o.said, () -> takeBack(copy, source)));
            }
        });
    }

    /** Undo of an edit: its copy goes to Recently deleted and the player shows what it was made from. */
    private void takeBack(@NonNull LibraryItem copy, @NonNull LibraryItem source) {
        final Context app = a.getApplicationContext();
        final String key = LibraryEditCopies.keyOf(copy);
        LibraryEditCopies.remove(app, Collections.singletonList(copy), (message, undo) -> {
            if (undo == null) { FLog.w(TAG, "undo could not remove " + key + ": " + message); return; }
            TrailStore.change(app, t -> t.gone(key));
            if (!a.isFinishing() && !a.isDestroyed() && LibraryEditCopies.keyOf(a.item).equals(key)) a.follow(source);
        });
    }

    // ── a slider's live look ────────────────────────────────────────────────

    void preview(@NonNull QuickEdit.Preview kind, double value) {
        ExoPlayer p = a.player();
        if (p == null) return;
        if (!previewing) {
            previewing = true;
            wasPlaying = p.isPlaying();
        }
        switch (kind) {
            case SEEK:
                if (p.isPlaying()) p.pause();
                PlayerHolder.getInstance().seekToPosition(Math.max(0L, Math.round(value * 1000.0)));
                break;
            case SPEED:
                p.setPlaybackParameters(new PlaybackParameters((float) Math.max(0.25, Math.min(4.0, value))));
                if (!p.isPlaying()) p.play();
                break;
            case ROTATE: {
                View surface = a.picture().getVideoSurfaceView();
                if (surface == null) break;
                float z = (float) FrameMath.straightenZoom(Math.max(1, surface.getWidth()), Math.max(1, surface.getHeight()), value);
                surface.setRotation((float) value);
                surface.setScaleX(z);
                surface.setScaleY(z);
                break;
            }
            default:
                break;
        }
    }

    void previewEnd() {
        if (!previewing) return;
        previewing = false;
        ExoPlayer p = a.player();
        if (p != null) {
            p.setPlaybackParameters(new PlaybackParameters(a.speed));
            if (!wasPlaying && p.isPlaying()) p.pause();
        }
        View surface = a.picture().getVideoSurfaceView();
        if (surface != null) {
            surface.setRotation(0f);
            surface.setScaleX(1f);
            surface.setScaleY(1f);
        }
    }

    // ── tidying the trail ───────────────────────────────────────────────────

    void tidy(@NonNull EditTrail.Choice c, @NonNull PlayerHands.Then then) {
        final EditTrail.Offer o = offer != null ? offer : TrailStore.read(a).offer(LibraryEditCopies.keyOf(a.item));
        final Context app = a.getApplicationContext();
        if (o == null) { then.done(new PlayerHands.Result("There's nothing of mine to tidy here.", null)); return; }
        TrailStore.change(app, t -> t.askedNow(o.last));
        offer = null;
        if (c == EditTrail.Choice.DONT_TOUCH) {
            then.done(new PlayerHands.Result("OK, I left every copy where it is.", null));
            return;
        }
        new Thread(() -> {
            try {
                List<String> keys = new ArrayList<>(o.between);
                if (c == EditTrail.Choice.ONLY_FINAL) keys.add(o.original);
                List<LibraryItem> cards = LibraryEditCopies.cards(app, keys);
                // the original goes only when you said "only the final" AND it is a file of the folder
                List<LibraryItem> go = new ArrayList<>();
                List<String> sure = EditTrail.toRemove(o, c, true);
                for (LibraryItem it : cards) {
                    String k = LibraryEditCopies.keyOf(it);
                    if (!sure.contains(k)) continue;
                    if (k.equals(o.original) && !LibraryEditCopies.removable(it)) continue;
                    if (!k.equals(o.original) && !TrailStore.read(app).madeHere(k)) continue;   // only my own copies
                    go.add(it);
                }
                main.post(() -> LibraryEditCopies.remove(app, go, (message, undo) -> {
                    List<String> gone = new ArrayList<>();
                    for (LibraryItem it : go) gone.add(LibraryEditCopies.keyOf(it));
                    if (undo != null) TrailStore.change(app, t -> { for (String k : gone) t.gone(k); });
                    String said = undo == null ? message
                            : message + " They're in Recently deleted if you want them back.";
                    then.done(new PlayerHands.Result(said, undo == null ? null : () -> {
                        undo.run();
                        TrailStore.change(app, t -> { for (String k : gone) t.back(k); });
                    }));
                }));
            } catch (Exception e) {
                FLog.w(TAG, "tidy failed", e);
                main.post(() -> then.done(new PlayerHands.Result("I couldn't tidy them: " + e.getMessage(), null)));
            }
        }, "player-tidy").start();
    }
}
