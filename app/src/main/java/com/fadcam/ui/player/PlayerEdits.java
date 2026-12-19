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
import com.fadcam.R;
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
 * The player's side of the toolkit (PTK-1; PTK-r recipes, owner 12-18): an edit's progress on the player, the player
 * showing the file's new version (the original is never changed and nothing is written beside it), Undo walking the
 * recipe one step, Back to original, Save as new video, a slider's live preview (where a trim falls, a speed, a tilt),
 * and the answer to Joybot's offer to tidy older saved versions. Main thread.
 */
final class PlayerEdits {

    private static final String TAG = "PlayerEdits";

    private final PlayerActivity a;
    private final Handler main = new Handler(Looper.getMainLooper());
    /** The last offer to tidy (what "keep original + newest" would remove). */
    @Nullable private EditTrail.Offer offer;
    private boolean previewing, wasPlaying;

    PlayerEdits(@NonNull PlayerActivity a) { this.a = a; }

    /** The player opened a file: one with edits plays them (made again if the cache let its render go). */
    void opened() {
        final LibraryItem source = a.item;
        QuickEditRunner.show(a, source, a.uri, new QuickEditRunner.Listener() {
            @Override public void progress(int percent) {
                if (percent > 0 && percent < 100) a.working(a.getString(R.string.ptk_your_edits), percent);
            }

            @Override public void done(@NonNull QuickEditRunner.Outcome o) {
                a.workingDone();
                if (alive() && a.item == source && o.version != null) {
                    FLog.i(TAG, "plays with its edits: " + LibraryEditCopies.keyOf(source));
                    a.playVersion(o.version);
                }
            }
        });
    }

    void make(@NonNull QuickEdit e, @NonNull Map<String, Double> values, @NonNull PlayerHands.Then then) {
        final LibraryItem source = a.item;
        final Uri uri = a.uri;
        ExoPlayer p = a.player();
        double playhead = p != null ? p.getCurrentPosition() / 1000.0 : 0;
        FLog.i(TAG, "quick edit " + e.id + " " + values + " at " + playhead + " s on " + source.key);
        a.working(e.label, 0);
        QuickEditRunner.run(a, source, uri, e, values, playhead, after(e.label, source, then, true));
    }

    /** Save as new video: the edited version becomes a real file beside the original (Undo bins that file). */
    void saveAsNew(@NonNull PlayerHands.Then then) {
        a.working(a.getString(R.string.ptk_save_new), 0);
        QuickEditRunner.saveAsNew(a, a.item, a.uri, after(a.getString(R.string.ptk_save_new), a.item, then, false));
    }

    /** Back to the original: every edit off (Undo turns them all back on in one press). */
    void revert(@NonNull PlayerHands.Then then) {
        final LibraryItem source = a.item;
        final Uri uri = a.uri;
        final int[] on = {0};
        new Thread(() -> {
            on[0] = com.fadcam.ui.player.edit.EditStackStore.read(a).onCount(LibraryEditCopies.keyOf(source));
            main.post(() -> QuickEditRunner.revert(a, source, new QuickEditRunner.Listener() {
                @Override public void progress(int percent) { }

                @Override public void done(@NonNull QuickEditRunner.Outcome o) {
                    if (o.changed && alive() && a.item == source) a.playVersion(null);
                    then.done(new PlayerHands.Result(o.said, !o.changed ? null : () ->
                            QuickEditRunner.turnOn(a, source, uri, on[0], shown(source))));
                }
            }));
        }, "player-revert").start();
    }

