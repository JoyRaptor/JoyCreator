package com.fadcam.vislab.room;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.DialogKind;
import com.fadcam.ui.dialogkit.JoyBanner;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.StudioDialog;
import com.fadcam.ui.faditor.export.ExportFailureCause;
import com.fadcam.ui.faditor.export.ExportService;
import com.fadcam.ui.faditor.export.ExportSheetParts;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.ExportSettings;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.rendering.RenderingFilmView;
import com.fadcam.ui.faditor.roomsend.RoomLanding;
import com.fadcam.ui.faditor.roomsend.RoomSend;
import com.fadcam.ui.library.ExportNotice;
import com.fadcam.vislab.studio.LooksCarried;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * MusicScape's "Share a video" (owner's pick 4B, 12-23: "Share a video makes the file from here, with your song"): the look
 * on screen and the song playing, made into a video without a stop in Studio.
 *
 * <p>It is Studio's own export: a project in memory only (the song, the look filling the picture) is handed to
 * {@link ExportService} as Studio hands it one, so the film is what Studio would have made, and nothing is left in the
 * person's projects. One at a time; leaving the room lets it carry on, and the finished notice (Share first) comes up on
 * whichever of the app's screens is in front.</p>
 */
final class ShareVideo {

    private static final String TAG = "ShareVideo";
    private static final String PREFS = "vislab_share";
    /** Where the song's copy waits for the export; old ones are swept by the next. */
    private static final String DIR = "vislab_share";

    static final String[] SHAPES = {"9_16", "1_1", "16_9"};
    private static final int[] SHAPE_NAMES = {R.string.vl_share_tall, R.string.vl_share_square, R.string.vl_share_wide};
    private static final int[] SHAPE_TIPS = {R.string.vl_share_tall_tip, R.string.vl_share_square_tip, R.string.vl_share_wide_tip};
    /** Lengths offered, in seconds; 0 is the whole song. */
    private static final int[] LENGTHS = {15, 30, 60, 0};
    /** A moment closer to the start than this is the start. */
    private static final double SAME_AS_START = 3;

    /** What the room says when the card opens, and its doors back into it. */
    interface Room {
        /** The look and its name; null when there is none. */
        @Nullable String[] look();

        /** The song playing, or null for the microphone: a video needs a song. */
        @Nullable RoomSend.Song song();

        /** The song's length in seconds, or 0 when it is not known. */
        double songSeconds();

        /** Where the song is now, in seconds. */
        double songNow();

        /** Put the song picker up; {@link #show} again when one was picked. */
        void pickSong();

        /** Back to the demo song. */
        void demoSong();

        /** The look rests while the video is made in front of it (one phone, one graphics chip), and carries on after. */
        void rest(boolean resting);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** The video being made, or null. Main thread. */
    @Nullable private static ShareVideo making;
    /** The card that asks, while it is up. */
    @Nullable private static Dialog asking;

    private final Activity a;
    private final Room room;
    private final Context app;
    private final String lookId, lookName;
    private final RoomSend.Song song;
    private final double songSeconds, now;
    private int shape, length;
    private boolean fromNow;
    @Nullable private Dialog card;
    @Nullable private ProgressBar bar;
    @Nullable private TextView line;
    @Nullable private BroadcastReceiver ears;
    private boolean resting, stopped, handedOver;
    @Nullable private File songCopy;

    private ShareVideo(@NonNull Activity a, @NonNull Room room, @NonNull String[] look, @NonNull RoomSend.Song song) {
        this.a = a;
        this.room = room;
        this.app = a.getApplicationContext();
        lookId = look[0];
        lookName = look[1];
        this.song = song;
        songSeconds = room.songSeconds();
        now = room.songNow();
        SharedPreferences p = a.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        shape = Math.max(0, Math.min(SHAPES.length - 1, p.getInt("shape", 0)));
        length = Math.max(0, Math.min(LENGTHS.length - 1, p.getInt("length", 1)));
        if (!offered(length, songSeconds)) length = LENGTHS.length - 1;
    }

