package com.fadcam.ui.faditor.util;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;

/**
 * A GIF that still is a clip itself, from before {@link GifFilm}, moves once its project is open, as it does in the finished film
 * (STU-gifopen). Its film is made in the background into the project, once, and put in when nothing is going on. Everything set on
 * the clip stays, or the clip stays as it is; nothing is told, nothing can be undone, and a project only looked at keeps its file.
 * The person comes first: it is given up as soon as they play or change something, and tried again at the next opening.
 * A film like that which is gone is made again; until then, and when that cannot be, the clip shows its GIF.
 */
public final class GifOpened {
    private static final String TAG = "GifOpened";
    /** Made unasked, so the phone keeps this much after it: a full phone saves nothing. */
    private static final long LEFT_BYTES = 200L * 1024 * 1024;
    private static final long STILL_MS = 3_600_000;
    /** What a clip a person did nothing to may differ in from another one. */
    private static final String[] ITS_OWN = {"id", "sourceUri", "displayName", "name", "inPointMs", "outPointMs", "sourceDurationMs", "audioMuted"};
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** The editor it is open in; on main. */
    public interface Editor {
        /** What is open now; null once the editor is gone. */
        @Nullable FaditorProject project();
        /** Another one after every step, Undo and Redo. */
        int version();
        @Nullable int[] filmSize();
        /** The opening is not through, or a finger is down: the work stands still meanwhile. */
        boolean waits();
        /** The person plays or exports the film. */
        boolean plays();
        /** One of these, or the editor is not to be seen: nothing is put in now. */
        boolean busy();
        /** Runs {@code change} and shows the film and the strip anew. */
        void show(@NonNull Runnable change);
    }

    private GifOpened() { }

    /**
     * On main, before the player gets the project.
     *
     * @param read the project was just read from its file, and not brought back by Undo
     */
    public static void turn(@NonNull Context context, @NonNull ProjectStorage storage, @NonNull FaditorProject p, boolean read, @NonNull Editor editor) {
        Context c = context.getApplicationContext();
        Timeline t = p.getTimeline();
        List<Clip> lost = lost(t), may = new ArrayList<>(lost);
        for (Clip clip : t.getClips()) if (clip.isImageClip()) may.add(clip);
        if (may.isEmpty()) return;
        String file = read && !lost.isEmpty() ? storage.says(p) : null;
        for (Clip clip : lost) {
            Uri gif = clip.getGif();
            clip.setGif(null);
            clip.setSourceUri(gif);
            clip.setImageClip(true);
            clip.setSourceDurationMs(Math.max(STILL_MS, clip.getSourceDurationMs()));
        }
        String opened = file == null ? null : storage.says(p);
        // Posted: an Undo counts as a step only once it is through, and a project being opened gets its steps later too.
        MAIN.post(() -> {
            if (editor.project() != p) return;
            int version = editor.version();
            File dir = new File(storage.projectDir(p.getId()), "assets");
            Turn turn = new Turn(() -> editor.project() != p || editor.version() != version || editor.plays(), editor::waits);
            turn.look();
            new Thread(() -> {
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                try {
                    if (!turn.goOn()) return;
                    List<Clip> gifs = new ArrayList<>();
                    for (Clip clip : may) if (GifFilm.isGif(c, clip.getSourceUri())) gifs.add(clip);
                    if (gifs.isEmpty()) return;
                    FutureTask<int[]> size = new FutureTask<>(() -> editor.project() == p ? editor.filmSize() : null);   // reads a film: only when there is a GIF
                    MAIN.post(size);
                    int[] film = size.get();
                    if (room(dir) < 2 * GifTrack.bytes(dir, gifs, film) + LEFT_BYTES) return;
                    Map<Uri, GifFilm.Made> made = GifTrack.make(c, gifs, dir, film, done -> turn.goOn() && room(dir) > LEFT_BYTES / 2);
                    for (GifFilm.Made m : made.values()) if (m != null && m.stoodStill) m.file.delete();
                    MAIN.post(() -> put(c, storage, p, gifs, new HashSet<>(lost), made, version, file, opened, read, editor));
                } catch (CancellationException stopped) {
                    FLog.i(TAG, turn.stop ? "The film of a GIF is given up for the person" : "No room for the film of a GIF: it stands still");
                } catch (ExecutionException | InterruptedException | RuntimeException | OutOfMemoryError e) {
                    FLog.w(TAG, "An older GIF stands still", e);
                } finally {
                    turn.stop = true;
                }
            }, "older-gifs").start();
        });
    }

