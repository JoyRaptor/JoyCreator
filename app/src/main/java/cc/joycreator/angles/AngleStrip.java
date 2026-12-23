package cc.joycreator.angles;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.ui.AspectRatioFrameLayout;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.ui.dialogkit.JoyToast;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.layers.LayerTrackDef;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Every angle of a take side by side over Studio's picture (FLD-e, pick G4): tap one and the film cuts to it at the
 * playhead. It shows whenever the project holds a take from two phones or more.
 *
 * <p>While the film plays, a cut must not make it stumble. Changing the film rebuilds Studio's player, which takes a
 * moment, so a cut made while playing is only noted: the tapped angle's own player stands in as the big picture, the
 * film's clock and sound run on untouched, and the noted cuts go into the film when it pauses, each as its own undo.
 */
public final class AngleStrip extends LinearLayout {

    private static final String TAG = "AngleStrip";
    /** Older phones manage three films at once (measured on the Note 9): Studio's own and two of these. */
    private static final int LIVE = Build.VERSION.SDK_INT >= 31 ? 4 : 2;
    private static final int TALLEST_DP = 74, GAP_DP = 6;
    /** Further off than this the angle jumps to its place; closer, it catches up by running a touch faster or slower. */
    private static final long JUMP_MS = 250, CLOSE_MS = 25, LOOK_AGAIN_MS = 80;

    /** A cut waiting for the film to pause. */
    public static final class Cut {
        public final long atMs;
        @NonNull public final String layerId;

        Cut(long atMs, @NonNull String layerId) {
            this.atMs = atMs;
            this.layerId = layerId;
        }
    }

    public interface Host {
        /** Put these cuts in the film, in this order, each as one undo step. */
        void onCuts(@NonNull List<Cut> cuts, boolean playOn);

        /** Studio's own player has drawn a picture since it last jumped or took another film in. */
        boolean filmDrawn();
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final List<Tile> tiles = new ArrayList<>();
    private final List<Cut> noted = new ArrayList<>();
    @Nullable private Host host;
    @Nullable private Timeline tl;
    @Nullable private String takeId;
    @Nullable private Stage stage;
    private ExecutorService stills;
    private long headMs, headAt;
    private boolean playing, filmComing, cutting;
    private String shape = "";

    public AngleStrip(Context c, @Nullable AttributeSet a) {
        super(c, a);
        setOrientation(HORIZONTAL);
        setGravity(Gravity.CENTER);
        setBackgroundColor(Studio.SURFACE);
        setPadding(dp(GAP_DP), dp(5), dp(GAP_DP), dp(5));
        setVisibility(GONE);
    }

    /** @param over Studio's picture; the stand-in goes right above {@code picture} in it */
    public void attach(@NonNull Host h, @NonNull FrameLayout over, @NonNull View picture) {
        host = h;
        stage = new Stage(getContext());
        over.addView(stage, over.indexOfChild(picture) + 1, new FrameLayout.LayoutParams(-1, -1));
    }

    /** The timeline changed, or another project opened. */
    public void setTimeline(@NonNull Timeline t) {
        tl = t;
        String take = null;
        List<Angles.Lane> lanes = new ArrayList<>();
        for (Clip c : t.getClips()) {
            if (c.getTakeId() == null || c.getTakeId().equals(take)) continue;
            List<Angles.Lane> l = Angles.lanes(t, c.getTakeId());
            if (l.size() >= 2) {
                take = c.getTakeId();
                lanes = l;
                break;
            }
        }
        StringBuilder now = new StringBuilder(String.valueOf(take));
        for (Angles.Lane l : lanes) now.append(' ').append(l.layerId).append(nameOf(l.layerId));
        takeId = take;
        if (!now.toString().equals(shape)) {
            shape = now.toString();
            release();
            removeAllViews();
            tiles.clear();
            for (Angles.Lane l : lanes) {
                Tile tile = new Tile(l.layerId, nameOf(l.layerId), tiles.size() < LIVE);
                LayoutParams lp = new LayoutParams(0, -2, 1f);
                if (!tiles.isEmpty()) lp.setMarginStart(dp(GAP_DP));
                addView(tile, lp);
                tiles.add(tile);
            }
        }
        setVisibility(tiles.isEmpty() ? GONE : VISIBLE);
        if (!tiles.isEmpty()) follow();
    }

    /** The playhead moved, or play and pause changed. */
    public void setPlayheadMs(long ms, boolean isPlaying) {
        if (tiles.isEmpty()) return;
        boolean stopped = playing && !isPlaying;
        headMs = ms;
        headAt = SystemClock.uptimeMillis();
        playing = isPlaying;
        follow();
        if (stopped) main.post(this::settle);        // after Studio has finished pausing
    }

