package com.fadcam.ui.faditor.util;

import android.content.Context;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.R;
import com.fadcam.ui.faditor.gif.HalfFilms;
import com.fadcam.ui.faditor.gif.KeptFilms;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.Timeline;

import java.io.File;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GIFs that are clips as they are (STU-giftrack): in a project from before {@link GifFilm}, or put there by something that does not
 * know of it. Neither the player nor the exporter reads a GIF, and one of them stopped the whole film. Here such a clip gets its
 * film, or its first picture, or at the worst a plain black one, and keeps its place and its length.
 */
public final class GifTrack {
    /** A GIF is not filmed longer than this for a long clip; from there its film goes round. */
    private static final long LONGEST_MS = 60_000;
    private static final long KEPT_MS = 7 * 24 * 3600_000L;

    /** The first pictures the player shows; an empty one stands for a GIF nothing can be read of. */
    private static final Map<String, Uri> STILLS = new ConcurrentHashMap<>();

    private GifTrack() { }

    /** The clips that are a GIF themselves, on the film's track and above it. */
    @NonNull
    public static List<Clip> on(@NonNull Context c, @NonNull Timeline t) {
        List<Clip> all = new ArrayList<>(), gifs = new ArrayList<>();
        for (int i = 0; i < t.getClipCount(); i++) all.add(t.getClip(i));
        all.addAll(t.getOverlayClips());
        for (Clip clip : all) if (clip.isImageClip() && clip.getSourceUri() != null && GifFilm.isGif(c, clip.getSourceUri())) gifs.add(clip);
        return gifs;
    }

    /**
     * One film or still for every GIF among {@code clips}, long enough for all its pieces. They are kept under the same name for the
     * same GIF, so the next time nothing is made.
     *
     * @return by the GIF; null for one nothing can be read of, or when there is no room
     * @throws java.util.concurrent.CancellationException when {@code watch} said stop
     */
    @NonNull
    @WorkerThread
    public static Map<Uri, GifFilm.Made> make(@NonNull Context c, @NonNull List<Clip> clips, @NonNull File dir, @Nullable int[] film,
                                              @Nullable GifFilm.Watch watch) {
        Map<Uri, Long> lasts = lasts(clips);
        Map<Uri, GifFilm.Made> made = new HashMap<>();
        for (Map.Entry<Uri, Long> e : lasts.entrySet()) {
            int before = made.size();
            made.put(e.getKey(), one(c, e.getKey(), dir, e.getValue(), film,
                    watch == null ? null : done -> watch.goOn((before + done) / lasts.size())));
        }
        return made;
    }

    @Nullable
    private static GifFilm.Made one(Context c, Uri gif, File dir, long lasts, @Nullable int[] film, @Nullable GifFilm.Watch watch) {
        String key = filmKey(gif, lasts, film);
        File had = KeptFilms.find(dir, key, GifTrack::reads);
        if (had != null) return new GifFilm.Made(had, KeptFilms.ms(had, key), false);
        GifFilm.Made m = GifFilm.of(c, gif, dir, lasts, film, watch);
        if (m == null) return null;
        File kept = new File(dir, key + (m.moves() ? m.ms + ".mp4" : m.stoodStill ? "still.png" : "single.png"));
        return m.file.renameTo(kept) ? new GifFilm.Made(kept, m.ms, m.stoodStill) : m;
    }

