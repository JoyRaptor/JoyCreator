package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FaditorProject;
import com.fadcam.ui.faditor.model.Timeline;

import java.io.InputStream;

/**
 * A small picture of the video spine at one project time, for a result card's before/after pair.
 * Same time mapping as the editor ({@code Clip.mapToSourceMs}: trims, speed, loops). It shows the
 * source footage only (no captions or layers on top); the card says so.
 */
public final class FrameGrab {

    private FrameGrab() {}

    /** Longest edge of a card thumbnail, in pixels. */
    public static final int THUMB_EDGE = 360;

    /** The frame at {@code ms}, or null when it can't be read (a slide, a missing file). Blocking. */
    @WorkerThread
    @Nullable
    public static Bitmap at(@NonNull Context c, @NonNull FaditorProject p, long ms) {
        Timeline tl = p.getTimeline();
        if (tl == null || tl.getClipCount() == 0 || ms < 0) return null;
        int idx = -1;
        long acc = 0, local = 0;
        for (int i = 0; i < tl.getClipCount(); i++) {
            Clip clip = tl.getClip(i);
            if (clip == null) continue;
            long dur = Math.max(1, clip.getVisualDurationMs());
            if (ms < acc + dur || i == tl.getClipCount() - 1) {
                idx = i;
                local = Math.max(0, Math.min(dur - 1, ms - acc));
                break;
            }
            acc += dur;
        }
        Clip clip = idx < 0 ? null : tl.getClip(idx);
        if (clip == null || clip.getSourceUri() == null) return null;
        Uri uri = clip.getSourceUri();
        try {
            Bitmap raw;
            if (clip.isImageClip()) {
                try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                    raw = in == null ? null : BitmapFactory.decodeStream(in);
                }
            } else {
                MediaMetadataRetriever mmr = new MediaMetadataRetriever();
                try {
                    mmr.setDataSource(c, uri);
                    raw = mmr.getFrameAtTime(clip.mapToSourceMs(local) * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST);
                } finally {
                    try { mmr.release(); } catch (Exception ignored) { }
                }
            }
            if (raw == null) return null;
            int w = raw.getWidth(), h = raw.getHeight(), longest = Math.max(w, h);
            if (longest <= THUMB_EDGE) return raw;
            float s = THUMB_EDGE / (float) longest;
            Bitmap small = Bitmap.createScaledBitmap(raw, Math.max(1, Math.round(w * s)),
                    Math.max(1, Math.round(h * s)), true);
            if (small != raw) raw.recycle();
            return small;
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }
}