    /** Undo while cuts still wait: take the last one back. False when none waits. */
    public boolean takeBack() {
        if (noted.isEmpty()) return false;
        noted.remove(noted.size() - 1);
        follow();
        return true;
    }

    /** Let go of every player: an export, or Studio leaving the screen, needs them. They come back by themselves. */
    public void release() {
        for (Tile t : tiles) t.release();
        if (stage != null) stage.show(null);
        if (stills != null) stills.shutdownNow();
        stills = null;
    }

    /** Put the noted cuts in the film now (it paused, or Studio is about to save or leave). */
    public void settle() {
        if (noted.isEmpty() || playing || host == null) return;
        List<Cut> all = new ArrayList<>(noted);
        noted.clear();
        filmComing = stage != null && stage.shown != null;
        // While the cuts go in, the pieces change before the player does: its last picture is still the OLD film's, often
        // just redrawn by the pause itself. Nobody asks "has the new film drawn?" until the player has been given it, or
        // the stand-in left at once and the picture was black for as long as the new film took (12-23).
        cutting = true;
        try {
            host.onCuts(all, false);
        } finally {
            cutting = false;
        }
        follow();
    }

    // ---- what shows ----

    private void tapped(Tile t) {
        Angles.Showing now = showing(head());
        if (now == null || host == null) return;
        if (t.layerId.equals(current(head(), now))) return;
        Angles.Lane lane = lane(t.layerId);
        if (lane == null || lane.at(now.takeMs) == null) {
            JoyToast.makeText(getContext(), getContext().getString(R.string.angle_not_filming, t.name), JoyToast.LENGTH_SHORT).show();
            return;
        }
        Cut cut = new Cut(head(), t.layerId);
        if (playing && t.player != null && t.drawn) {
            noted.add(cut);
            follow();
        } else {
            List<Cut> all = new ArrayList<>(noted);
            noted.clear();
            all.add(cut);
            host.onCuts(all, playing);
            follow();
        }
    }

    /** Where the film is this instant: the last report plus the time since. */
    private long head() {
        return playing ? headMs + Math.min(200, SystemClock.uptimeMillis() - headAt) : headMs;
    }

    /** Bring every tile, the marks and the stand-in to the playhead. */
    private void follow() {
        if (tl == null || cutting) return;
        Angles.Showing now = showing(headMs);
        String on = now == null ? null : current(headMs, now);
        int i = piece(headMs);
        float speed = i < 0 ? 1f : Math.max(0.1f, tl.getClip(i).getSpeedMultiplier());
        Tile standIn = null;
        for (Tile t : tiles) {
            boolean isOn = t.layerId.equals(on);
            t.mark(isOn);
            Angles.Lane lane = now == null ? null : lane(t.layerId);
            t.go(lane == null ? null : lane.at(now.takeMs), now == null ? 0 : now.takeMs, speed);
            if (isOn && now != null && !on.equals(now.lane.layerId) && t.player != null) standIn = t;
        }
        // Just after a pause the stand-in keeps the picture until Studio's player has really drawn the new film,
        // however long this phone needs for it.
        if (filmComing && (playing || host == null || host.filmDrawn())) filmComing = false;
        boolean keep = filmComing && stage != null && stage.shown != null && stage.shown.layerId.equals(on);
        if (keep) {
            main.removeCallbacks(lookAgain);
            main.postDelayed(lookAgain, LOOK_AGAIN_MS);
        }
        if (stage != null && !keep) stage.show(standIn);
    }

    @Nullable
    private Angles.Showing showing(long ms) {
        int i = piece(ms);
        if (i < 0 || tl == null || takeId == null) return null;
        Clip c = tl.getClip(i);
        if (!takeId.equals(c.getTakeId())) return null;
        return Angles.showing(tl, c, c.getInPointMs() + PreviewClock.mediaSpan(c.getSpeedMultiplier(), ms - tl.getClipStartMs(i)));
    }

    /** The angle on at a moment: the last cut noted before it in the same piece, else what the film shows. */
    private String current(long ms, Angles.Showing now) {
        int i = piece(ms);
        String on = now.lane.layerId;
        long best = -1;
        for (Cut c : noted) {
            if (c.atMs <= ms && c.atMs >= best && piece(c.atMs) == i) {
                Angles.Lane l = lane(c.layerId);
                if (l == null || l.at(now.takeMs) == null) continue;
                best = c.atMs;
                on = c.layerId;
            }
        }
        return on;
    }

