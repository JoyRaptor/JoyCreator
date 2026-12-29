package com.fadcam.ui.player;

import android.Manifest;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.view.TextureView;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.exoplayer.ExoPlayer;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.services.PlaybackService;
import com.fadcam.ui.library.LibraryVideoActions;

import java.io.OutputStream;

/**
 * The open player's actions, as Joybot's chat buttons and tools call them ({@link PlayerHands.Video}): the same
 * Library actions as a card's sheet, plus the old ⋮ sheet's screen-off play, sleep timer and speeds. Each returns
 * its words for the chat and, where it changed something that can be taken back, one undo.
 */
final class PlayerVideo implements PlayerHands.Video {

    private static final String TAG = "PlayerVideo";

    private final PlayerActivity a;
    private final SharedPreferencesManager prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private long sleepAtMs;
    private boolean handedOff;
    @androidx.annotation.Nullable private Runnable pending;

    private final Runnable sleep = new Runnable() {
        @Override public void run() {
            sleepAtMs = 0L;
            ExoPlayer p = a.player();
            if (p != null) p.pause();
            a.say(a.getString(R.string.player_sleep_done));
        }
    };

    PlayerVideo(@NonNull PlayerActivity a) {
        this.a = a;
        this.prefs = SharedPreferencesManager.getInstance(a);
    }

    @NonNull @Override public String uri() { return a.uri.toString(); }
    @NonNull @Override public String name() { return a.item.name; }
    @Override public long durationMs() { return a.duration(); }
    @Override public long positionMs() { ExoPlayer p = a.player(); return p != null ? p.getCurrentPosition() : 0L; }
    @Override public float speed() { return a.speed; }
    @Override public boolean playsWithScreenOff() { return prefs.isBackgroundPlaybackEnabled(); }

    @Override public boolean paused() { ExoPlayer p = a.player(); return p == null || !p.getPlayWhenReady(); }

    @NonNull @Override public PlayerHands.Result play(boolean on) {
        if (a.player() == null) return new PlayerHands.Result(a.getString(R.string.player_cannot_play), null);
        boolean ended = a.player().getPlaybackState() == androidx.media3.common.Player.STATE_ENDED;
        if (paused() != on && !(on && ended)) return new PlayerHands.Result(a.getString(on ? R.string.player_hands_playing_already : R.string.player_hands_paused_already), null);
        if (on || a.player().isPlaying()) a.togglePlay();
        else a.player().pause();
        return new PlayerHands.Result(a.getString(on ? R.string.player_hands_playing : R.string.player_hands_paused), null);
    }

    @NonNull @Override public PlayerHands.Result seek(long ms) {
        if (a.player() == null) return new PlayerHands.Result(a.getString(R.string.player_cannot_play), null);
        final long was = positionMs(), dur = a.duration();
        final long to = dur > 0 ? Math.max(0L, Math.min(ms, dur)) : Math.max(0L, ms);
        a.seek().to(to);
        return new PlayerHands.Result(a.getString(R.string.player_hands_at, clock(to)), () -> a.seek().to(was));
    }

    @NonNull @Override public PlayerHands.Result soundOn() {
        if (!a.silent()) return new PlayerHands.Result(a.getString(R.string.player_hands_sound_already), null);
        a.soundOn();
        return new PlayerHands.Result(a.getString(R.string.player_hands_sound), null);
    }

    private static String clock(long ms) {
        return String.format(java.util.Locale.ROOT, "%d:%02d", ms / 60_000L, ms / 1000L % 60L);
    }

    @Override public int sleepMinutesLeft() {
        if (sleepAtMs <= 0L) return 0;
        return (int) Math.max(1L, (sleepAtMs - System.currentTimeMillis() + 59_999L) / 60_000L);
    }

    @NonNull @Override public PlayerHands.Result share() {
        if (a.edited()) {                                     // PTK-r: what you see is what you send
            a.edits().shareEdited();
            return new PlayerHands.Result(a.getString(R.string.ptk_sharing_edited), null);
        }
        LibraryVideoActions.share(a, a.item);
        return new PlayerHands.Result(a.getString(R.string.player_sharing), null);
    }

