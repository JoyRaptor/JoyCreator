package com.fadcam.ui.faditor.util;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.net.Uri;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.annotation.UiThread;
import androidx.annotation.WorkerThread;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.compositor.OverlayVideoPreviewView;
import com.fadcam.ui.faditor.compositor.lane.LanePlan;
import com.fadcam.ui.faditor.compositor.lane.LaneRoute;
import com.fadcam.ui.faditor.gif.GifData;
import com.fadcam.ui.faditor.gif.GifDecoder;
import com.fadcam.ui.faditor.gif.GifSheet;
import com.fadcam.ui.faditor.keyframe.Keyframe;
import com.fadcam.ui.faditor.keyframe.KeyframeSet;
import com.fadcam.ui.faditor.keyframe.KeyframeTrack;
import com.fadcam.ui.faditor.layers.TimedItem;
import com.fadcam.ui.faditor.layers.Track;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.PipPlacement;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.ui.faditor.model.Transition;
import com.fadcam.ui.faditor.project.ProjectStorage;
import com.fadcam.ui.faditor.sprite.FrameTrack;
import com.fadcam.ui.faditor.sprite.SequenceTiming;
import com.fadcam.ui.faditor.sprite.SheetPng;
import com.fadcam.ui.faditor.sprite.SpriteOverlayItem;
import com.fadcam.ui.faditor.sprite.SpriteSheet;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import cc.joycreator.lanes.OnTop;

/**
 * A moving GIF lifted from the film's track to a layer (STU-giflift). On the track it is a film with its background filled in; on a layer
 * it becomes a sprite of the GIF itself, and what lies under it shows through. {@link #first} makes the sprite's pictures ready behind the
 * card with Cancel, before anything is moved; {@link #onLayer} puts the sprite where the lifted clip came to lie. A GIF that comes in as a
 * new layer becomes such a sprite too, whether it is see-through or not ({@link #add}, STU-gifpaste).
 *
 * <p>A clip that has anything a sprite is not KNOWN to carry stays the film it is, with a note: {@link #carried} reads it as it would be
 * saved, so whatever clips learn later is unknown here by itself.</p>
 */
@UiThread
public final class GifLift {
    private static final String TAG = "GifLift";
    private static final int MOST_BYTES = 64 * 1024 * 1024;

    /** Carried along, or nothing to a film without sound. All else must be as it is on a new clip. */
    private static final Set<String> CARRIED = new HashSet<>(Arrays.asList("id", "sourceUri", "gif", "inPointMs", "outPointMs", "sourceDurationMs",
            "speedMultiplier", "overlayTransform", "name", "displayName", "objHidden", "objLocked",
            "audioMuted", "volumeLevel", "overlayAudioEnabled", "pitchCompensation"));
    /** Of captions that are not shown. */
    private static final Set<String> CAPTIONS = new HashSet<>(Arrays.asList("captionStyleId", "captionCenterX", "captionCenterY", "captionSizeFraction"));
    private static final Set<String> MOVES = new HashSet<>(Arrays.asList(KeyframeSet.X, KeyframeSet.Y, KeyframeSet.SCALE, KeyframeSet.ROTATION, KeyframeSet.OPACITY));

    /** What came of a GIF: its sheet, or none and perhaps a word to the person. */
    public static final class Ready {
        /** The one to be lifted; null for a GIF that comes in as a new layer. */
        @Nullable final Clip clip;
        final Uri gif;
        final float speed;
        final String name;
        @Nullable File file;
        @Nullable SpriteSheet sheet;
        int width, height;
        @StringRes int note;

        Ready(Clip clip) {
            this.clip = clip;
            gif = clip.getGif();
            speed = clip.getSpeedMultiplier();
            name = clip.getName() != null ? clip.getName() : clip.getDisplayName() != null ? clip.getDisplayName() : "GIF";
        }

        Ready(Uri gif) {
            clip = null;
            this.gif = gif;
            speed = 1f;
            name = "GIF";
        }

        /** Its pictures; null when it does not move, or cannot here. */
        @Nullable public SpriteSheet sheet() { return sheet; }

        /** What to tell the person when there are none; 0 for nothing. */
        @StringRes public int note() { return note; }