    private int piece(long ms) {
        return tl == null ? -1 : indexAt(tl, ms);
    }

    private final Runnable lookAgain = this::follow;

    /** The film's piece at a moment, or -1. A moment exactly on a cut belongs to the later piece. */
    public static int indexAt(@NonNull Timeline tl, long ms) {
        for (int i = tl.getClipCount() - 1; i >= 0; i--) if (ms >= tl.getClipStartMs(i)) return i;
        return -1;
    }

    @Nullable
    private Angles.Lane lane(String layerId) {
        if (tl == null) return null;
        for (Angles.Lane l : Angles.lanes(tl, takeId)) if (l.layerId.equals(layerId)) return l;
        return null;
    }

    private String nameOf(String layerId) {
        if (tl != null) for (LayerTrackDef d : tl.getExtraLayerTracks()) if (d.getId().equals(layerId)) return d.getName();
        return "";
    }

    @Override
    protected void onDetachedFromWindow() {
        release();
        main.removeCallbacksAndMessages(null);
        super.onDetachedFromWindow();
    }

    private int dp(float v) {
        return SheetKit.dp(getContext(), v);
    }

    /** The stand-in: the tapped angle, big, over the film's own picture. */
    private static final class Stage extends FrameLayout {
        private final AspectRatioFrameLayout fit;
        private final TextureView view;
        @Nullable private Tile shown;

        Stage(Context c) {
            super(c);
            setBackgroundColor(Color.BLACK);
            setClickable(false);
            fit = new AspectRatioFrameLayout(c);
            view = new TextureView(c);
            fit.addView(view, new LayoutParams(-1, -1));
            addView(fit, new LayoutParams(-1, -1, Gravity.CENTER));
            setVisibility(GONE);
        }

        void show(@Nullable Tile t) {
            if (t == shown) return;
            Tile was = shown;
            shown = t;
            // All but clear until its own first picture is in it, so it never covers the film with black: a view that
            // is GONE or fully clear might get nothing to draw on.
            setAlpha(0.01f);
            if (was != null) was.drawOn(was.view);
            if (t != null) {
                fit.setAspectRatio(t.aspect);
                t.drawOn(view);
            }
            setVisibility(t == null ? GONE : VISIBLE);
        }

        /** This angle's player has put a picture on the surface it was last given. */
        void drew(Tile t) {
            if (t == shown) setAlpha(1f);
        }
    }

    /** One angle: its own small player, or a still now and then where the phone cannot run more. */
    private final class Tile extends FrameLayout {
        final String layerId, name;
        final TextureView view;
        private final AspectRatioFrameLayout fill;
        private final ImageView still;
        private final TextView label;
        private final GradientDrawable ring = new GradientDrawable();
        private final boolean live;
        @Nullable ExoPlayer player;
        boolean drawn, broken;
        float aspect = 16f / 9f;
        @Nullable private Uri loaded, stillOf;
        private long asked = -1, stillAt = -1;
        private boolean stillBusy;

