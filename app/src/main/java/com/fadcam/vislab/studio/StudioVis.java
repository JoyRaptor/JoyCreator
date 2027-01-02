package com.fadcam.vislab.studio;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.opengl.EGLContext;
import android.opengl.GLES30;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.vislab.VisLab;
import com.fadcam.vislab.audio.Features;
import com.fadcam.vislab.gl.VisRenderer;
import com.fadcam.vislab.model.VisScene;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * VisLab looks inside Studio (VISLAB_SPEC section 7, handoff tasks/VISLAB_HANDOFF_20261018_STUDIO.md):
 * one way to turn "this look, this item, this moment" into a picture, used by BOTH Studio's
 * preview and its export, so the video comes out as it was seen.
 *
 * <ul>
 *   <li>{@link #renderBlocking}: export. Waits for the picture; returns a NEW Bitmap the caller
 *       draws and recycles (Studio's export loop does exactly that with its own visualisers), and
 *       throws {@link LookFailed} rather than let a slow frame become some other picture.</li>
 *   <li>{@link #previewFrame}: preview. Never waits: returns the newest finished picture for
 *       that item (or null), asks for the requested moment, and calls {@code onReady} on the main
 *       thread when it is there (invalidate the view).</li>
 * </ul>
 * Each item (a {@code key}) keeps its own {@link VisRenderer} (particles and trails have memory)
 * and {@link SoundClock}. The look draws see-through with soft edges, so it sits on the video
 * like Studio's own visualisers.
 *
 * <p>Keys: the preview uses {@link #previewKey}, the export {@link #exportKey}, so an export
 * running after the editor closed keeps its own renderers. An item not drawn for
 * {@link #IDLE_MS} lets go of its renderer (an ended export, a deleted item); its last preview
 * picture stays until {@link #releasePreview}.</p>
 */
public final class StudioVis {

    private static final String TAG = "VisStudio";
    /** An item not drawn for this long lets go of its renderer and sound (GL thread). */
    private static final long IDLE_MS = 20_000;
    /**
     * How long an export waits for one frame. Long on purpose: the first frame of a look compiles
     * shaders and can open a video on this same thread, and a slow frame must never be taken for
     * a failed one. Only a thread that has truly stuck gets here.
     */
    private static final long EXPORT_WAIT_MS = 60_000;
    @Nullable private static StudioVis instance;

    private final Context app;
    /** VisLab's own context: the preview, and an export that cannot share Media3's context. */
    private final Lane mainLane = new Lane(new OffscreenGl(), false);
    /** Per Media3 context, a VisLab context in its share group (V2). Guarded by itself. */
    private final Map<EGLContext, Lane> sharedLanes = new HashMap<>();
    private static final long SHARED_SETUP_MS = 5_000;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> latest = new HashMap<>(); // guarded by itself
    /** Per preview key, a picture off screen to draw the next frame into (guarded by {@link #latest}). */
    private final Map<String, Bitmap> spare = new HashMap<>();
    private final Map<String, Request> pending = new HashMap<>(); // guarded by itself
    /** The last moment the preview asked for, per item (guarded by {@link #pending}). */
    private final Map<String, Request> asked = new HashMap<>();
    /** What the preview asked to be told, per item (guarded by {@link #pending}). */
    private final Map<String, Runnable> tell = new HashMap<>();
    /** Per key, the look VisLab could not draw at all (never drew; no ES 3). Guarded by itself. */
    private final Map<String, String> cannotDraw = new HashMap<>();
    private static final int COST_FRAMES = 120;
    /** The half seconds of a look with no sound: none. */
    private static final float[] NO_SOUND = new float[0];
    /** A song with nothing in it, for a look on no sound: the road goes on through an empty plain. */
    private static final VisRenderer.SongSource NO_SONG = new VisRenderer.SongSource() {
        private final com.fadcam.vislab.audio.SongMap none = com.fadcam.vislab.audio.SongMap.silence();

        @Override public com.fadcam.vislab.audio.SongMap map() { return none; }

        @Override public double seconds(double lookSeconds) { return lookSeconds; }
    };

    /** A GL thread and the items drawn on it (their renderers hold GL objects of its context). */
    private static final class Lane {
        final OffscreenGl gl;
        final boolean shared;
        final Map<String, Item> items = new HashMap<>();   // its GL thread only
        boolean sweeping;   // its GL thread
        /** Per key, a look this lane could not draw at all: the Bitmap route takes it (any thread). */
        final Map<String, String> noTexture = new java.util.concurrent.ConcurrentHashMap<>();
        /** Set-up failed: never asked again (any thread). */
        volatile boolean dead;
        int costFrames;    // its GL thread, with the two below
        long costRenderNs, costAllocNs;

        Lane(@NonNull OffscreenGl gl, boolean shared) {
            this.gl = gl;
            this.shared = shared;
        }
    }

    /** What one {@link #draw} gave: a picture, a texture, or why not. */
    private static final class Drawn {
        @Nullable Bitmap bitmap;
        @Nullable LookTexture texture;
        /** The look had been drawing and broke: there is no right picture for this frame. */
        boolean broke;
    }

    /** A look that was drawing could not give this frame: the export must stop, not carry on. */
    public static final class LookFailed extends RuntimeException {
        LookFailed(@NonNull String what) {
            super(what);
        }
    }

    private static final class Item {
        final VisRenderer renderer;
        String lookJson;
        /** The look this item last drew, so a frame that throws tells broken from breaking. */
        @Nullable String drewLook;
        @Nullable Uri uri;
        @Nullable SoundClock sound;
        final Features silence = new Features();
        /** Its last picture was made before its sound could be read. */
        boolean drewDeaf;
        double lastTime = Double.NaN;
        long usedAt;
        /** The clip's transcript words for the look's Words layers (S5), and their key. */
        @Nullable com.fadcam.vislab.words.WordFeed feed;
        long wordsKey;
        /** Its picture source, told each frame which Studio items are shown (R9). */
        @Nullable StudioPictures pictures;
        /** On a shared lane: the textures the export samples (V2). */
        @Nullable LookTextures textures;

        void release() {
            if (textures != null) textures.release();
            renderer.release();
            if (feed != null) feed.release();   // safe twice: the renderer may hold it too
            if (pictures != null) pictures.release();   // video decoders, sprite frames (R9, R12)
        }

        Item(@NonNull VisRenderer r) {
            renderer = r;
        }
    }

    private static final class Request {
        final String lookJson;
        @Nullable final Uri uri;
        final long sourceMs, timelineMs;
        final int w, h;
        @NonNull final VisControls ctl;
        @Nullable final StudioWords words;

        Request(String lookJson, @Nullable Uri uri, long sourceMs, long timelineMs, int w, int h,
                @NonNull VisControls ctl, @Nullable StudioWords words) {
            this.words = words;
            this.lookJson = lookJson;
            this.uri = uri;
            this.sourceMs = sourceMs;
            this.timelineMs = timelineMs;
            this.w = w;
            this.h = h;
            this.ctl = ctl;
        }

        boolean same(@NonNull Request o) {
            return sourceMs == o.sourceMs && timelineMs == o.timelineMs && w == o.w && h == o.h
                    && ctl.same(o.ctl) && wordsKey(words) == wordsKey(o.words)
                    && (uri == null ? o.uri == null : uri.equals(o.uri))
                    && lookJson.equals(o.lookJson);
        }
    }

    private StudioVis(@NonNull Context c) {
        app = c.getApplicationContext();
    }

    @NonNull
    public static synchronized StudioVis get(@NonNull Context c) {
        if (instance == null) instance = new StudioVis(c);
        return instance;
    }

    /**
     * True once VisLab has found it cannot draw this look for {@code key} at all (unreadable, or no
     * ES 3). The preview then shows the classic style, as the export does, rather than nothing.
     */
    public boolean cannotDraw(@NonNull String key, @NonNull String lookJson) {
        synchronized (cannotDraw) {
            return lookJson.equals(cannotDraw.get(key));
        }
    }

    private void markCannotDraw(@NonNull String key, @NonNull String lookJson, boolean cannot) {
        synchronized (cannotDraw) {
            if (cannot) cannotDraw.put(key, lookJson);
            else cannotDraw.remove(key);
        }
    }

    /** The key for an item's picture in the editor's preview. */
    @NonNull
    public static String previewKey(@NonNull String itemId) {
        return "preview:" + itemId;
    }

    /** The key for an item's picture in an export (its own renderer: the preview may be live). */
    @NonNull
    public static String exportKey(@NonNull String itemId) {
        return "export:" + itemId;
    }

    /**
     * Export: the look for item {@code key} at this moment, {@code w} x {@code h}, with the item's
     * VisLab values {@code ctl} (React, Bright, Colour, Size, Speed) and its clip's words. Blocks
     * until the picture is in, however slow. Returns a new Bitmap, or null when VisLab cannot draw
     * this look at all (no ES 3, a look that never drew). Never call on the main thread while the
     * main thread waits for you.
     *
     * @param cancelled polled while waiting: a cancelled export stops waiting at once
     * @throws LookFailed the frame stuck, the look broke part way, or the export was cancelled:
     *                    there is no right picture for this frame
     */
    @Nullable
    public Bitmap renderBlocking(@NonNull String key, @NonNull String lookJson, @Nullable Uri uri,
                                 long sourceMs, long timelineMs, int w, int h, @NonNull VisControls ctl,
                                 @Nullable StudioWords words, @Nullable BooleanSupplier cancelled) {
        if (w <= 0 || h <= 0) return null;
        LookTicket<Bitmap> ticket = new LookTicket<>(Bitmap::recycle);
        Request r = new Request(lookJson, uri, sourceMs, timelineMs, w, h, ctl, words);
        cc.joycreator.textlab.StudioTextLab.NestedExport child = new cc.joycreator.textlab.StudioTextLab.NestedExport(key,
                () -> !ticket.begin() || (cancelled != null && cancelled.getAsBoolean()));
        mainLane.gl.handler().post(() -> {
            if (!ticket.begin()) return;   // the export gave up on this frame
            Drawn d = draw(mainLane, key, r, child, null);
            ticket.finish(d.bitmap, d.broke);
        });
        LookTicket.Outcome o = ticket.await(EXPORT_WAIT_MS, cancelled);
        if (o != LookTicket.Outcome.READY) {
            throw new LookFailed("MusicScape look " + o + " for " + key + " at " + timelineMs + " ms" + child.detail());
        }
        return ticket.take();
    }

    /**
     * Export on the GPU (V2): as {@link #renderBlocking}, but the look is drawn into a texture in
     * the share group of {@code media3}, the context current on the calling thread (Media3's), and
     * nothing is read back. Call on that thread; then {@link LookTexture#waitReady}, sample it, and
     * {@link LookTexture#sampled}. Returns null when this route cannot give the frame (no shared
     * context on this phone, or VisLab cannot draw this look): draw the Bitmap route instead, which
     * gives the look or the classic style exactly as before.
     *
     * @throws LookFailed as {@link #renderBlocking}
     */
    @Nullable
    public LookTexture renderTexture(@NonNull EGLContext media3, @NonNull String key, @NonNull String lookJson,
                                     @Nullable Uri uri, long sourceMs, long timelineMs, int w, int h,
                                     @NonNull VisControls ctl, @Nullable StudioWords words,
                                     @Nullable BooleanSupplier cancelled) {
        if (w <= 0 || h <= 0) return null;
        Lane lane = sharedLane(media3);
        if (lane == null || lookJson.equals(lane.noTexture.get(key))) return null;
        LookTicket<LookTexture> ticket = new LookTicket<>(LookTexture::drop);
        Request r = new Request(lookJson, uri, sourceMs, timelineMs, w, h, ctl, words);
        cc.joycreator.textlab.StudioTextLab.NestedExport child = new cc.joycreator.textlab.StudioTextLab.NestedExport(key,
                () -> !ticket.begin() || (cancelled != null && cancelled.getAsBoolean()));
        boolean[] cannot = new boolean[1];
        boolean posted = lane.gl.handler().post(() -> {
            if (!ticket.begin()) return;
            Drawn d = draw(lane, key, r, child, new Object());
            cannot[0] = d.texture == null && !d.broke;
            ticket.finish(d.texture, d.broke);
        });
        if (!posted) return null;   // the lane was let go after a long idle: the Bitmap route, this once
        LookTicket.Outcome o = ticket.await(EXPORT_WAIT_MS, cancelled);
        if (o != LookTicket.Outcome.READY) {
            throw new LookFailed("MusicScape look " + o + " for " + key + " at " + timelineMs + " ms" + child.detail());
        }
        LookTexture t = ticket.take();
        // Never drew here: the Bitmap route gives this look (or the classic style) from now on.
        if (t == null && cannot[0]) lane.noTexture.put(key, lookJson);
        return t;
    }

    /** The lane sharing {@code media3}'s textures, made on first use; null when it cannot be made. */
    @Nullable
    private Lane sharedLane(@NonNull EGLContext media3) {
        Lane lane;
        synchronized (sharedLanes) {
            lane = sharedLanes.get(media3);
            if (lane == null) {
                lane = new Lane(new OffscreenGl(media3), true);
                sharedLanes.put(media3, lane);
            }
        }
        if (lane.dead) return null;
        if (!lane.gl.awaitReady(SHARED_SETUP_MS)) {
            lane.dead = true;
            lane.gl.quit();
            Log.w(TAG, "No VisLab context shares Media3's: looks in this export are read back (the old route)");
            return null;
        }
        return lane;
    }

    /**
     * Preview: the newest finished picture for {@code key} (null before the first), and a request
     * for this moment. Only the newest request per item is kept. {@code onReady} runs on the main
     * thread when the new picture is in. The returned Bitmap belongs to StudioVis: draw it, do
     * not recycle or keep it.
     */
    @Nullable
    public Bitmap previewFrame(@NonNull String key, @NonNull String lookJson, @Nullable Uri uri,
                               long sourceMs, long timelineMs, int w, int h, @NonNull VisControls ctl,
                               @Nullable StudioWords words,
                               @Nullable Runnable onReady) {
        Request want = new Request(lookJson, uri, sourceMs, timelineMs, w, h, ctl, words);
        boolean queue;
        synchronized (pending) {
            // The same moment again (a redraw while paused, or the invalidate onReady asked
            // for): what is there, or on its way, is already that moment. No render loop.
            Request last = asked.get(key);
            boolean have;
            synchronized (latest) {
                have = latest.containsKey(key);
            }
            if (last != null && last.same(want) && (have || pending.containsKey(key))) {
                synchronized (latest) {
                    return latest.get(key);
                }
            }
            asked.put(key, want);
            if (onReady != null) tell.put(key, onReady);
            queue = !pending.containsKey(key);
            pending.put(key, want);
        }
        if (queue) {
            mainLane.gl.handler().post(() -> {
                Request r;
                synchronized (pending) {
                    r = pending.remove(key);
                }
                if (r == null) return;
                Bitmap reuse;
                synchronized (latest) {
                    reuse = spare.remove(key);
                }
                Bitmap b = draw(mainLane, key, r, null, reuse).bitmap;
                if (b == null) {
                    // Say so: the view asks again and draws the classic style, not a blank.
                    if (cannotDraw(key, r.lookJson) && onReady != null) main.post(onReady);
                    return;
                }
                Bitmap old;
                synchronized (latest) {
                    old = latest.put(key, b);
                }
                main.post(() -> {
                    // The old picture may still be on screen until this frame's draw: it becomes
                    // the next frame's canvas only after (one picture per item made, not one a frame).
                    if (old != null && old != b) {
                        Bitmap dropped;
                        synchronized (latest) {
                            dropped = spare.put(key, old);
                        }
                        if (dropped != null && dropped != old) dropped.recycle();
                    }
                    if (onReady != null) onReady.run();
                });
            });
        }
        synchronized (latest) {
            return latest.get(key);
        }
    }

    /** An item's sound can be read now: its paused picture was drawn deaf, so the same moment is asked for again. */
    private void soundReady(@NonNull String key) {
        Runnable again;
        synchronized (pending) {
            asked.remove(key);
            again = tell.get(key);
        }
        if (again != null) main.post(again);
    }

    /** {@link #releasePreview} if VisLab has drawn in Studio at all (never starts its GL thread). */
    public static void releasePreviewIfRunning() {
        StudioVis s;
        synchronized (StudioVis.class) {
            s = instance;
        }
        if (s != null) s.releasePreview();
    }

    /** The editor closed: forget the preview's renderers and pictures (an export keeps its own). */
    public void releasePreview() {
        mainLane.gl.handler().post(() -> {
            Iterator<Map.Entry<String, Item>> i = mainLane.items.entrySet().iterator();
            while (i.hasNext()) {
                Map.Entry<String, Item> e = i.next();
                if (!e.getKey().startsWith("preview:")) continue;
                e.getValue().release();
                i.remove();
            }
        });
        synchronized (pending) {
            pending.keySet().removeIf(k -> k.startsWith("preview:"));
            asked.keySet().removeIf(k -> k.startsWith("preview:"));
            tell.keySet().removeIf(k -> k.startsWith("preview:"));
        }
        synchronized (latest) {
            latest.keySet().removeIf(k -> k.startsWith("preview:"));
            spare.keySet().removeIf(k -> k.startsWith("preview:"));
        }
    }

    private static long wordsKey(@Nullable StudioWords w) {
        return w == null ? 0 : w.key;
    }

    // GL thread: every COST_FRAMES frames, where the time went (the GPU-handoff job needs this).
    private void noteCost(@NonNull Lane lane, @NonNull String key, @NonNull Request r, long renderNs, long allocNs) {
        lane.costRenderNs += renderNs;
        lane.costAllocNs += allocNs;
        if (++lane.costFrames < COST_FRAMES) return;
        double f = 1e6 * lane.costFrames;
        OffscreenGl gl = lane.gl;
        com.fadcam.FLog.d(TAG, String.format(java.util.Locale.ROOT,
                "cost %s %s %dx%d over %d frames, ms each: submit %.2f, gpu wait %.2f, read %.2f, "
                        + "alloc %.2f, into bitmap %.2f", lane.shared ? "texture" : "readback", key, r.w, r.h,
                lane.costFrames, lane.costRenderNs / f, gl.finishNs / f, gl.readNs / f, lane.costAllocNs / f,
                gl.copyNs / f));
        lane.costFrames = 0;
        lane.costRenderNs = lane.costAllocNs = 0;
        gl.finishNs = gl.readNs = gl.flipNs = gl.copyNs = 0;
    }

    // GL thread: let go of items nobody has drawn for a while.
    private void sweepLater(@NonNull Lane lane) {
        if (lane.sweeping) return;
        lane.sweeping = true;
        lane.gl.handler().postDelayed(() -> {
            lane.sweeping = false;
            long now = SystemClock.uptimeMillis();
            Iterator<Map.Entry<String, Item>> i = lane.items.entrySet().iterator();
            while (i.hasNext()) {
                Item it = i.next().getValue();
                if (now - it.usedAt < IDLE_MS) continue;
                it.release();
                i.remove();
            }
            if (!lane.items.isEmpty()) {
                sweepLater(lane);
            } else if (lane.shared) {
                // Its export ended (Media3 makes a context per export): the lane goes with it.
                synchronized (sharedLanes) {
                    sharedLanes.values().remove(lane);
                }
                lane.gl.quit();
            }
        }, IDLE_MS);
    }

    // ------------------------------------------------------------------ GL thread

    /**
     * Draws {@code r} on {@code lane}'s thread. {@code into}: a Bitmap to reuse (or null) for a
     * read-back, any other non-null object on a shared lane for a texture.
     */
    @NonNull
    private Drawn draw(@NonNull Lane lane, @NonNull String key, @NonNull Request r,
                       @Nullable cc.joycreator.textlab.StudioTextLab.NestedExport child, @Nullable Object into) {
        Drawn out = new Drawn();
        OffscreenGl gl = lane.gl;
        boolean toTexture = lane.shared;
        if (!gl.ready()) {
            markCannotDraw(key, r.lookJson, true);
            return out;
        }
        Map<String, Item> items = lane.items;
        Item it = items.get(key);
        try {
            if (it == null) {
                VisRenderer vr = VisLab.get(app).newRenderer();
                vr.init();
                vr.setTransparent(true);   // sits on the video, like Studio's own visualisers
                vr.setWords(null);         // until the clip's transcript gives words (below)
                // A Words layer's own typed words and any layer's font (typed words drew nothing
                // in Studio before: no maker was set).
                vr.setWordsMaker(font -> new com.fadcam.vislab.words.WordFeed(app,
                        com.fadcam.vislab.words.VisFonts.typeface(app, font)));
                // Pictures and videos as in the room, plus the Studio items a picture layer shows (R9).
                StudioPictures pics = new StudioPictures(app);
                vr.setImageSource(pics);
                vr.setSpriteSource(new com.fadcam.vislab.room.Sprites(app));    // and sprite sheets
                it = new Item(vr);
                it.pictures = pics;
                items.put(key, it);
            }
            it.usedAt = SystemClock.uptimeMillis();
            sweepLater(lane);
            if (!r.lookJson.equals(it.lookJson)) {
                it.renderer.setScene(VisScene.parse(r.lookJson));
                it.lookJson = r.lookJson;
            }
            if (!java.util.Objects.equals(r.uri, it.uri)) {
                it.uri = r.uri;
                it.sound = r.uri != null ? new SoundClock(app, r.uri, () -> soundReady(key)) : null;
                it.renderer.setHitCounter(it.sound);
                it.renderer.setTickSound(it.sound);
                // No sound: silence from the film's start, so a scrub and the export pass the same land.
                it.renderer.setLandSource(it.sound != null ? it.sound : (land, at) -> {
                    land.stand(NO_SOUND, at, 1f);
                    return true;
                });
                it.renderer.setSongSource(it.sound != null ? it.sound : NO_SONG);
            }
            if (it.sound != null) it.sound.setRate(r.ctl.rate);
            Features f = it.sound != null ? it.sound.at(r.sourceMs / 1000.0) : it.silence;
            boolean deaf = it.sound != null && !it.sound.listening();
            if ((it.sound != null && it.sound.tookUpTotals()) || (it.drewDeaf && !deaf)) it.renderer.forget();   // its stars flew in silence: fly them again, hearing
            it.drewDeaf = deaf;
            double t = r.timelineMs / 1000.0;
            double dt = Double.isNaN(it.lastTime) ? 1.0 / 30 : Math.max(0, Math.min(0.1, t - it.lastTime));
            it.lastTime = t;
            int slot = -1;
            int fbo;
            if (toTexture) {
                if (it.textures == null) it.textures = new LookTextures();
                slot = it.textures.prepare(r.w, r.h);
                fbo = it.textures.fbo(slot);
            } else {
                fbo = gl.framebuffer(r.w, r.h);
            }
            // soft edges inside the item's box, never a hard seam; none when the box is the whole picture
            it.renderer.setForceFrame(r.ctl.fills ? 0 : 1);
            it.renderer.setReactivity(r.ctl.react);
            it.renderer.setLookControls(r.ctl.bright, r.ctl.hue, r.ctl.size, r.ctl.speed);
            it.renderer.setKeyKnobs(r.ctl.keyKnobs);   // the look's own key knobs
            it.renderer.setLayerFollow(r.ctl.follow);   // layers following a Studio object (R8)
            // Picture layers showing a Studio picture, title, sprite or video (R9).
            if (it.pictures != null) it.pictures.setShow(r.ctl.show, child);
            it.renderer.setLayerImages(r.ctl.show != null ? r.ctl.show.pairs : null);
            // The clip's transcript, timed on the clip's own clock (S5); rebuilt only on a change.
            long wk = wordsKey(r.words);
            if (wk != it.wordsKey) {
                it.wordsKey = wk;
                if (r.words == null) {
                    it.renderer.setWords(null);
                } else {
                    if (it.feed == null) it.feed = new com.fadcam.vislab.words.WordFeed(app);
                    it.feed.setWords(r.words.words, 0);
                    it.renderer.setWords(it.feed);
                }
            }
            it.renderer.setWordsTime(r.sourceMs / 1000.0);
            long t0 = System.nanoTime();
            it.renderer.render(f, t, dt, fbo, r.w, r.h);
            long t1 = System.nanoTime();
            long t2 = t1;
            if (toTexture) {
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0);
                long fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
                GLES30.glFlush();   // the fence reaches the GPU before Media3 waits on it
                out.texture = new LookTexture(it.textures, slot, r.w, r.h, fence);
            } else {
                Bitmap bmp = into instanceof Bitmap ? (Bitmap) into : null;
                if (bmp == null || bmp.isRecycled() || bmp.getWidth() != r.w || bmp.getHeight() != r.h) {
                    if (bmp != null && !bmp.isRecycled()) bmp.recycle();
                    bmp = Bitmap.createBitmap(r.w, r.h, Bitmap.Config.ARGB_8888);
                }
                t2 = System.nanoTime();
                gl.readInto(bmp);
                out.bitmap = bmp;
            }
            it.drewLook = r.lookJson;
            markCannotDraw(key, r.lookJson, false);
            noteCost(lane, key, r, t1 - t0, t2 - t1);
            return out;
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "VisLab look failed to draw for " + key, e);
            out.broke = (child != null && e instanceof cc.joycreator.textlab.StudioTextLab.LookFailed)
                    || (it != null && r.lookJson.equals(it.drewLook));
            if (!out.broke) markCannotDraw(key, r.lookJson, true);   // never drew: classic, as export
            if (into instanceof Bitmap && into != out.bitmap) ((Bitmap) into).recycle();
            return out;
        } finally {
            if (child != null && it != null && it.pictures != null) it.pictures.setShow(r.ctl.show, null);
        }
    }
}
