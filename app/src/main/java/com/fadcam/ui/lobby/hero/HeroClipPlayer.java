package com.fadcam.ui.lobby.hero;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Plays a hero clip in the lobby card (HERO-1): muted, looping, through the phone's hardware decoder with Media3, the
 * player Studio already uses. The clip draws on a TextureView laid over the hero's still and fades in on its first
 * frame, so the still is what shows until then and whenever anything goes wrong: the front door never shows an error.
 *
 * <p>Two kinds: a whole short clip on a loop (VisLab, TextLab, Avatar), or several one-second moments of a longer
 * video (a Studio export: zero rendering), jumped between with a short crossfade: the last frame of one moment is laid
 * on the still under the video and the next moment fades in over it.</p>
 *
 * <p>The decoder is a scarce part of the phone (Studio's editor uses several), so the player exists only while the
 * lobby is in front and the hero shown: {@link #pause()} releases it, {@link #resume()} builds it again and carries on
 * from the same moment. Audio is switched off at the track level, so the person's music is never interrupted.</p>
 */
public final class HeroClipPlayer {

    private static final String TAG = "HeroClip";
    /** The fade from the still into the clip, and between moments. */
    private static final long FADE_MS = 280;
    /** How long before a moment ends its last frame is kept for the crossfade. */
    private static final long GRAB_BEFORE_END_MS = 120;

    /** Told when the clip could not play: the caller falls back (the old sheet, or a drift). */
    public interface Failed {
        void onClipFailed();
    }

    private final FrameLayout box;
    private final ImageView under;
    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private TextureView view;
    @Nullable private ExoPlayer player;
    @Nullable private Failed failed;

    /** What plays: one file, and the moments in it (empty = the whole file on a loop). */
    @Nullable private Uri file;
    private long[] moments = new long[0];
    private long pieceMs;
    /** Where it was when paused, so resume carries on. */
    private int resumeItem;
    private long resumePos;
    private boolean playing;
    /** Two frames kept in turn for the crossfade: one lies on the still while the next is taken. */
    private final Bitmap[] grabs = new Bitmap[2];
    private int grabAt;
    private boolean grabbed;
    private int videoW, videoH, rotation;

    /**
     * @param box   the hero card; the video's view is added just above {@code under}
     * @param under the hero's still (kept as it is; it shows until the first frame and between moments)
     */
    public HeroClipPlayer(@NonNull FrameLayout box, @NonNull ImageView under) {
        this.box = box;
        this.under = under;
    }

    /** True while a clip is chosen (playing or paused). */
    public boolean has() {
        return file != null;
    }

    /** Play {@code clip} on a loop once {@link #resume()} allows. */
    public void play(@NonNull File clip, @Nullable Failed onFail) {
        set(Uri.fromFile(clip), new long[0], 0, onFail);
    }

    /** The same for a clip known by its link (a room's demo, carried inside the app). */
    public void play(@NonNull Uri clip, @Nullable Failed onFail) {
        set(clip, new long[0], 0, onFail);
    }

    /** Play one-second (or {@code pieceMs}) moments of {@code video}, starting at each of {@code startsMs}, as a loop. */
    public void playMoments(@NonNull Uri video, @NonNull long[] startsMs, long pieceMs, @Nullable Failed onFail) {
        set(video, startsMs.clone(), pieceMs, onFail);
    }

    private void set(@NonNull Uri f, @NonNull long[] at, long piece, @Nullable Failed onFail) {
        stop();
        file = f;
        moments = at;
        pieceMs = piece;
        failed = onFail;
        resumeItem = 0;
        resumePos = 0;
    }

    /** Nothing plays any more; the still stays. */
    public void stop() {
        release();
        file = null;
        failed = null;
        moments = new long[0];
        removeView();
    }

    /** The lobby is in front and the hero shown: build the player and play. */
    public void resume() {
        if (file == null || playing) return;
        playing = true;
        try {
            build();
        } catch (RuntimeException e) {
            Log.w(TAG, "the hero clip could not start", e);
            fail();
        }
    }

    /** The lobby went behind something: the player is released (its place is remembered). */
    public void pause() {
        if (!playing) return;
        ExoPlayer p = player;
        if (p != null) {
            resumeItem = p.getCurrentMediaItemIndex();
            resumePos = Math.max(0, p.getCurrentPosition());
        }
        release();
    }

    private void build() {
        TextureView tv = view;
        if (tv == null) {
            tv = new TextureView(box.getContext());
            tv.setAlpha(0f);
            tv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            int at = Math.max(0, box.indexOfChild(under)) + 1;
            box.addView(tv, at, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            tv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fit());
            view = tv;
        } else {
            tv.setAlpha(0f);
        }
        Context c = box.getContext();
        ExoPlayer p = new ExoPlayer.Builder(c).build();
        player = p;
        p.setTrackSelectionParameters(p.getTrackSelectionParameters().buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).build());
        p.setVolume(0f);
        p.setVideoTextureView(tv);
        p.addListener(listener);
        if (com.fadcam.BuildConfig.DEBUG && moments.length == 0) p.setVideoFrameMetadataListener(new LoopGap());
        p.setMediaItems(items(), Math.min(resumeItem, Math.max(0, moments.length - 1)), resumePos);
        p.setRepeatMode(Player.REPEAT_MODE_ALL);
        p.prepare();
        p.setPlayWhenReady(true);
    }

    @NonNull
    private List<MediaItem> items() {
        Uri u = file;
        List<MediaItem> out = new ArrayList<>();
        if (moments.length == 0) {
            out.add(MediaItem.fromUri(u));
            return out;
        }
        for (long at : moments) {
            out.add(new MediaItem.Builder().setUri(u).setClippingConfiguration(
                    new MediaItem.ClippingConfiguration.Builder()
                            .setStartPositionMs(at).setEndPositionMs(at + pieceMs).build()).build());
        }
        return out;
    }

    /** Debug builds: how long the last picture of a loop stayed before the first one came again (33 ms is no jump at all). */
    private static final class LoopGap implements androidx.media3.exoplayer.video.VideoFrameMetadataListener {
        private long lastUs = -1, lastNs, longestMs;

        @Override
        public void onVideoFrameAboutToBeRendered(long atUs, long releaseNs, @NonNull androidx.media3.common.Format format,
                @Nullable android.media.MediaFormat mediaFormat) {
            long ms = (releaseNs - lastNs) / 1_000_000;
            if (atUs < lastUs) {
                Log.i(TAG, "loop gap " + ms + " ms, longest elsewhere " + longestMs + " ms");
                longestMs = 0;
            } else if (lastUs >= 0) {
                longestMs = Math.max(longestMs, ms);
            }
            lastUs = atUs;
            lastNs = releaseNs;
        }
    }

    private final Player.Listener listener = new Player.Listener() {
        @Override
        public void onRenderedFirstFrame() {
            TextureView tv = view;
            if (tv != null && tv.getAlpha() < 1f) tv.animate().alpha(1f).setDuration(FADE_MS).start();
            scheduleGrab();
        }

        @Override
        public void onVideoSizeChanged(@NonNull VideoSize s) {
            videoW = s.width;
            videoH = Math.round(s.height / (s.pixelWidthHeightRatio > 0 ? s.pixelWidthHeightRatio : 1f));
            rotation = s.unappliedRotationDegrees;
            fit();
        }

        @Override
        public void onMediaItemTransition(@Nullable MediaItem item, int reason) {
            if (moments.length < 2) return;
            // The crossfade: the old moment's last frame lies on the still; the new one fades in over it.
            TextureView tv = view;
            if (tv != null && grabbed && grabs[grabAt] != null) {
                under.setImageBitmap(grabs[grabAt]);
                grabAt ^= 1;
                grabbed = false;
                tv.animate().cancel();
                tv.setAlpha(0f);
                tv.animate().alpha(1f).setDuration(FADE_MS).start();
            }
            scheduleGrab();
        }

        @Override
        public void onPlayerError(@NonNull PlaybackException e) {
            Log.w(TAG, "the hero clip did not play: " + e.getErrorCodeName());
            fail();
        }
    };

    /** Keep the moment's last frame just before it ends (moments only). */
    private void scheduleGrab() {
        main.removeCallbacks(grabNow);
        ExoPlayer p = player;
        if (p == null || moments.length < 2) return;
        long left = pieceMs - Math.max(0, p.getCurrentPosition()) - GRAB_BEFORE_END_MS;
        main.postDelayed(grabNow, Math.max(0, left));
    }

    private final Runnable grabNow = () -> {
        TextureView tv = view;
        if (tv == null || !tv.isAvailable() || tv.getWidth() <= 0 || tv.getHeight() <= 0) return;
        try {
            Bitmap b = grabs[grabAt];
            if (b == null || b.getWidth() != tv.getWidth() || b.getHeight() != tv.getHeight()) {
                // never recycled: the other one may be lying on the still
                b = Bitmap.createBitmap(tv.getWidth(), tv.getHeight(), Bitmap.Config.ARGB_8888);
                grabs[grabAt] = b;
            }
            tv.getBitmap(b);
            grabbed = true;
        } catch (RuntimeException | OutOfMemoryError e) {
            grabbed = false;   // no crossfade this time: a straight cut
        }
    };

    /** Fill the card with the video, centre-cropped (never stretched), turned upright when the file says so. */
    private void fit() {
        TextureView tv = view;
        if (tv == null || videoW <= 0 || videoH <= 0) return;
        float w = tv.getWidth(), h = tv.getHeight();
        if (w <= 0 || h <= 0) return;
        boolean side = rotation == 90 || rotation == 270;
        float vw = side ? videoH : videoW, vh = side ? videoW : videoH;
        float scale = Math.max(w / vw, h / vh);
        // The TextureView first stretches the frame to the view; undo that, then scale to cover.
        Matrix m = new Matrix();
        if (side) {
            m.postRotate(rotation, w / 2f, h / 2f);
            m.postScale(h / w, w / h, w / 2f, h / 2f);
        }
        m.postScale(vw * scale / w, vh * scale / h, w / 2f, h / 2f);
        tv.setTransform(m);
    }

    private void fail() {
        Failed f = failed;
        stop();
        if (f != null) f.onClipFailed();
    }

    private void release() {
        playing = false;
        main.removeCallbacks(grabNow);
        ExoPlayer p = player;
        player = null;
        if (p != null) {
            Log.i(TAG, "clip put away");
            p.removeListener(listener);
            p.release();
        }
        TextureView tv = view;
        if (tv != null) {
            tv.animate().cancel();
            tv.setAlpha(0f);
        }
    }

    private void removeView() {
        TextureView tv = view;
        view = null;
        if (tv != null) box.removeView(tv);
        grabs[0] = grabs[1] = null;   // not recycled: the still may be showing one
        grabbed = false;
        videoW = videoH = rotation = 0;
    }
}