    @NonNull @Override public PlayerHands.Result editInStudio() {
        if (!LibraryVideoActions.canOpenInStudio(a.item)) return new PlayerHands.Result(a.getString(R.string.player_not_for_studio), null);
        LibraryVideoActions.openInStudio(a, a.item);
        return new PlayerHands.Result(a.getString(R.string.player_opened_studio), null);
    }

    @NonNull @Override public PlayerHands.Result askToRename() {
        if (!LibraryVideoActions.canRenameOrMove(a.item)) return new PlayerHands.Result(a.getString(R.string.player_not_in_folder), null);
        inFront(() -> LibraryVideoActions.askRename(a, a.item, this::followed));
        return new PlayerHands.Result(a.getString(R.string.player_rename_asked), null);
    }

    @NonNull @Override public PlayerHands.Result askToMove() {
        if (!LibraryVideoActions.canRenameOrMove(a.item)) return new PlayerHands.Result(a.getString(R.string.player_not_in_folder), null);
        inFront(() -> LibraryVideoActions.askMove(a, a.item, this::followed));
        return new PlayerHands.Result(a.getString(R.string.player_move_asked), null);
    }

    @NonNull @Override public PlayerHands.Result showInLibrary() {
        LibraryVideoActions.showInLibrary(a, a.item);
        main.post(a::finish);
        return new PlayerHands.Result(a.getString(R.string.player_showing_library), null);
    }

    /** A rename or move went through: say so, and the player now holds the file's new card (its name on top). */
    private void followed(@NonNull String message, @androidx.annotation.Nullable com.fadcam.ui.library.LibraryItem now) {
        a.say(message);
        if (now != null) a.became(now);
    }

    @NonNull @Override public PlayerHands.Result info() {
        inFront(() -> LibraryVideoActions.showDetails(a, a.item));
        return new PlayerHands.Result(a.getString(R.string.player_details), null);
    }

    /**
     * A pop-up of the player's own (details, the Delete question): now when the player is in front, else as soon as
     * it is again (on an upright phone Joybot's chat is a screen of its own over the player, and goes back to it).
     */
    private void inFront(@NonNull Runnable r) {
        FLog.i(TAG, "pop-up asked; player in front: " + a.isInFront());
        if (a.isInFront()) r.run();
        else pending = r;
    }

    /** The player is in front again: show what was waiting for it. */
    void inFrontAgain() {
        Runnable r = pending;
        pending = null;
        if (r != null) { FLog.i(TAG, "player in front again: showing the waiting pop-up"); main.postDelayed(r, 250L); }
    }

    /** LIB-m2: the exact frame at the playhead, full size, beside the video; the undo puts that file in Trash. */
    @Override public void saveFrame(@NonNull com.fadcam.ui.library.VideoKeep.Picture kind, @NonNull PlayerHands.Then then) {
        com.fadcam.ui.library.VideoKeepRun.saveFrame(a, a.item.uri, nameWithEnding(), a.item.folderPath, positionMs(), kind,
                (rel, said) -> then.done(kept(rel, said)));
    }

    /** LIB-m1: the video's sound as M4A or MP3, beside the video; the undo puts that file in Trash. */
    @Override public void saveSound(@NonNull com.fadcam.ui.library.VideoKeep.Sound kind, @NonNull PlayerHands.Then then) {
        com.fadcam.ui.library.VideoKeepRun.saveSound(a, a.item.uri, nameWithEnding(), a.item.folderPath, kind,
                (rel, said) -> then.done(kept(rel, said)));
    }

    @NonNull private String nameWithEnding() {
        return a.item.fileName != null ? a.item.fileName : a.item.name;
    }

    @NonNull private PlayerHands.Result kept(@Nullable String rel, @NonNull String said) {
        if (rel == null) return new PlayerHands.Result(said, null);
        final android.content.Context app = a.getApplicationContext();
        return new PlayerHands.Result(said, () -> com.fadcam.ui.library.VideoKeepRun.takeBack(app, rel));
    }

    @NonNull @Override public PlayerHands.Result askToTrash() {
        if (!LibraryVideoActions.canTrash(a.item)) return new PlayerHands.Result(a.getString(R.string.player_cannot_trash), null);
        inFront(this::confirmTrash);
        return new PlayerHands.Result(a.getString(R.string.player_trash_asked), null);
    }

