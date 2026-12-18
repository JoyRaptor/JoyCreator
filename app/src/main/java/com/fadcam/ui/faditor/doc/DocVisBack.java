package com.fadcam.ui.faditor.doc;

import android.content.Context;
import android.graphics.Bitmap;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.DocObject;
import com.fadcam.ui.faditor.model.Timeline;
import com.fadcam.vislab.room.VisLabSession;
import com.fadcam.vislab.studio.StudioVis;
import com.fadcam.vislab.studio.VisControls;

import java.util.function.BooleanSupplier;

/**
 * DOC-1m: a document's VisLab background, drawn by the same renderer Studio's visualizers use ({@link StudioVis}: its own
 * GL thread, never per-letter work in a frame). It moves with what {@link DocVisSound} hears at the moment, at the look as
 * made (React, Bright, Size, Speed 1; Colour 0). The preview shows the newest finished picture and asks for this moment
 * (a smaller picture, stretched: it is a background); the export waits for each frame's picture at full box size.
 * A look VisLab cannot draw, or one that is gone, leaves the page's words over the video and says so in the log once.
 */
public final class DocVisBack {

    private static final String TAG = "DocVisBack";
    /** The look as made: VisLabKeys' defaults. */
    private static final VisControls AS_MADE = new VisControls(1f, 1f, 0f, 1f, 1f);
    /** The preview's picture is at most this many px on its long side (the visualizer preview's budget). */
    private static final float PREVIEW_MAX = 540f;

    private static final java.util.concurrent.atomic.AtomicBoolean ASKED = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.Set<String> SAID = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    private DocVisBack() {}

    /** The renderer key for item {@code itemId}'s background (its own, never a visualizer's). */
    @NonNull
    static String id(@NonNull String itemId) {
        return "doc:" + itemId;
    }

    /**
     * Preview: the newest picture of {@code d}'s VisLab background for item {@code itemId} at {@code timelineMs}, for a box
     * {@code w} x {@code h}; null when it has none (no look, not drawn yet, cannot draw). {@code onReady} (main thread)
     * runs when a new picture is in, and when the person's looks finish loading. The Bitmap belongs to StudioVis: draw it,
     * do not keep or recycle it. Main thread.
     */
    @Nullable
    public static Bitmap preview(@NonNull Context c, @NonNull String itemId, @NonNull DocObject d, @Nullable Timeline tl,
                                 long timelineMs, int w, int h, @NonNull Runnable onReady) {
        String json = json(c, d, onReady);
        if (json == null) return null;
        String key = StudioVis.previewKey(id(itemId));
        StudioVis vis = StudioVis.get(c);
        if (vis.cannotDraw(key, json)) {
            say("MusicScape look " + d.visLook + " cannot be drawn here: the document shows its words over the video");
            return null;
        }
        DocVisSound.Heard heard = tl != null ? DocVisSound.at(tl, timelineMs) : null;
        float s = Math.min(1f, PREVIEW_MAX / Math.max(1, Math.max(w, h)));
        return vis.previewFrame(key, json, heard != null ? heard.uri : null, heard != null ? heard.sourceMs : timelineMs,
                timelineMs, Math.max(1, Math.round(w * s)), Math.max(1, Math.round(h * s)), AS_MADE, null, onReady);
    }

    /**
     * Export: {@code d}'s VisLab background for item {@code itemId} at {@code timelineMs}, {@code w} x {@code h}, waiting
     * until it is drawn. A new Bitmap the caller recycles, or null (no look, a look that is gone or cannot be drawn: the
     * words alone, logged once). Throws {@link StudioVis.LookFailed} when the look stops part way, as a visualizer's does:
     * there is no right picture for that frame. Never on the main thread.
     */
    @Nullable
    public static Bitmap export(@NonNull Context c, @NonNull String itemId, @NonNull DocObject d, @Nullable Timeline tl,
                                long timelineMs, int w, int h, @Nullable BooleanSupplier cancelled) {
        String json = json(c, d, null);
        if (json == null) return null;
        DocVisSound.Heard heard = tl != null ? DocVisSound.at(tl, timelineMs) : null;
        Bitmap b = StudioVis.get(c).renderBlocking(StudioVis.exportKey(id(itemId)), json,
                heard != null ? heard.uri : null, heard != null ? heard.sourceMs : timelineMs, timelineMs, w, h, AS_MADE,
                null, cancelled);
        if (b == null) say("MusicScape look " + d.visLook + " could not be drawn in the export: the document shows its words over the video");
        return b;
    }

    @Nullable
    private static String json(@NonNull Context c, @NonNull DocObject d, @Nullable Runnable whenLoaded) {
        String id = d.visLook;
        if (id == null) return null;
        VisLabSession s = VisLabSession.get(c);
        String json = s.lookJson(id);
        if (json != null) return json;
        if (!s.isLoaded()) {
            // the person's own looks may not be read yet: draw again once they are (asked once, not every frame)
            if (whenLoaded != null && ASKED.compareAndSet(false, true)) s.whenLoaded(() -> {
                ASKED.set(false);
                whenLoaded.run();
            });
            if (whenLoaded == null) say("MusicScape looks not read yet: look " + id + " left out of this export");
        } else {
            say("MusicScape look " + id + " is gone: the document shows its words over the video");
        }
        return null;
    }

    private static void say(@NonNull String line) {
        if (SAID.add(line)) Log.w(TAG, line);
    }
}