        Tile(String layerId, String name, boolean live) {
            super(AngleStrip.this.getContext());
            this.layerId = layerId;
            this.name = name;
            this.live = live;
            Context c = getContext();
            setBackgroundColor(Color.BLACK);
            setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(8));
                }
            });
            fill = new AspectRatioFrameLayout(c);
            fill.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_ZOOM);
            fill.setAspectRatio(aspect);
            view = new TextureView(c);
            fill.addView(view, new LayoutParams(-1, -1));
            addView(fill, new LayoutParams(-1, -1, Gravity.CENTER));
            still = new ImageView(c);
            still.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(still, new LayoutParams(-1, -1));
            label = new TextView(c);
            label.setText(name);
            label.setTextSize(10);
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setTypeface(Typeface.DEFAULT_BOLD);
            label.setPadding(dp(6), dp(2), dp(6), dp(2));
            LayoutParams ll = new LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.START);
            ll.setMargins(dp(4), 0, dp(4), dp(4));
            addView(label, ll);
            ring.setCornerRadius(dp(8));
            setForeground(ring);
            SheetKit.label(this, c.getString(R.string.angle_cut_to, name));
            setOnClickListener(v -> tapped(this));
            mark(false);
        }

        @Override
        protected void onMeasure(int w, int h) {
            int width = MeasureSpec.getSize(w);
            super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.min(dp(TALLEST_DP), width * 9 / 16), MeasureSpec.EXACTLY));
        }

        void mark(boolean on) {
            if (isSelected() == on && label.getBackground() != null) return;
            setSelected(on);
            ring.setStroke(on ? dp(2) : 0, Studio.ARMED);
            GradientDrawable chip = new GradientDrawable();
            chip.setCornerRadius(dp(99));
            chip.setColor(on ? Studio.ARMED : 0x8C000000);
            label.setBackground(chip);
            label.setTextColor(on ? Studio.GROUND : Studio.INK);
        }

        /** Show this moment of the take; null when this phone was not filming then. */
        void go(@Nullable Clip clip, long takeMs, float speed) {
            setAlpha(clip == null ? 0.35f : 1f);
            if (clip == null) {
                if (player != null) player.pause();
                return;
            }
            long want = clip.overlaySourceMsAt(takeMs);
            if (!live || broken) {
                still(clip.getSourceUri(), want);
                return;
            }
            if (player == null && !start()) return;
            if (!clip.getSourceUri().equals(loaded)) {
                loaded = clip.getSourceUri();
                asked = -1;
                player.setMediaItem(MediaItem.fromUri(loaded), want);
                player.prepare();
            }
            if (!playing) {
                if (player.getPlayWhenReady()) player.pause();
                if (want != asked && player.getPlaybackState() != Player.STATE_BUFFERING) {
                    asked = want;
                    player.seekTo(want);
                } else if (want != asked) {
                    main.removeCallbacks(again);
                    main.postDelayed(again, 60);          // it is still on the last one: ask once that has landed
                }
                return;
            }
            asked = -1;
            long off = player.getCurrentPosition() - want;
            if (!player.getPlayWhenReady()) {
                player.seekTo(want);
                player.play();
                off = 0;
            } else if (Math.abs(off) > JUMP_MS && player.getPlaybackState() == Player.STATE_READY) {
                player.seekTo(want + 60);                 // where it will be once the jump is done
                off = 0;
            }
            float pace = Math.abs(off) < CLOSE_MS ? speed : off > 0 ? speed * 0.94f : speed * 1.06f;
            if (Math.abs(player.getPlaybackParameters().speed - pace) > 0.001f) player.setPlaybackParameters(new PlaybackParameters(pace));
        }

        private final Runnable again = AngleStrip.this::follow;

        private boolean start() {
            try {
                player = new ExoPlayer.Builder(getContext()).build();
            } catch (RuntimeException e) {
                broken = true;
                return false;
            }
            player.setVolume(0f);
            player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, true).build());
            player.setSeekParameters(SeekParameters.EXACT);
            player.setVideoTextureView(view);
            player.addListener(new Player.Listener() {
                @Override
                public void onVideoSizeChanged(@NonNull VideoSize s) {
                    if (s.width <= 0 || s.height <= 0) return;
                    aspect = s.width * s.pixelWidthHeightRatio / s.height;
                    fill.setAspectRatio(aspect);
                }

                @Override
                public void onRenderedFirstFrame() {
                    drawn = true;
                    still.setImageDrawable(null);
                    if (stage != null) stage.drew(Tile.this);
                }

                @Override
                public void onPlayerError(@NonNull PlaybackException e) {
                    // No decoder left for this one, most likely: it carries on with stills.
                    FLog.w(TAG, "an angle's player stopped (" + e.getErrorCodeName() + "): stills from here");
                    broken = true;
                    main.post(() -> {
                        release();
                        follow();
                    });
                }
            });
            return true;
        }

        void drawOn(TextureView to) {
            if (player != null) player.setVideoTextureView(to);
        }

        void release() {
            if (stage != null && stage.shown == this) stage.show(null);
            ExoPlayer p = player;
            player = null;
            loaded = null;
            drawn = false;
            asked = -1;
            if (p != null) p.release();
        }

        private void still(Uri u, long ms) {
            long step = playing ? 1000 : 120;
            if (stillBusy || (u.equals(stillOf) && Math.abs(ms - stillAt) < step)) return;
            stillBusy = true;
            stillOf = u;
            stillAt = ms;
            if (stills == null) stills = Executors.newSingleThreadExecutor();
            int size = dp(160);
            Context app = getContext().getApplicationContext();
            stills.execute(() -> {
                Bitmap b = frame(app, u, ms, size);
                main.post(() -> {
                    stillBusy = false;
                    if (b != null) still.setImageBitmap(b);
                    if (!playing) follow();
                });
            });
        }
    }

    @Nullable
    private static Bitmap frame(Context c, Uri u, long ms, int size) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(c, u);
            if (Build.VERSION.SDK_INT >= 27) {
                return r.getScaledFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, size, size);
            }
            return r.getFrameAtTime(ms * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
        } catch (RuntimeException e) {
            return null;
        } finally {
            try {
                r.release();
            } catch (Exception ignored) {
                // nothing left to let go of
            }
        }
    }
}