    /** Ask what kind of video, or say what is missing. A second tap while one is being made shows that one. */
    static void show(@NonNull Activity a, @NonNull Room room) {
        if (a.isFinishing() || a.isDestroyed()) return;
        if (asking != null && asking.isShowing()) return;  // a double tap
        if (making != null) {
            making.showProgress(a, room);
            return;
        }
        if (ExportService.isRunning(a)) {
            JoyToast.warn(a, R.string.vl_share_busy, Toast.LENGTH_LONG).show();
            return;
        }
        String[] look = room.look();
        if (look == null) return;
        RoomSend.Song song = room.song();
        if (song == null) {
            asking = StudioDialog.builder(a).kind(DialogKind.FORK)
                    .setTitle(R.string.vl_share_needs_song)
                    .setMessage(R.string.vl_share_needs_song_why)
                    .setPositiveButton(R.string.vl_share_pick_song, (d, w) -> room.pickSong())
                    .setNegativeButton(R.string.vl_share_use_demo, (d, w) -> {
                        asking = null;
                        room.demoSong();
                        show(a, room);
                    })
                    .show();
            return;
        }
        new ShareVideo(a, room, look, song).ask();
    }

    /** The room is going: its card goes with it, the video carries on. */
    static void leave(@NonNull Activity a) {
        Dialog up = asking;
        asking = null;
        if (up != null && up.isShowing()) up.dismiss();
        ShareVideo m = making;
        if (m != null && m.cardOn == a) m.closeCard();     // (not the card of the room opened after it: Android ends the old one late)
    }

    /** True while a video is being made (for checks). */
    static boolean busy() { return making != null; }

    // ── which lengths, which piece ───────────────────────────────────────────

    /** A length is offered when the song is longer than it (or its length is not known); the whole song always is. */
    static boolean offered(int i, double songSeconds) {
        return LENGTHS[i] == 0 || songSeconds <= 0 || songSeconds > LENGTHS[i] + 0.5;
    }

    /** The piece in ms, {from, to}, of a song {@code songMs} long; null is all of it. The piece always fits, starting earlier if it must. */
    @Nullable
    static long[] piece(int lengthSeconds, boolean fromNow, double nowSeconds, long songMs) {
        if (lengthSeconds <= 0 || songMs <= lengthSeconds * 1000L) return null;
        long len = lengthSeconds * 1000L;
        long from = fromNow ? Math.max(0, Math.min(Math.round(nowSeconds * 1000), songMs - len)) : 0;
        return new long[]{from, from + len};
    }