        /** {@code s}, new and of this sheet, plays the GIF from its start, as large as a new picture: all of it, as large as the film allows. */
        public void onto(@NonNull SpriteOverlayItem s, @NonNull float[] film) {
            s.setCellAspect(width / (float) height);
            s.getFrameTrack().put(FrameTrack.Key.ofPreset(0, sheet.getPresets().get(0).id));
            s.setCenter(0.5f, 0.5f);
            s.setSizeFraction(PipPlacement.fitSize(film[0], film[1], width, height, 1f)[1] / film[1]);
        }
    }

    private final Activity a;
    private final Executor work;
    private final ProjectStorage storage;
    @Nullable private Ready ready;

    public GifLift(@NonNull Activity a, @NonNull Executor work, @NonNull ProjectStorage storage) {
        this.a = a;
        this.work = work;
        this.storage = storage;
    }

    /**
     * Whether the clip at {@code index} is a GIF that has to be made ready first. Then {@code again} runs once it is, if the clip still lies
     * there unchanged; after Cancel it does not, and nothing is left.
     *
     * @param open the project that is open at the time it is asked
     */
    public boolean first(@NonNull Supplier<FaditorProject> open, int index, @NonNull Runnable again) {
        FaditorProject p = open.get();
        if (p == null || index < 0 || index >= p.getTimeline().getClipCount() || p.getTimeline().getClipCount() < 2) return false;
        Clip clip = p.getTimeline().getClip(index);
        if (clip.getGif() == null) return false;
        if (ready != null && ready.clip == clip) return false;
        drop(ready);
        ready = null;
        JsonElement was = JsonParser.parseString(storage.toCompactJson(p));
        boolean carried = carried(p, index, was);
        File dir = new File(storage.projectDir(p.getId()), "assets");
        Ready r = new Ready(clip);
        make(r, carried, dir, () -> open.get() == p && index < p.getTimeline().getClipCount() && p.getTimeline().getClip(index) == clip
                && same(was, JsonParser.parseString(storage.toCompactJson(p)), clip.getId()), () -> {
            ready = r;
            again.run();
        });
        return true;
    }

    /**
     * Whether {@code picture}, a new layer to be, is a GIF. Then {@code then} gets what was made of it: its pictures, or none when it is to be
     * added as the still picture it was until now. After Cancel nothing is added.
     */
    public boolean add(@NonNull Supplier<FaditorProject> open, @NonNull Uri picture, @NonNull Consumer<Ready> then) {
        FaditorProject p = open.get();
        if (p == null || !GifFilm.isGif(a, picture)) return false;
        Ready r = new Ready(picture);
        make(r, true, new File(storage.projectDir(p.getId()), "assets"), () -> open.get() == p, () -> then.accept(r));
        return true;
    }

    /** Behind the card with Cancel; then {@code then}, if {@code still} says that nothing came between, else nothing is left of it. */
    private void make(Ready r, boolean carried, File dir, BooleanSupplier still, Runnable then) {
        boolean[] stop = {false};
        LinearProgressIndicator bar = new LinearProgressIndicator(a);
        Dialog card = GifWait.card(a, bar, stop);
        work.execute(() -> {
            int[] shown = {-1};
            try {
                make(r, carried, dir, done -> {
                    int to = Math.round(1000 * done);
                    if (to >= shown[0] + 10) {
                        shown[0] = to;
                        a.runOnUiThread(() -> bar.setProgressCompat(to, false));
                    }
                    return !GifWait.stopped(stop);
                });
            } catch (CancellationException e) {
                synchronized (stop) { stop[0] = true; }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                FLog.w(TAG, "No sheet could be made of a GIF: " + r.gif, e);
                r.sheet = null;
                r.note = r.clip == null ? R.string.gif_film_stands : e instanceof OutOfMemoryError ? R.string.gif_lift_too_big : R.string.gif_lift_stays;
            }
            a.runOnUiThread(() -> {
                boolean gone = a.isFinishing() || a.isDestroyed();
                if (!gone && card.isShowing()) card.dismiss();
                if (gone || GifWait.stopped(stop) || !still.getAsBoolean()) {
                    drop(r);
                    if (!gone && r.clip == null && GifWait.stopped(stop)) JoyToast.done(a, R.string.gif_film_none_added, Toast.LENGTH_LONG).show();
                    return;
                }
                then.run();
            });
        });
    }

