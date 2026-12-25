package com.fadcam.ui.faditor.roomsend;

import android.app.Activity;
import androidx.appcompat.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.ui.faditor.FaditorEditorActivity;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.project.ProjectStorage;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import cc.joycreator.handoff.HandoffHost;
import com.fadcam.ui.dialogkit.DialogKind;

/**
 * FX1-c (owner's picks 12-10): VisLab's and TextLab's Send to Studio. Joybot is already out and asks which project (C2 /
 * C4 "ask"); he then carries the work in his move (a beat ball made of the look's light from VisLab, a banner of the
 * title's letters from TextLab), and Studio opens with it landed ({@link RoomLanding}): a look as a visualiser on that
 * project's music, a title at the project's last playhead on its own lane on top. The work is saved before the show
 * ends; with the show off (Settings) or on an old phone the same question is asked plainly.
 *
 * <p>A look needs sound to move with: a project with none (and a new project) gets the song VisLab was playing, copied in.</p>
 */
@MainThread
public final class RoomSend {
    private RoomSend() { }

    /** What a VisLab look moves with when the project has no sound: the room's song (null uri = the demo song asset). */
    public static final class Song {
        @Nullable public final Uri uri;
        @NonNull public final String asset, label;

        public Song(@Nullable Uri uri, @NonNull String asset, @NonNull String label) {
            this.uri = uri;
            this.asset = asset;
            this.label = label;
        }
    }

    /** The work being sent: lands it in a loaded project and returns the new item's id. */
    public interface Land {
        @NonNull String into(@NonNull Context app, @NonNull ProjectStorage storage, @NonNull FaditorProject p) throws Exception;
    }

    // VisLab's gradient (Ui.VIZ_A / VIZ_B) and TextLab's (RoomColours), for the leaving half of the show.
    private static final int VIS_A = 0xFFFAA03D, VIS_B = 0xFFFC6818, TEXT_A = 0xFF38A3FF, TEXT_B = 0xFF3B4BFF;

    /** VisLab: the look {@code lookId} as a visualiser on the chosen project's music. */
    public static void vislab(@NonNull Activity a, @NonNull View joybot, @NonNull String lookId, @NonNull String lookName,
                              @NonNull Song song) {
        send(a, joybot, HandoffHost.MOVE_BALL, VIS_A, VIS_B, null, lookName, look(lookId, brand(a), song));   // (the brand as it is now)
    }

    /** MusicScape's brand colours when they are on, as a visualizer keeps them; else null. */
    @Nullable
    public static String brand(@NonNull Context c) {
        String[] five = com.fadcam.vislab.room.VisLabSession.get(c).brand();
        return five == null ? null : String.join(",", five);
    }

    /** TextLab: a title saying {@code words} in {@code look}, at the chosen project's last playhead. */
    public static void textlab(@NonNull Activity a, @NonNull View joybot, @NonNull cc.joycreator.textlab.TitleLook look,
                               @NonNull String words) {
        String w = words(look, words);
        send(a, joybot, HandoffHost.MOVE_BANNER, TEXT_A, TEXT_B, w, projectName(w), title(look, w));
    }