    /** Whether the work may go on; asked on main, told to the thread that works. */
    private static final class Turn {
        private final BooleanSupplier ends, waits;
        volatile boolean stop;
        private volatile boolean wait = true;

        Turn(BooleanSupplier ends, BooleanSupplier waits) {
            this.ends = ends;
            this.waits = waits;
        }

        void look() {
            if (stop) return;
            wait = waits.getAsBoolean();
            if (ends.getAsBoolean()) stop = true;
            else MAIN.postDelayed(this::look, 100);
        }

        boolean goOn() {
            while (wait && !stop) SystemClock.sleep(50);
            return !stop;
        }
    }

    /** Clips whose film was made of a GIF and is gone, while the GIF is there. */
    private static List<Clip> lost(Timeline t) {
        List<Clip> all = new ArrayList<>(t.getClips()), lost = new ArrayList<>();
        all.addAll(t.getOverlayClips());
        for (Clip clip : all) if (clip.getGif() != null && gone(clip.getSourceUri()) && !gone(clip.getGif())) lost.add(clip);
        return lost;
    }

    private static boolean gone(Uri uri) { return "file".equals(uri.getScheme()) && uri.getPath() != null && !new File(uri.getPath()).canRead(); }

    private static long room(File dir) {
        File at = dir;
        while (at != null && !at.exists()) at = at.getParentFile();
        return at == null ? 0 : at.getUsableSpace();
    }

    private static void put(Context c, ProjectStorage storage, FaditorProject p, List<Clip> gifs, Set<Clip> lost, Map<Uri, GifFilm.Made> made,
                            int version, @Nullable String file, @Nullable String opened, boolean read, Editor editor) {
        // After a step of the person's own it waits for the next opening: the films are found again then.
        if (editor.project() != p || editor.version() != version) return;
        if (editor.busy()) {
            MAIN.postDelayed(() -> put(c, storage, p, gifs, lost, made, version, file, opened, read, editor), 700);
            return;
        }
        List<Clip> there = new ArrayList<>(p.getTimeline().getClips()), now = new ArrayList<>();
        there.addAll(p.getTimeline().getOverlayClips());
        for (Clip clip : gifs) {
            GifFilm.Made m = made.get(clip.getSourceUri());
            if (m != null && m.moves() && clip.isImageClip() && there.contains(clip) && (lost.contains(clip) || keepsAll(storage, clip, m))) now.add(clip);
        }
        if (now.isEmpty()) return;
        String says = read ? storage.says(p) : null;
        editor.show(() -> { for (Clip clip : now) GifTrack.put(c, clip, made.get(clip.getSourceUri())); });
        if (says == null) return;
        if (opened == null) storage.sameBut(p, says);
        else if (opened.equals(says)) storage.sameBut(p, file);
    }

    /** A film as long as the clip takes its place moment for moment. A shorter one goes round or stands at its end, and what was set by time may not fit that. */
    private static boolean keepsAll(ProjectStorage storage, Clip clip, GifFilm.Made m) {
        if (clip.getLoopMode() == Clip.LOOP_MODE_PING_PONG) return false;   // no film is made backwards for it
        if (m.ms >= clip.getOutPointMs()) return true;
        Clip plain = new Clip(clip.getSourceUri(), STILL_MS);
        plain.setImageClip(true);
        return of(storage, clip.relinked(clip.getSourceUri())).equals(of(storage, plain));
    }

    private static JsonObject of(ProjectStorage storage, Clip clip) {
        FaditorProject p = StudioLayerOrder.roomFilm("plain");   // saved nowhere: only to see the clip as it is written
        p.getTimeline().addClip(clip);
        JsonObject o = JsonParser.parseString(storage.toJson(p)).getAsJsonObject().getAsJsonObject("timeline").getAsJsonArray("clips").get(0).getAsJsonObject();
        for (String k : ITS_OWN) o.remove(k);
        return o;
    }
}