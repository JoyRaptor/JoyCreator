package cc.joycreator.playing;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.SeekParameters;
import androidx.media3.exoplayer.source.ClippingMediaSource;

import com.fadcam.FLog;

import cc.joycreator.film.RawFilm;

/**
 * The one player the player's screens and {@link PlayOn} share, so a film goes on without a gap when its screen is left.
 * It knows which film it has: opening the same one again changes nothing. Only ever used on the main thread.
 *
 * <p>Another app's music stops when a film really plays, not when its screen opens, and may go on when the film pauses.
 */
@OptIn(markerClass = UnstableApi.class)
public final class SharedPlayer {
    private static final String TAG = "SharedPlayer";
    private static final int STEP_MS = 10_000;
    /** A recording comes in small pieces: with less than this in hand it stops for more all the time. */
    private static final int LEAST_MS = 5_000, MOST_MS = 30_000, TO_START_MS = 1_500, TO_GO_ON_MS = 3_000;

    @Nullable private static ExoPlayer player;
    private static RawFilm raw;
    @Nullable private static Uri link;
    /** Which version of the film, and which part of it, the player has. */
    @Nullable private static String has;
    private static boolean whole;

    private SharedPlayer() {}

    @NonNull
    public static ExoPlayer of(@NonNull Context c) {
        if (player != null) return player;
        Context app = c.getApplicationContext();
        raw = new RawFilm(app);
        AudioAttributes film = new AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build();
        player = new ExoPlayer.Builder(app)
                .setAudioAttributes(film, true)              // a call, or another app's music, pauses it
                .setHandleAudioBecomingNoisy(true)           // so does pulling out the headphones
                .setLoadControl(new DefaultLoadControl.Builder()
                        .setBufferDurationsMs(LEAST_MS, MOST_MS, TO_START_MS, TO_GO_ON_MS)
                        .setPrioritizeTimeOverSizeThresholds(true).build())
                .setSeekBackIncrementMs(STEP_MS).setSeekForwardIncrementMs(STEP_MS)
                .setSeekParameters(SeekParameters.CLOSEST_SYNC)   // quick, for a finger on the bar
                .build();
        player.addListener(new Player.Listener() {
            @Override public void onPlayerError(@NonNull PlaybackException e) { FLog.e(TAG, "a film stopped with an error", e); }
        });
        return player;
    }

    /** The whole film. The same one, not changed since: it stays where it is. */
    public static void open(@Nullable Uri film) { open(film, 0, -1); }

    /** Only {@code fromMs..toMs} of it; {@code toMs} below 0: to its end. */
    public static void open(@Nullable Uri film, long fromMs, long toMs) {
        if (player == null || film == null) return;
        long from = Math.max(0, fromMs), to = toMs < 0 ? -1 : Math.max(from + 1, toMs);
        String asked = RawFilm.version(film) + "|" + from + "|" + to;
        player.setVolume(1f);
        // idle: an error stopped it, and the same film would stay black without a word
        if (asked.equals(has) && player.getMediaItemCount() > 0 && player.getPlaybackState() != Player.STATE_IDLE) {
            if (player.getPlaybackState() == Player.STATE_ENDED) player.seekTo(0);
            return;
        }
        whole = from == 0 && to < 0;
        MediaItem.Builder item = new MediaItem.Builder().setUri(film);
        if (raw.inPieces(film)) {
            player.setMediaSource(whole ? raw.source(item.build()) : new ClippingMediaSource(raw.source(item.build()),
                    from * 1000, to < 0 ? C.TIME_END_OF_SOURCE : to * 1000));
        } else {
            if (!whole) item.setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(from).setEndPositionMs(to < 0 ? C.TIME_END_OF_SOURCE : to).build());
            player.setMediaItem(item.build());
        }
        link = film;
        has = asked;
        player.prepare();
    }

    /** The film it has; null for none, or only a part of one. */
    @Nullable
    public static Uri film() { return whole ? link : null; }

    public static void jump(long ms) {
        if (player != null) player.seekTo(Math.max(0, ms));
    }
}