    @NonNull
    static String clock(double seconds) {
        long s = Math.round(seconds);
        return s >= 3600 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    // ── the card ─────────────────────────────────────────────────────────────

    private void ask() {
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = SheetKit.dp(a, 20);
        body.setPadding(pad, 0, pad, 0);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            body.removeAllViews();
            row(body, R.string.vl_share_shape, strings(SHAPE_NAMES), strings(SHAPE_TIPS), null, shape, i -> { shape = i; paint[0].run(); });
            String[] names = new String[LENGTHS.length];
            boolean[] in = new boolean[LENGTHS.length];
            for (int i = 0; i < LENGTHS.length; i++) {
                in[i] = offered(i, songSeconds);
                names[i] = LENGTHS[i] == 0
                        ? songSeconds > 0 ? a.getString(R.string.vl_share_whole_time, clock(songSeconds)) : a.getString(R.string.vl_share_whole)
                        : LENGTHS[i] < 60 ? a.getString(R.string.vl_share_seconds, LENGTHS[i]) : a.getString(R.string.vl_share_minute);
            }
            row(body, R.string.vl_share_length, names, names, in, length, i -> { length = i; paint[0].run(); });
            if (LENGTHS[length] > 0 && now > SAME_AS_START) {
                String[] starts = {a.getString(R.string.vl_share_from_start), a.getString(R.string.vl_share_from_now, clock(now))};
                String[] tips = {a.getString(R.string.vl_share_from_start_tip), a.getString(R.string.vl_share_from_now_tip)};
                row(body, R.string.vl_share_from, starts, tips, null, fromNow ? 1 : 0, i -> { fromNow = i == 1; paint[0].run(); });
            }
        };
        paint[0].run();
        ScrollView scroll = new ScrollView(a);
        scroll.addView(body);
        boolean[] going = {false};
        AlertDialog d = StudioDialog.builder(a).kind(DialogKind.FORK)
                .setTitle(R.string.vl_share_title)
                .setView(scroll)
                .setPositiveButton(R.string.vl_share_go, (x, w) -> {
                    if (going[0]) return;
                    going[0] = true;
                    start();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        d.setOnDismissListener(x -> { if (asking == d) asking = null; });
        asking = d;
        d.show();
        plain(scroll);
        SheetKit.label(d.getButton(AlertDialog.BUTTON_POSITIVE), a.getString(R.string.vl_share_go_tip));
    }

    @NonNull
    private String[] strings(@NonNull int[] ids) {
        String[] out = new String[ids.length];
        for (int i = 0; i < ids.length; i++) out[i] = a.getString(ids[i]);
        return out;
    }

    /** With a keyboard plugged in, the part that scrolls lit up as one grey box; the choices inside still light up one by one. */
    private static void plain(@NonNull View v) {
        if (android.os.Build.VERSION.SDK_INT < 26) return;
        for (Object at = v; at instanceof View; at = ((View) at).getParent()) ((View) at).setDefaultFocusHighlightEnabled(false);
    }

    private interface Pick { void at(int i); }

    private void row(@NonNull LinearLayout into, int title, @NonNull String[] names, @NonNull String[] tips, @Nullable boolean[] in,
                     int on, @NonNull Pick pick) {
        TextView t = new TextView(a);
        t.setText(title);
        t.setTextColor(Studio.INK_FAINT);
        t.setTextSize(12);
        t.setPadding(0, SheetKit.dp(a, 12), 0, SheetKit.dp(a, 6));
        into.addView(t);
        com.google.android.material.chip.ChipGroup g = new com.google.android.material.chip.ChipGroup(a);   // (wraps when text is large)
        g.setChipSpacing(SheetKit.dp(a, 6));
        for (int i = 0; i < names.length; i++) {
            if (in != null && !in[i]) continue;
            final int at = i;
            TextView c = SheetKit.chip(a, names[i]);
            if (i == on) {                                 // chosen: solid cyan, the words punched out
                c.setBackground(SheetKit.pillBackground(a, Studio.ARMED));
                c.setTextColor(Studio.ON_GO);
            }
            c.setSelected(i == on);
            SheetKit.label(c, tips[i]);
            c.setOnClickListener(v -> pick.at(at));
            g.addView(c, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        into.addView(g);
    }

    // ── making it ────────────────────────────────────────────────────────────

    private void start() {
        if (making != null || a.isFinishing() || a.isDestroyed()) return;
        making = this;
        a.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("shape", shape).putInt("length", length).apply();
        showProgress(a, room);
        VisLabSession looks = VisLabSession.get(app);
        final String mine = looks.lookJson(lookId);        // as it stands now: a change after this is not in the film
        final String look = mine == null ? null : LooksCarried.inBrand(mine, looks.brand());
        final int len = LENGTHS[length];
        new Thread(() -> {
            try {
                File dir = new File(app.getCacheDir(), DIR);
                if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no folder for the song");
                File[] old = dir.listFiles();
                if (old != null) for (File f : old) //noinspection ResultOfMethodCallIgnored
                    f.delete();                            // (one video at a time: whatever is there is finished with)
                AudioClip music;
                try {
                    music = RoomSend.songClip(app, dir, song);
                } catch (Exception e) {
                    if (song.uri == null || ExportFailureCause.classify(e.getClass().getName(), String.valueOf(e)) == ExportFailureCause.STORAGE_FULL) throw e;
                    FLog.w(TAG, "the song cannot be read", e);
                    MAIN.post(this::songGone);
                    return;
                }
                String path = music.getSourceUri().getPath();
                songCopy = path == null ? null : new File(path);
                // only the piece goes in: asked for a range, the export draws the whole song first and cuts it after
                long[] piece = piece(len, fromNow, now, music.getSourceDurationMs());
                if (piece != null) {
                    music.setOutPointMs(piece[1]);
                    music.setInPointMs(piece[0]);
                }
                ProjectStorage storage = new ProjectStorage(app);
                String copy = storage.toJson(film(app, music, lookId, lookName, SHAPES[shape], LooksCarried.backdrop(look)));
                File snapshot = snapshot(look == null ? copy : LooksCarried.with(java.util.Collections.singletonMap(lookId, look), copy));
                MAIN.post(() -> handOver(snapshot));
            } catch (Exception | OutOfMemoryError e) {
                FLog.w(TAG, "not started", e instanceof Exception ? (Exception) e : new RuntimeException(e));
                MAIN.post(() -> failed(String.valueOf(e), e.getClass().getName()));
            }
        }, "share-video").start();
    }

    /**
     * The project the export reads: the song from the start, and the look over the whole picture for as long as it plays.
     * Under it lies the look's own backdrop for as long (Studio draws looks see-through: Ink's cream paper came out black, 12-24),
     * as Studio lays black under a song with nothing filmed: the export refuses a project with no
     * clip at all ("The video wasn't made", Note 9, 12-23).
     */
    @NonNull
    static FaditorProject film(@NonNull Context c, @NonNull AudioClip music, @NonNull String lookId, @NonNull String name, @NonNull String shape, int backdrop) {
        FaditorProject p = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.roomFilm(name);
        p.setCanvasPreset(shape);
        p.getTimeline().addAudioClip(music);
        RoomLanding.Sound s = RoomLanding.soundAt(p.getTimeline(), 0L);
        if (s == null) throw new IllegalStateException("no sound");
        com.fadcam.ui.faditor.model.WaveformOverlayInstance look = RoomLanding.addLook(p, lookId, s, null);
        String[] wh = shape.split("_");
        Uri plain = com.fadcam.ui.faditor.model.SolidColourFile.ensure(c, backdrop, Float.parseFloat(wh[0]) / Float.parseFloat(wh[1]));
        if (plain == null) throw new IllegalStateException("nothing to lay under the look");
        Clip under = new Clip(plain, Math.max(100L, s.end));
        under.setImageClip(true);
        under.setAudioMuted(true);
        p.getTimeline().addClip(under);
        look.setCenter(0.5f, 0.5f);
        look.setSize(1f, 1f);
        p.getExportSettings().setResolution(ExportSettings.Resolution.FHD_1080P);
        p.getExportSettings().setQuality(ExportSettings.Quality.HIGH);
        return p;
    }

    /** Studio's own hand-over file ({@code FaditorEditorActivity.writeExportSnapshotFile}), which the export reads and deletes. */
    @NonNull
    private File snapshot(@NonNull String json) throws java.io.IOException {
        File dir = new File(app.getFilesDir(), "faditor");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new java.io.IOException("no folder for the export");
        File f = new File(dir, "export_snapshot_" + java.util.UUID.randomUUID() + ".json");
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(json.getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            //noinspection ResultOfMethodCallIgnored
            f.delete();
            throw e;
        }
        return f;
    }

    private void handOver(@NonNull File snapshot) {
        if (stopped) {                                     // Stop while the song was still being read
            //noinspection ResultOfMethodCallIgnored
            snapshot.delete();
            end();
            return;
        }
        ears = ExportSheetParts.receiver(new ExportSheetParts.Events() {
            @Override public void onStarted() { }

            @Override public void onProgress(float p, int item, int items, long bytes, long etaMs, @Nullable String phase) { progress(p); }

            @Override public void onFinalizing() { progress(1f); }

            @Override public void onCompleted(@Nullable String output, boolean audioOnly, boolean copyToFolderFailed) {
                done(output, copyToFolderFailed);
            }

            @Override public void onError(@Nullable String message, @Nullable String errorClass) { failed(message, errorClass); }

            @Override public void onCancelled() { spend(); end(); }
        });
        ExportSheetParts.listen(app, ears);
        Intent i = new Intent(app, ExportService.class).setAction(ExportService.ACTION_START_EXPORT)
                .putExtra(ExportService.EXTRA_PROJECT_SNAPSHOT_PATH, snapshot.getAbsolutePath())
                .putExtra(ExportService.EXTRA_AUDIO_ONLY, false)
                .putExtra(ExportService.EXTRA_OUTPUT_FILE_NAME, lookName)
                .putExtra("extra_loudness_target", "OFF");
        try {
            androidx.core.content.ContextCompat.startForegroundService(app, i);
            handedOver = true;
            MAIN.postDelayed(alive, LOOK_IN_MS);
        } catch (RuntimeException e) {                     // the app went behind while the song was read
            FLog.w(TAG, "the export was not allowed to start", e);
            //noinspection ResultOfMethodCallIgnored
            snapshot.delete();
            failed(null, e.getClass().getName());
        }
    }

    private static final long LOOK_IN_MS = 20_000L;
    private int silent;

    /** An export whose process died says nothing at all: look in now and then, and say so instead of waiting for ever. */
    private final Runnable alive = new Runnable() {
        @Override public void run() {
            if (making != ShareVideo.this) return;
            silent = ExportService.isAlive(app) ? 0 : silent + 1;
            if (silent >= 2) {
                ExportService.recordDiedExportSeen(app);
                failed(null, ExportFailureCause.PROCESS_DIED_CLASS);
                return;
            }
            MAIN.postDelayed(this, LOOK_IN_MS);
        }
    };

    private float shown = -1f;

    private void progress(float p) {
        shown = Math.max(shown, Math.min(1f, p));          // (never back)
        if (bar == null || line == null) return;
        bar.setIndeterminate(shown <= 0f || shown >= 1f);
        bar.setProgress(Math.round(shown * 1000));
        line.setText(shown <= 0f ? app.getString(R.string.vl_share_getting_ready) : shown >= 1f ? app.getString(R.string.vl_share_finishing)
                : app.getString(R.string.vl_share_percent, Math.round(shown * 100)));
    }

    /** The screen the card stands on: the room that asked, or the same room opened again meanwhile. */
    @Nullable private Activity cardOn;
    @Nullable private Room cardRoom;

    private void showProgress(@NonNull Activity on, @NonNull Room r) {
        closeCard();
        cardOn = on;
        cardRoom = r;
        LinearLayout body = new LinearLayout(on);
        body.setOrientation(LinearLayout.VERTICAL);
        int pad = SheetKit.dp(on, 20);
        body.setPadding(pad, SheetKit.dp(on, 6), pad, 0);
        RenderingFilmView film = new RenderingFilmView(on);
        film.setInk(Studio.INK_DIM);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(SheetKit.dp(on, 160), ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.gravity = Gravity.CENTER_HORIZONTAL;
        body.addView(film, fp);
        bar = new ProgressBar(on, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        android.content.res.ColorStateList cyan = android.content.res.ColorStateList.valueOf(Studio.ARMED);
        bar.setProgressTintList(cyan);
        bar.setIndeterminateTintList(cyan);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, SheetKit.dp(on, 12));
        bp.topMargin = SheetKit.dp(on, 14);
        body.addView(bar, bp);
        line = new TextView(on);
        line.setTextColor(Studio.INK_FAINT);
        line.setTextSize(13);
        line.setPadding(0, SheetKit.dp(on, 8), 0, SheetKit.dp(on, 4));
        body.addView(line);
        progress(Math.max(0f, shown));
        ScrollView scroll = new ScrollView(on);
        scroll.addView(body);
        AlertDialog d = StudioDialog.builder(on).kind(DialogKind.EXPORT)
                .setTitle(R.string.vl_share_making)
                .setView(scroll)
                .setCancelable(false)
                .setPositiveButton(R.string.vl_share_hide, (x, w) -> closeCard())
                .setNegativeButton(R.string.vl_share_stop, (x, w) -> stop())
                .create();
        card = d;
        d.show();
        plain(scroll);
        SheetKit.label(d.getButton(AlertDialog.BUTTON_POSITIVE), on.getString(R.string.vl_share_hide_tip));
        SheetKit.label(d.getButton(AlertDialog.BUTTON_NEGATIVE), on.getString(R.string.vl_share_stop_tip));
        resting = true;
        r.rest(true);
    }

    private void closeCard() {
        Dialog d = card;
        card = null;
        bar = null;
        line = null;
        if (d != null && d.isShowing()) {
            try { d.dismiss(); } catch (RuntimeException ignored) { }
        }
        if (resting && cardRoom != null) {
            resting = false;
            cardRoom.rest(false);
        }
        cardOn = null;
        cardRoom = null;
    }

    private void stop() {
        stopped = true;
        closeCard();
        if (handedOver) ExportSheetParts.stop(app);        // ends in onCancelled
    }

    private void done(@Nullable String output, boolean copyToFolderFailed) {
        spend();
        end();
        Activity up = JoyToast.resumedActivity();
        // Studio's editor tells every export itself; with none of the app's screens up, Android's own notice has told it.
        if (up == null || up instanceof com.fadcam.ui.faditor.FaditorEditorActivity) return;
        if (copyToFolderFailed) JoyToast.warn(up, R.string.faditor_export_copy_failed_toast, Toast.LENGTH_LONG).show();
        else ExportNotice.showToShare(up, up.getString(R.string.vl_share_ready), JoyBanner.Kind.EXPORTED, output);
    }

    private void failed(@Nullable String message, @Nullable String errorClass) {
        spend();
        end();
        Activity up = JoyToast.resumedActivity();
        if (up == null || up instanceof com.fadcam.ui.faditor.FaditorEditorActivity) return;
        ExportFailureCause cause = ExportFailureCause.classify(errorClass, message);
        int say = cause == ExportFailureCause.STORAGE_FULL ? R.string.vl_share_full : R.string.vl_share_failed;
        StudioDialog.builder(up).kind(DialogKind.ERROR_EXPORT).setTitle(R.string.vl_share_failed_title).setMessage(say)
                .setPositiveButton(android.R.string.ok, null).show();
    }

    /** The song was moved or deleted since it was picked: trying again would never work, another song does. */
    private void songGone() {
        Room r = cardRoom;                                 // (null: put away, the room may be gone)
        Activity on = cardOn;
        end();
        if (stopped) return;
        Activity up = on != null && !on.isFinishing() && !on.isDestroyed() ? on : JoyToast.resumedActivity();
        if (up == null) return;
        AlertDialog.Builder b = StudioDialog.builder(up).kind(DialogKind.ERROR_EXPORT).setTitle(R.string.vl_share_failed_title)
                .setMessage(up.getString(R.string.vl_share_song_gone, song.label));
        if (up == on && r != null) b.setPositiveButton(R.string.vl_share_pick_song, (d, w) -> r.pickSong()).setNegativeButton(android.R.string.cancel, null);
        else b.setPositiveButton(android.R.string.ok, null);
        b.show();
    }

    /** Told here: Studio does not tell it again when it next opens. */
    private void spend() {
        try {
            long t = app.getSharedPreferences("faditor_export", Context.MODE_PRIVATE).getLong("last_export_time", 0L);
            if (handedOver && t > 0) ExportService.markTerminalResultConsumed(app, t);
        } catch (RuntimeException ignored) { }
    }

    private void end() {
        MAIN.removeCallbacks(alive);
        if (ears != null) {
            try { app.unregisterReceiver(ears); } catch (IllegalArgumentException ignored) { }
            ears = null;
        }
        closeCard();
        final File copy = songCopy;
        if (copy != null) new Thread(() -> {               // the copy, and the export's own reading of it, go again
            com.fadcam.ui.faditor.waveform.PcmSidecar.forget(app, Uri.fromFile(copy));
            //noinspection ResultOfMethodCallIgnored
            copy.delete();
        }, "share-video-tidy").start();
        if (making == this) making = null;
    }
}