    /**
     * Share with the edits: the version showing, under a name that says what was done, through Android's share
     * sheet. One file in the share folder at a time (the last share's goes), and never past the free-space check.
     */
    void shareEdited() {
        final java.io.File v = a.versionFile();
        final LibraryItem source = a.item;
        if (v == null) return;
        new Thread(() -> {
            String no = null;
            android.net.Uri link = null;
            String name = null;
            try {
                java.util.List<com.fadcam.ui.player.edit.EditStack.Step> steps =
                        com.fadcam.ui.player.edit.EditStackStore.read(a).steps(LibraryEditCopies.keyOf(source));
                name = QuickEditRunner.nameFor(source, steps, null, v.getName().endsWith(".m4a") ? "m4a" : "mp4");
                no = com.fadcam.ui.player.edit.SpaceCheck.refusal(com.fadcam.ui.player.edit.EditStackStore.freeBytes(a), v.length());
                if (no == null) {
                    java.io.File dir = new java.io.File(a.getCacheDir(), "ptk-share");
                    java.io.File[] old = dir.listFiles();
                    if (old != null) for (java.io.File f : old) f.delete();
                    if (!dir.isDirectory()) dir.mkdirs();
                    java.io.File out = new java.io.File(dir, name.replace('/', '-'));
                    try (java.io.InputStream in = new java.io.FileInputStream(v);
                         java.io.OutputStream o = new java.io.FileOutputStream(out)) {
                        byte[] buf = new byte[1 << 16];
                        int n;
                        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                    }
                    link = androidx.core.content.FileProvider.getUriForFile(a, a.getPackageName() + ".provider", out);
                }
            } catch (Exception e) {
                FLog.w(TAG, "share with edits failed", e);
                no = "I couldn't get it ready to share: " + e.getMessage();
            }
            final String why = no, title = name;
            final android.net.Uri u = link;
            main.post(() -> {
                if (!alive()) return;
                if (why != null || u == null) { a.say(why != null ? why : "I couldn't share it.", 4000L); return; }
                android.content.Intent send = new android.content.Intent(android.content.Intent.ACTION_SEND)
                        .setType(source.isAudio() ? "audio/*" : "video/mp4").putExtra(android.content.Intent.EXTRA_STREAM, u)
                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                a.startActivity(android.content.Intent.createChooser(send, title));
            });
        }, "player-share").start();
    }

    /** What a job does to the player when it ends: the new version plays, a written file is announced. */
    private QuickEditRunner.Listener after(@NonNull String label, @NonNull LibraryItem source,
                                           @NonNull PlayerHands.Then then, boolean step) {
        final Uri uri = a.uri;
        return new QuickEditRunner.Listener() {
            @Override public void progress(int percent) { a.working(label, percent); }

            @Override public void done(@NonNull QuickEditRunner.Outcome o) {
                a.workingDone();
                if (o.changed) {
                    if (alive() && a.item == source) a.playVersion(o.version);
                    then.done(new PlayerHands.Result(o.said, () -> QuickEditRunner.undo(a, source, uri, shown(source))));
                    return;
                }
                if (o.copy == null) { then.done(new PlayerHands.Result(o.said, null)); return; }
                final LibraryItem copy = o.copy;
                if (o.offer != null) {
                    offer = o.offer;
                    PlayerHands.followUp(PlayerHands.FollowUp.offer(o.offer));
                }
                then.done(new PlayerHands.Result(o.said, () -> takeBack(copy)));
            }
        };
    }

    /** After an Undo or a redo in the background: the player shows the version it left. */
    private QuickEditRunner.Listener shown(@NonNull LibraryItem source) {
        return new QuickEditRunner.Listener() {
            @Override public void progress(int percent) {
                if (percent > 0 && percent < 100) a.working(a.getString(R.string.ptk_your_edits), percent);
            }

            @Override public void done(@NonNull QuickEditRunner.Outcome o) {
                a.workingDone();
                if (!o.said.isEmpty()) a.say(o.said, 1600L);
                if (o.changed && alive() && a.item == source) a.playVersion(o.version);
            }
        };
    }

    private boolean alive() { return !a.isFinishing() && !a.isDestroyed(); }

    /** Undo of a written file (Save as new, a shrunk copy, a GIF): it goes to Recently deleted. */
    private void takeBack(@NonNull LibraryItem copy) {
        final Context app = a.getApplicationContext();
        final String key = LibraryEditCopies.keyOf(copy);
        LibraryEditCopies.remove(app, Collections.singletonList(copy), (message, undo) -> {
            if (undo == null) { FLog.w(TAG, "undo could not remove " + key + ": " + message); return; }
            TrailStore.change(app, t -> t.gone(key));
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
            then.done(new PlayerHands.Result("OK, I left every version where it is.", null));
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