    private static void drop(@Nullable Ready r) { if (r != null && r.file != null) r.file.delete(); }

    private static boolean same(JsonElement a, JsonElement b, String clip) {
        JsonObject then = find(a, clip), now = find(b, clip);
        return then != null && then.equals(now);
    }

    // ---- what a sprite can carry

    private boolean carried(FaditorProject p, int index, JsonElement saved) {
        Timeline t = p.getTimeline();
        Clip clip = t.getClip(index);
        for (Transition tr : t.getTransitions()) if (tr.clipIndex == index || tr.clipIndex == index - 1) return false;
        if (named(saved, clip.getId()) > 1) return false;   // something else is tied to it
        FaditorProject empty = com.fadcam.ui.faditor.compositor.lane.StudioLayerOrder.roomFilm("plain");   // saved nowhere: only to see a new clip as it is written
        Clip plain = new Clip(clip.getSourceUri(), clip.getSourceDurationMs());
        empty.getTimeline().addClip(plain);
        JsonObject is = find(saved, clip.getId()), none = find(JsonParser.parseString(storage.toCompactJson(empty)), plain.getId());
        if (is == null || none == null) return false;
        Set<String> keys = new HashSet<>(is.keySet());
        keys.addAll(none.keySet());
        for (String k : keys) {
            if (CARRIED.contains(k) || CAPTIONS.contains(k) && !clip.isCaptionsEnabled()) continue;
            if (is.has(k) && is.get(k).equals(none.get(k))) continue;
            FLog.i(TAG, "a GIF stays a film on its layer: " + k);
            return false;
        }
        KeyframeSet moves = clip.getOverlayTransform();
        if (moves != null) for (KeyframeTrack m : moves.tracks()) if (!m.isEmpty() && !MOVES.contains(m.property)) return false;
        return true;
    }

    /** The clip as it is saved. */
    @Nullable
    private static JsonObject find(JsonElement in, String clip) {
        if (in.isJsonObject()) {
            JsonObject o = in.getAsJsonObject();
            if (o.has("sourceUri") && o.has("inPointMs") && o.has("id") && clip.equals(o.get("id").getAsString())) return o;
            for (Map.Entry<String, JsonElement> e : o.entrySet()) {
                JsonObject found = find(e.getValue(), clip);
                if (found != null) return found;
            }
        } else if (in.isJsonArray()) {
            for (JsonElement e : in.getAsJsonArray()) {
                JsonObject found = find(e, clip);
                if (found != null) return found;
            }
        }
        return null;
    }