    /** The letter size {@code words} land at in {@code p}: small enough to be read whole. Off the main thread it can be measured. */
    public static float titleSize(@NonNull Context app, @NonNull FaditorProject p, @NonNull cc.joycreator.textlab.TitleLook look, @NonNull String words) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return RoomLanding.TITLE_SIZE;
        return RoomLanding.titleSize(cc.joycreator.textlab.StudioTextLab.get(app).wordsEm(look, words),
                com.fadcam.ui.faditor.links.StudioLinks.frameAspect(app, p));
    }

    /** The room whose send is being asked about or carried out: a second tap meanwhile asks nothing more (two cards stood on each other). */
    @NonNull private static java.lang.ref.WeakReference<Activity> busy = new java.lang.ref.WeakReference<>(null);

    private static void free(@NonNull Activity a) {
        if (busy.get() == a) busy.clear();
    }

    private static void send(@NonNull Activity a, @NonNull View joybot, int move, int c1, int c2, @Nullable String word,
                             @NonNull String newName, @NonNull Land land) {
        if (busy.get() == a) return;
        busy = new java.lang.ref.WeakReference<>(a);
        final Context app = a.getApplicationContext();
        new Thread(() -> {
            List<ProjectStorage.ProjectSummary> found;
            try { found = new ProjectStorage(app).listProjects(); } catch (Exception e) { found = null; }
            final List<ProjectStorage.ProjectSummary> list = found;
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed()) return;
                HandoffHost.openRoom(a, joybot, move, c1, c2, word, host -> ask(a, host, list, newName, land));
            });
        }, "room-send-list").start();
    }

    private static void ask(@NonNull Activity a, @Nullable HandoffHost host, @Nullable List<ProjectStorage.ProjectSummary> list,
                            @NonNull String newName, @NonNull Land land) {
        if (a.isFinishing() || a.isDestroyed()) { if (host != null) host.fail(); return; }
        int n = list == null ? 0 : list.size();
        String[] labels = new String[n + 1];
        labels[0] = a.getString(R.string.room_send_new_project);
        for (int i = 0; i < n; i++) labels[i + 1] = list.get(i).name.isEmpty() ? a.getString(R.string.room_send_untitled) : list.get(i).name;
        // With the show, its own Joybot asks: the kit's list without its corner Joybot (PICK seated a second Joybot on
        // the card's last row, emulator 12-11). Without the show, PICK's Joybot asks.
        final boolean[] chosen = {false};
        AlertDialog d = com.fadcam.ui.faditor.StudioDialog.builder(a).kind(host != null ? DialogKind.SETTING_LIST : DialogKind.PICK)
                .setTitle(host != null ? R.string.room_send_ask_joybot : R.string.room_send_ask_plain)
                .setItems(labels, (dlg, which) -> {
                    if (chosen[0]) return;
                    chosen[0] = true;
                    final String target = which == 0 ? null : list.get(which - 1).id;
                    if (host != null) host.go();
                    new Thread(() -> deliver(a, host, target, newName, land), "room-send").start();
                })
                .setOnCancelListener(dlg -> { if (host != null) host.cancel(() -> { }); })
                .setOnDismissListener(dlg -> { if (!chosen[0]) free(a); })
                .create();
        if (host != null) host.present(d); else d.show();
    }

    /** What was sent where, and how the project was before (null: it was made for this). */
    public static final class Sent {
        @NonNull public final String project, name, item;
        @Nullable public final FaditorProject before;

        Sent(@NonNull FaditorProject p, @NonNull String item, @Nullable FaditorProject before) {
            project = p.getId();
            name = p.getName();
            this.item = item;
            this.before = before;
        }
    }

    /** Lands the work in the project {@code target} (null: a new one called {@code newName}), saved. A project made here goes again when it fails. */
    @androidx.annotation.WorkerThread
    @NonNull
    public static Sent land(@NonNull Context app, @Nullable String target, @NonNull String newName, @NonNull Land land) throws Exception {
        ProjectStorage storage = new ProjectStorage(app);
        String made = null;
        try {
            FaditorProject before = target == null ? null : storage.load(target), p = target == null ? null : storage.load(target);
            if (target != null && p == null) throw new IllegalStateException("project gone");
            if (p == null) {
                p = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.newProject(app, storage.uniqueName(newName));
                made = p.getId();
                if (!storage.save(p)) throw new IllegalStateException("project not saved");
            }
            String item = land.into(app, storage, p);
            if (!storage.save(p)) throw new IllegalStateException("project not saved");
            return new Sent(p, item, before);
        } catch (Exception e) {
            if (made != null) storage.delete(made);
            throw e;
        }
    }

    /** MusicScape's look as a visualiser on the project's sound; a project with none gets {@code song}. */
    @NonNull
    public static Land look(@NonNull String lookId, @Nullable String brand, @NonNull Song song) {
        return (app, storage, p) -> {
            if (!RoomLanding.hasSound(p)) addSong(app, storage, p, song);
            RoomLanding.Sound s = RoomLanding.soundAt(p.getTimeline(), 0L);
            if (s == null) throw new IllegalStateException("no sound");
            com.fadcam.ui.faditor.model.WaveformOverlayInstance wo = RoomLanding.addLook(p, lookId, s, null);
            wo.setVisBrand(brand);
            return wo.getId();
        };
    }

    /** TitleScreen's words in this look, at the project's last playhead. */
    @NonNull
    public static Land title(@NonNull cc.joycreator.textlab.TitleLook look, @NonNull String words) {
        return (app, storage, p) -> {
            long at = LastPlayhead.get(app, p.getId());
            return RoomLanding.addTitle(p, look, words, at, RoomLanding.titleMs(p.getTimeline(), look, words, at), titleSize(app, p, look, words)).getId();
        };
    }

    /** What a sent title says: the words typed, else the look's name. */
    @NonNull
    public static String words(@NonNull cc.joycreator.textlab.TitleLook look, @NonNull String typed) {
        return typed.trim().isEmpty() ? look.name : typed.trim();
    }

    /** A new project's name for a title sent into it. */
    @NonNull
    public static String projectName(@NonNull String words) {
        return com.fadcam.joyfolder.ReadableNames.shortened(words.replace('\n', ' '), 60, 200);
    }

    private static void deliver(@NonNull Activity a, @Nullable HandoffHost host, @Nullable String target, @NonNull String newName,
                                @NonNull Land land) {
        Context app = a.getApplicationContext();
        try {
            Sent sent = land(app, target, newName, land);
            final String id = sent.project, item = sent.item;
            a.runOnUiThread(() -> {
                free(a);
                Intent room = new Intent(a, FaditorEditorActivity.class).putExtra(FaditorEditorActivity.EXTRA_PROJECT_ID, id);
                if (host != null) { host.into(room, item); host.start(room); }
                else a.startActivity(room);
            });
        } catch (Exception e) {
            android.util.Log.w("RoomSend", "not sent", e);
            a.runOnUiThread(() -> {
                free(a);
                if (host != null) host.fail();
                com.fadcam.ui.dialogkit.JoyToast.error(a, a.getString(R.string.room_send_failed), Toast.LENGTH_LONG).show();
            });
        }
    }

    /** The room's song, copied into the project's own assets as Studio's own imports are, as the project's music. */
    private static void addSong(@NonNull Context app, @NonNull ProjectStorage storage, @NonNull FaditorProject p, @NonNull Song song)
            throws Exception {
        File assets = new File(storage.projectDir(p.getId()), "assets");
        if (!assets.exists() && !assets.mkdirs()) throw new IllegalStateException("no assets folder");
        p.getTimeline().addAudioClip(songClip(app, assets, song));
    }

    /** The song copied into {@code dir} (notes are played into a recording), as an audio clip. Off the main thread. */
    @NonNull
    public static AudioClip songClip(@NonNull Context app, @NonNull File assets, @NonNull Song song) throws Exception {
        String stem = "vislab_song_" + System.currentTimeMillis();
        boolean midi = song.uri != null && com.fadcam.vislab.audio.MidiSource.isMidi(app, song.uri);
        boolean mod = !midi && song.uri != null && com.fadcam.vislab.audio.ModSource.isMod(app, song.uri);
        File dest = new File(assets, stem + (midi || mod ? ".wav" : ".m4a"));
        try {
            long ms = bringSong(app, song, midi, mod, dest);
            AudioClip music = new AudioClip(Uri.fromFile(dest), ms);
            music.setLabel(song.label);
            return music;
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            dest.delete();                                   // (an hour of music that did not fit is not left in the project)
            throw e;
        }
    }

    /** The song written to {@code dest}; how long it is, in ms. Notes (MIDI, tracker) are played into a recording. */
    private static long bringSong(@NonNull Context app, @NonNull Song song, boolean midi, boolean mod, @NonNull File dest) throws Exception {
        if (midi) com.fadcam.vislab.audio.MidiSource.toWav(app, song.uri, dest);
        else if (mod) com.fadcam.vislab.audio.ModSource.toWav(app, song.uri, dest);
        else try (InputStream in = song.uri != null ? app.getContentResolver().openInputStream(song.uri) : app.getAssets().open(song.asset);
             OutputStream out = new FileOutputStream(dest)) {
            if (in == null) throw new IllegalStateException("song unreadable");
            byte[] buf = new byte[64 * 1024];
            int k;
            while ((k = in.read(buf)) > 0) out.write(buf, 0, k);
        }
        long ms;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(dest.getPath());
            String v = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            ms = v == null ? 0L : Long.parseLong(v);
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
        if (ms <= 0) throw new IllegalStateException("song unreadable");
        return ms;
    }
}