    /** Delete is always confirmed (owner, 12-10); yes moves it, closes the player and offers Undo where you land. */
    private void confirmTrash() {
        if (a.isFinishing() || a.isDestroyed()) return;
        FLog.i(TAG, "asking before Delete");
        ExoPlayer p = a.player();
        if (p != null) p.pause();
        com.fadcam.ui.faditor.StudioDialog.danger(a)
                .kind(com.fadcam.ui.dialogkit.DialogKind.DELETE)
                .setTitle(a.getString(R.string.player_trash_title, a.item.name))
                .setMessage(R.string.player_trash_message)
                .setPositiveButton(R.string.btn_move_to_trash, (d, w) -> {
                    final android.content.Context app = a.getApplicationContext();
                    LibraryVideoActions.trash(a, a.item, (message, undo) -> {
                        if (undo == null) {
                            com.fadcam.ui.dialogkit.JoyToast.error(app, message, android.widget.Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (!a.isFinishing()) a.finish();             // nothing left to play
                        // Said on the screen you land on (the Library), with its Undo.
                        main.postDelayed(() -> com.fadcam.ui.dialogkit.JoyToast.makeText(app, message, android.widget.Toast.LENGTH_LONG)
                                .action(app.getString(R.string.library_undo_trash), undo).show(), 400L);
                    });
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
    }

    @NonNull @Override public PlayerHands.Result keepPlayingWithScreenOff(boolean on) {
        boolean before = prefs.isBackgroundPlaybackEnabled();
        prefs.setBackgroundPlaybackEnabled(on);
        String said = a.getString(on ? R.string.player_screen_off_on : R.string.player_screen_off_off);
        if (on && !mayNotify()) said += "\n" + a.getString(R.string.player_screen_off_needs_notifications);
        return new PlayerHands.Result(said, before == on ? null : () -> prefs.setBackgroundPlaybackEnabled(before));
    }

    @NonNull @Override public PlayerHands.Result sleepTimer(int minutes) {
        final long beforeAt = sleepAtMs;
        main.removeCallbacks(sleep);
        sleepAtMs = minutes > 0 ? System.currentTimeMillis() + minutes * 60_000L : 0L;
        if (minutes > 0) main.postDelayed(sleep, minutes * 60_000L);
        String said = minutes > 0 ? a.getString(R.string.player_sleep_set, minutes) : a.getString(R.string.player_sleep_off);
        return new PlayerHands.Result(said, () -> {
            main.removeCallbacks(sleep);
            long left = beforeAt - System.currentTimeMillis();
            sleepAtMs = left > 0 ? beforeAt : 0L;
            if (left > 0) main.postDelayed(sleep, left);
        });
    }

    @NonNull @Override public PlayerHands.Result setSpeed(float speed) {
        final float before = a.speed;
        final float to = Math.max(0.25f, Math.min(4f, speed));
        apply(to);
        return new PlayerHands.Result(a.getString(R.string.player_speed_set, PlayerActivity.speedWords(to)),
                before == to ? null : () -> apply(before));
    }

    private void apply(float s) {
        a.speed = s;
        ExoPlayer p = a.player();
        if (p != null) p.setPlaybackParameters(new PlaybackParameters(s));
        a.keys().dress();
    }

    // ── PLAY-g4: how the player looks ────────────────────────────────────────

    @Override public boolean look(@NonNull LookPart part) {
        return part == LookPart.CAPTIONS ? a.words().on() : PlayerLook.on(a, part);
    }

    @NonNull @Override public PlayerHands.Result setLook(@NonNull LookPart part, boolean on) {
        if (look(part) == on) return new PlayerHands.Result(a.getString(R.string.player_look_same), null);
        dress(part, on);
        return new PlayerHands.Result(a.getString(words(part, on)), () -> dress(part, !on));
    }

    private void dress(LookPart part, boolean on) {
        if (part == LookPart.CAPTIONS) { a.keys().captions(on); return; }
        PlayerLook.set(a, part, on);
        a.dressLook();
    }

    private static int words(LookPart part, boolean on) {
        switch (part) {
            case AMBIENT: return on ? R.string.player_look_ambient_on : R.string.player_look_ambient_off;
            case GRAFFITI: return on ? R.string.player_look_graffiti_on : R.string.player_look_graffiti_off;
            case SLANTED: return on ? R.string.player_look_slanted_on : R.string.player_look_slanted_off;
            case OLD_WAVE: return on ? R.string.player_look_old_wave_on : R.string.player_look_old_wave_off;
            case SCISSORS: return on ? R.string.player_look_scissors_on : R.string.player_look_scissors_off;
            case FILL: return on ? R.string.player_look_fill_on : R.string.player_look_fill_off;
            default: return on ? R.string.player_look_captions_on : R.string.player_look_captions_off;
        }
    }

    // ── PTK-1: quick edits; PTK-r: a recipe on the original ──────────────────

    @Override public boolean hasPicture() { return !a.item.isAudio(); }

    @Override public boolean hasSound() { return a.hasSound(); }

    @Override public boolean edited() { return a.edited(); }

    @Override public void saveAsNew(@NonNull PlayerHands.Then then) { a.edits().saveAsNew(then); }

    @Override public void revert(@NonNull PlayerHands.Then then) { a.edits().revert(then); }

    @Override public void quickEdit(@NonNull com.fadcam.ui.player.edit.QuickEdit e,
                                    @NonNull java.util.Map<String, Double> values,
                                    @NonNull java.util.Map<String, String> texts, @NonNull PlayerHands.Then then) {
        a.edits().make(e, values, texts, then);
    }

    @Override public void pickFile(boolean sound, @NonNull java.util.function.BiConsumer<String, String> then) {
        a.pickFile(sound, then);
    }

    @Override public void preview(@NonNull com.fadcam.ui.player.edit.QuickEdit.Preview kind, double value) {
        a.edits().preview(kind, value);
    }

    @Override public void previewEnd() { a.edits().previewEnd(); }

    @Override public void tidy(@NonNull com.fadcam.ui.player.edit.EditTrail.Choice c, @NonNull PlayerHands.Then then) {
        a.edits().tidy(c, then);
    }

    // ── screen off (the classic player's hand-off to PlaybackService) ─────────

    /** On leaving the screen: true when the video carries on with the screen off (a notification shows it). */
    boolean handOffToScreenOff() {
        ExoPlayer p = a.player();
        if (p == null || !p.isPlaying() || !prefs.isBackgroundPlaybackEnabled() || !mayNotify()) return false;
        // The service's own timer counts from the hand-off: give it what is left of ours.
        if (sleepAtMs > 0L) prefs.setBackgroundPlaybackTimerSeconds(
                (int) Math.max(1L, (sleepAtMs - System.currentTimeMillis()) / 1000L));
        try {
            Intent svc = new Intent(a, PlaybackService.class).setAction(PlaybackService.ACTION_START)
                    .putExtra(PlaybackService.EXTRA_URI, a.uri)
                    .putExtra(PlaybackService.EXTRA_SPEED, p.getPlaybackParameters().speed)
                    .putExtra(PlaybackService.EXTRA_MUTED, p.getVolume() == 0f)
                    .putExtra(PlaybackService.EXTRA_POSITION_MS, p.getCurrentPosition())
                    .putExtra(PlaybackService.EXTRA_PLAY_WHEN_READY, true)
                    .putExtra(PlaybackService.EXTRA_FORCE_SHOW_NOTIFICATION, true);
            ContextCompat.startForegroundService(a, svc);
            handedOff = true;
            return true;
        } catch (Exception e) {
            FLog.w(TAG, "screen-off play not started", e);
            return false;
        }
    }

    /** Back on screen: the picture takes the shared player again (the service keeps playing, as before). */
    void backFromScreenOff() {
        handedOff = false;
        inFrontAgain();
    }

    /** The player is going: the screen-off service stops with it, as the classic player's did. */
    void closing() {
        main.removeCallbacks(sleep);
        try {
            a.startService(new Intent(a, PlaybackService.class).setAction(PlaybackService.ACTION_STOP));
        } catch (Exception ignored) {}
    }

    private boolean mayNotify() {
        return Build.VERSION.SDK_INT < 33
                || ContextCompat.checkSelfPermission(a, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }
}