    /** How often a clip is named in the project; what rides on it does not count, the move itself hands that to the film under it. */
    private static int named(JsonElement in, String clip) {
        int n = 0;
        if (in.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : in.getAsJsonObject().entrySet()) if (!"hostClipId".equals(e.getKey())) n += named(e.getValue(), clip);
        } else if (in.isJsonArray()) {
            JsonArray all = in.getAsJsonArray();
            for (JsonElement e : all) n += named(e, clip);
        } else if (in.isJsonPrimitive() && clip.equals(in.getAsString())) {
            n = 1;
        }
        return n;
    }

    // ---- its pictures

    @WorkerThread
    private void make(Ready r, boolean carried, File dir, GifFilm.Watch watch) throws IOException {
        byte[] gif = read(r.gif);
        List<Integer> delays = new ArrayList<>();
        boolean[] through = {false};
        GifData is = GifDecoder.decode(gif, (argb, ms) -> {
            delays.add(ms);
            for (int i = 0; i < argb.length && !through[0]; i++) through[0] = argb[i] >>> 24 == 0;
            if (!watch.goOn(Math.min(0.3f, delays.size() / 1000f))) throw new CancellationException();
        });
        if (delays.size() < 2 || r.clip != null && !through[0]) return;   // a lifted one that covers its whole picture: the film is just as good
        int tick = 0;
        for (int ms : delays) tick = gcd(ms, tick);
        float fps = 1000f / tick;
        int n = delays.size();
        int[] grid = n > SpriteSheet.MAX_CELLS ? null : GifSheet.grid(n, is.width, is.height);
        if (!carried || fps * r.speed > SequenceTiming.MAX_FPS) {
            r.note = R.string.gif_lift_stays;
            return;
        }
        if (grid == null) {
            r.note = r.clip == null ? R.string.gif_film_stands : R.string.gif_lift_too_big;
            return;
        }
        if (!(dir.isDirectory() || dir.mkdirs())) throw new IOException("no folder for the sheet");
        Bitmap all = Bitmap.createBitmap(grid[0] * is.width, grid[1] * is.height, Bitmap.Config.ARGB_8888);
        try {
            int[] at = {0};
            GifDecoder.decode(gif, (argb, ms) -> {
                all.setPixels(argb, 0, is.width, at[0] % grid[0] * is.width, at[0] / grid[0] * is.height, is.width, is.height);
                at[0]++;
                if (!watch.goOn(0.3f + 0.4f * at[0] / n)) throw new CancellationException();
            });
            r.file = new File(dir, "sheet-" + UUID.randomUUID() + ".png");
            if (!SheetPng.write(all, r.file)) throw new IOException("the sheet could not be written");
        } finally {
            all.recycle();
        }
        SpriteSheet sheet = SpriteSheet.create(r.name, Uri.fromFile(r.file).toString());
        sheet.setGrid(grid[0], grid[1]);
        sheet.setFps(fps);
        SpriteSheet.Preset run = new SpriteSheet.Preset(UUID.randomUUID().toString(), "GIF");
        run.type = is.loopCount < 0 ? "once" : "loop";
        run.fps = fps * r.speed;
        for (int i = 0; i < n; i++) {
            run.frames.add(i);
            run.weights.add(delays.get(i) / tick);
        }
        sheet.getPresets().add(run);
        r.width = is.width;
        r.height = is.height;
        r.sheet = sheet;
    }

    private static int gcd(int a, int b) { return b == 0 ? a : gcd(b, a % b); }

    private byte[] read(Uri gif) throws IOException {
        try (InputStream in = a.getContentResolver().openInputStream(gif)) {
            if (in == null) throw new IOException("the GIF is not there");
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] some = new byte[64 * 1024];
            for (int n; (n = in.read(some)) > 0; ) {
                all.write(some, 0, n);
                if (all.size() > MOST_BYTES) throw new IOException("a GIF of more than " + MOST_BYTES + " bytes");
            }
            return all.toByteArray();
        } catch (SecurityException e) {
            throw new IOException("the GIF may not be read", e);
        }
    }

    // ---- on its layer

    /**
     * The sprite for the clip that was just lifted: {do, undo} of putting it in the clip's place, nothing done yet; null when it stays a
     * film, and the person is told when that film hides what is under it.
     *
     * @param film the film's picture, {width, height}
     */
    @Nullable
    public Runnable[] onLayer(@NonNull FaditorProject p, @Nullable String lifted, @NonNull Supplier<int[]> film) {
        Ready r = ready;
        ready = null;
        if (r == null) return null;
        Timeline t = p.getTimeline();
        Clip clip = null;
        for (Clip c : t.getOverlayClips()) if (c == r.clip && c.getId().equals(lifted)) clip = c;
        int[] size = clip == null || r.sheet == null ? null : film.get();
        if (size == null) {
            drop(r);
            if (clip != null && (r.note != 0 || r.sheet != null)) JoyToast.warn(a, r.note != 0 ? r.note : R.string.gif_lift_stays, Toast.LENGTH_LONG).show();
            return null;
        }
        SpriteSheet sheet = r.sheet;
        SpriteOverlayItem item = sprite(clip, sheet, r, size);
        Clip was = clip;
        String lane = clip.getLayerId();
        boolean taken = false;
        for (SpriteOverlayItem s : t.getSpriteOverlays()) taken |= lane != null && lane.equals(s.getLayerId() == null ? "sprite" : s.getLayerId());
        Runnable[] rows = {() -> { }, () -> { }};
        item.setLayerId(lane);
        if (taken) {   // a lane holds one sprite
            item.setLayerId(Timeline.spriteLayerIdFor(item));
            rows = above(p, clip, item.getLayerId());
        }
        Runnable up = rows[0], down = rows[1];
        return new Runnable[]{() -> {
            up.run();
            t.removeOverlayClip(was);
            if (!p.getSpriteSheets().contains(sheet)) p.getSpriteSheets().add(sheet);
            if (!t.getSpriteOverlays().contains(item)) t.addSpriteOverlay(item);
        }, () -> {
            t.removeSpriteOverlay(item);
            p.getSpriteSheets().remove(sheet);
            if (!t.getOverlayClips().contains(was)) t.addOverlayClip(was);
            down.run();
        }};
    }

    /**
     * Makes room for {@code lane} just above the row {@code clip} lies in: {do, undo}. The old layer order puts all that lies lower than a
     * small film behind it, and what lies as high before it: no row is moved then, and the lane comes to lie on top.
     */
    private static Runnable[] above(FaditorProject p, Clip clip, String lane) {
        Timeline t = p.getTimeline();
        List<Track> band = t.getVisualBand();
        int at = 0;
        for (int i = 0; i < band.size(); i++) for (TimedItem it : band.get(i).getItems()) if (clip.getId().equals(it.getId())) at = i;
        boolean film = false;
        for (int i = 0; i < at; i++) for (TimedItem it : band.get(i).getItems()) film |= it.getClip() != null;
        if (film && LaneRoute.planFallback(LanePlan.of(t), p.isTrueLayerOrder(), p.getSpriteSheets()) != null) {
            return new Runnable[]{() -> OnTop.raise(t, lane), () -> t.setTrackFlags(lane, null)};
        }
        OnTop.Rows rows = new OnTop.Rows(t);
        int z = band.get(at).getZIndex() + 1;
        int own = z;
        for (int i = at - 1; i >= 0; i--) {
            z = Math.max(z + 1, band.get(i).getZIndex());
            t.getOrCreateTrackFlags(band.get(i).getId()).zIndex = z;
        }
        Runnable again = rows.again(), back = rows.back();
        return new Runnable[]{() -> {
            again.run();
            t.getOrCreateTrackFlags(lane).zIndex = own;
        }, () -> {
            t.setTrackFlags(lane, null);
            back.run();
        }};
    }

    /** As the clip stands on its layer: its time, place, size and moves. */
    private static SpriteOverlayItem sprite(Clip clip, SpriteSheet sheet, Ready r, int[] film) {
        SpriteOverlayItem s = SpriteOverlayItem.create(sheet.getId());
        long from = clip.getOverlayStartMs();
        s.setTimeRange(from, from + Math.max(1, clip.getTrimmedDurationMs()));
        s.setName(clip.getName());
        s.setHidden(clip.isHiddenObject());
        s.setLocked(clip.isLockedObject());
        s.setCellAspect(r.width / (float) r.height);
        FrameTrack.Key run = FrameTrack.Key.ofPreset(0, sheet.getPresets().get(0).id);
        run.phaseMs = com.fadcam.ui.faditor.model.PreviewClock.editorSpanRound(clip.getSpeedMultiplier(), clip.getInPointMs());
        s.getFrameTrack().put(run);

        // a clip's size is a share of how it fits the film, a sprite's one of the film's height
        float share = PipPlacement.fitSize(film[0], film[1], r.width, r.height, 1f)[1] / film[1];
        KeyframeSet moves = clip.getOverlayTransform();
        s.setCenter(still(moves, KeyframeSet.X, OverlayVideoPreviewView.DEFAULT_X), still(moves, KeyframeSet.Y, OverlayVideoPreviewView.DEFAULT_Y));
        s.setSizeFraction(share * still(moves, KeyframeSet.SCALE, OverlayVideoPreviewView.DEFAULT_SCALE));
        s.setRotationDeg(still(moves, KeyframeSet.ROTATION, 0f));
        s.setOpacity(still(moves, KeyframeSet.OPACITY, 1f));
        if (moves != null) for (KeyframeTrack m : moves.copy().tracks()) {
            if (!m.isAnimated()) continue;
            KeyframeTrack to = s.getKeyframes().getOrCreate(m.property);
            for (Keyframe k : m.keyframes) {
                Keyframe own = k.copy();
                own.timeMs -= from;   // the clip's are on the project's clock, a sprite's on its own
                if (KeyframeSet.SCALE.equals(m.property)) own.value *= share;
                to.keyframes.add(own);
            }
        }
        return s;
    }

    private static float still(@Nullable KeyframeSet moves, String what, float plain) { return moves == null ? plain : moves.valueAt(what, 0L, plain); }
}