    /** Whether a kept film or picture can be opened. */
    private static boolean reads(File f) {
        if (f.getName().endsWith(".png")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            return o.outWidth > 0;
        }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(f.getPath());
            return r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != null;
        } catch (RuntimeException broken) {
            return false;
        } finally {
            try { r.release(); } catch (Exception ignored) { }
        }
    }

    private static String filmKey(Uri gif, long lasts, @Nullable int[] film) { return key(gif, lasts + Arrays.toString(film)); }

    private static String key(Uri gif, String as) {
        File f = gif.getPath() != null && "file".equals(gif.getScheme()) ? new File(gif.getPath()) : null;
        String of = gif + "|" + (f == null ? "" : f.length() + "|" + f.lastModified()) + "|" + as;
        try {
            byte[] sum = MessageDigest.getInstance("SHA-1").digest(of.getBytes(StandardCharsets.UTF_8));
            return "gif-" + String.format("%040x", new BigInteger(1, sum)) + "-";
        } catch (NoSuchAlgorithmException never) {
            throw new IllegalStateException(never);
        }
    }

    /** {@code clip} plays what was made of its GIF from now on, in the same place and for the same time. */
    public static void put(@NonNull Context c, @NonNull Clip clip, @Nullable GifFilm.Made made) {
        if (made == null || !made.moves()) {
            clip.setSourceUri(made == null ? nothing(c) : Uri.fromFile(made.file));
            return;
        }
        Uri gif = clip.getSourceUri();
        long shown = clip.getVisualDurationMs(), in = clip.getInPointMs(), out = clip.getOutPointMs(), film = made.ms;
        boolean goesOn = film >= Math.min(LONGEST_MS, out);
        if (in >= film) {
            long to = goesOn ? in % film : film - 1;
            out -= in - to;
            in = to;
        }
        clip.setSourceUri(Uri.fromFile(made.file));
        clip.setImageClip(false);
        clip.setAudioMuted(true);
        clip.setSourceDurationMs(film);
        clip.setInPointMs(0);
        clip.setOutPointMs(Math.min(out, film));
        clip.setInPointMs(in);
        long more = shown - clip.getVisualDurationMs();
        if (more > 0) {
            if (!clip.hasLoopExtension() || clip.getLoopMode() == Clip.LOOP_MODE_PING_PONG) {
                clip.setLoopMode(goesOn ? Clip.LOOP_MODE_NORMAL : Clip.LOOP_MODE_STILL);
            }
            clip.setLoopAfterMs(clip.getLoopAfterMs() + more);
        } else if (clip.getLoopMode() == Clip.LOOP_MODE_PING_PONG) {
            clip.setLoopMode(Clip.LOOP_MODE_NORMAL);   // no film was made backwards for it
        }
        clip.setGif(gif);
    }

    /**
     * Before an export: every GIF of a project that is only to be exported, and not saved, is made ready.
     *
     * @return the names of those that should move and do not: true for one nothing can be read of, which is black
     */
    @NonNull
    @WorkerThread
    public static Map<String, Boolean> forExport(@NonNull Context c, @NonNull Timeline t, @Nullable int[] film, @Nullable GifFilm.Watch watch) {
        List<Clip> gifs = on(c, t);
        Map<String, Boolean> still = new LinkedHashMap<>();
        if (gifs.isEmpty()) return still;
        Map<Uri, GifFilm.Made> made = make(c, gifs, shelf(c), film, watch);
        for (Clip clip : gifs) {
            GifFilm.Made m = made.get(clip.getSourceUri());
            String name = clip.getDisplayName() != null ? clip.getDisplayName() : clip.getSourceUri().getLastPathSegment();
            if (m == null || m.stoodStill) still.merge(name, m == null, Boolean::logicalOr);
            put(c, clip, m);
        }
        return still;
    }

    /** The room the films of these GIFs may still take while an export makes them; one made before takes none (STU-gifroom). */
    public static long bytes(@NonNull Context c, @NonNull List<Clip> gifs, @Nullable int[] film) { return bytes(shelf(c), gifs, film); }

    /** The same for films kept in {@code dir}. */
    static long bytes(@NonNull File dir, @NonNull List<Clip> gifs, @Nullable int[] film) {
        Map<String, Long> byKey = new HashMap<>();
        lasts(gifs).forEach((gif, ms) -> byKey.put(filmKey(gif, ms, film), ms));
        return KeptFilms.room(dir, byKey, GifFilm.bitsPerSecond(film == null ? 1920 : film[0], film == null ? 1080 : film[1], 30), GifTrack::reads);
    }

    /** How long the film of each GIF is, enough for all its pieces. */
    private static Map<Uri, Long> lasts(List<Clip> clips) {
        Map<Uri, Long> lasts = new HashMap<>();
        for (Clip clip : clips) lasts.merge(clip.getSourceUri(), Math.min(LONGEST_MS, clip.getOutPointMs()), Math::max);
        return lasts;
    }

    /** What the player shows for a clip's picture: the picture, or of a GIF its first one. Reads a GIF once. */
    @NonNull
    public static Uri still(@NonNull Context c, @NonNull Uri picture) {
        if (!GifFilm.isGif(c, picture)) return picture;
        return STILLS.computeIfAbsent(picture.toString(), k -> {
            File dir = shelf(c), kept = new File(dir, key(picture, "first") + "first.png");
            if (kept.length() > 0) return Uri.fromFile(kept);
            GifFilm.Made m = GifFilm.firstOf(c, picture, dir);
            if (m == null) return nothing(c);
            return Uri.fromFile(m.file.renameTo(kept) ? kept : m.file);
        });
    }

    private static Uri nothing(Context c) { return Uri.parse("android.resource://" + c.getPackageName() + "/" + R.drawable.studio_gap); }

    /** Where they wait between exports; what was not used for a week goes. */
    private static File shelf(Context c) {
        File dir = new File(c.getCacheDir(), "gif_films");
        dir.mkdirs();
        long old = System.currentTimeMillis() - KEPT_MS;
        HalfFilms.sweep(dir, System.currentTimeMillis() - 24 * 3600_000L);
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) if (f.lastModified() < old) f.delete();
        return dir;
    }
}