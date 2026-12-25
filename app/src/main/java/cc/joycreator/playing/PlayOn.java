package cc.joycreator.playing;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.support.v4.media.MediaMetadataCompat;
import android.support.v4.media.session.MediaSessionCompat;
import android.support.v4.media.session.PlaybackStateCompat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import androidx.media.app.NotificationCompat.MediaStyle;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.playback.PlayerHolder;
import com.fadcam.ui.player.PlayerRule;

/**
 * A film or sound that goes on when its player is left: a notice with its name, how far it is, and the buttons, which
 * a headset and the lock screen work too.
 *
 * <p>The player that plays is the one the screen had ({@link PlayerHolder}); nothing is loaded anew, so an edited film
 * goes on edited and the sound has no gap. A tap on the notice brings that same screen back. The place is kept as it
 * plays, so it opens there next time, also after the sleep timer. Only ever used on the main thread.
 */
public final class PlayOn extends Service {

    private static final String TAG = "PlayOn", CHANNEL = "play_on";
    private static final String BACK = "back", TOGGLE = "toggle", FORWARD = "forward", END = "end";
    private static final int NOTICE = 6001;
    private static final long KEEP_EVERY_MS = 5_000;

    /** What plays on; null when nothing does. */
    private static final class Film {
        String link, name;
        @Nullable String file;
        Intent screen;
        long stopsAtMs;
    }

    @Nullable private static Film film;
    @Nullable private static PlayOn here;

    private final Handler main = new Handler(Looper.getMainLooper());
    @Nullable private ExoPlayer player;
    @Nullable private MediaSessionCompat session;

    /**
     * The screen is being left and its film goes on.
     *
     * @param name      what the notice calls it
     * @param file      its file's name, under which its place is kept beside the link
     * @param stopsAtMs when it stops by itself; 0: after as long as the settings say, or never
     */
    public static boolean start(@NonNull Activity screen, @NonNull Uri link, @NonNull String name, @Nullable String file, long stopsAtMs) {
        Film f = new Film();
        f.link = link.toString();
        f.name = name;
        f.file = file;
        f.screen = new Intent(screen.getIntent()).setComponent(screen.getComponentName())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int after = SharedPreferencesManager.getInstance(screen).getBackgroundPlaybackTimerSeconds();
        f.stopsAtMs = stopsAtMs > 0 ? stopsAtMs : after > 0 ? System.currentTimeMillis() + after * 1000L : 0;
        film = f;
        try {
            ContextCompat.startForegroundService(screen, new Intent(screen, PlayOn.class));
            return true;
        } catch (RuntimeException e) {                       // Android does not let us just now
            FLog.w(TAG, "does not go on behind", e);
            film = null;
            return false;
        }
    }

    /** The screen is back and has the film again: the notice goes, the film does not stop. */
    public static void backOnScreen() {
        film = null;
        if (here != null) here.leave();
    }

    /** The film's screen is gone, or another film takes over: silence. */
    public static void stop() {
        if (film == null) return;
        if (here != null && here.player != null) here.player.pause();
        backOnScreen();
    }

    private final Player.Listener listen = new Player.Listener() {
        @Override public void onEvents(@NonNull Player p, @NonNull Player.Events events) {
            if (film == null) return;
            if (p.getPlaybackState() == Player.STATE_ENDED) {
                FLog.i(TAG, "played to its end");
                end();
            } else if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                    Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_TIMELINE_CHANGED)) {
                keepPlace();
                show();
            }
        }
    };

    private final Runnable keeper = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying()) keepPlace();
            main.postDelayed(this, KEEP_EVERY_MS);
        }
    };

    private final Runnable timeUp = () -> {
        FLog.i(TAG, "the sleep timer ends it");
        end();
    };

    @Override public void onCreate() {
        super.onCreate();
        here = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            NotificationChannel c = new NotificationChannel(CHANNEL, getString(R.string.play_on_channel), NotificationManager.IMPORTANCE_LOW);
            c.setShowBadge(false);
            nm.createNotificationChannel(c);
            nm.deleteNotificationChannel("playback_channel_v2");     // the one before this, which was only in English
        }
        session = new MediaSessionCompat(this, TAG);
        session.setCallback(new MediaSessionCompat.Callback() {
            @Override public void onPlay() { act(TOGGLE, true); }
            @Override public void onPause() { act(TOGGLE, false); }
            @Override public void onRewind() { act(BACK, false); }
            @Override public void onFastForward() { act(FORWARD, false); }
            @Override public void onSkipToPrevious() { act(BACK, false); }
            @Override public void onSkipToNext() { act(FORWARD, false); }
            @Override public void onStop() { end(); }
            @Override public void onSeekTo(long at) { if (player != null) player.seekTo(at); }
        }, main);
    }

    @Override public int onStartCommand(@Nullable Intent i, int flags, int id) {
        // First of all, on every start: Android closes an app that does not answer.
        try {
            Notification n = notice();
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) startForeground(NOTICE, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else startForeground(NOTICE, n);
        } catch (RuntimeException e) {
            FLog.w(TAG, "startForeground refused", e);
        }
        if (film == null) {                                  // the screen was back before we came
            leave();
            return START_NOT_STICKY;
        }
        String what = i == null ? null : i.getAction();
        if (what == null) take();
        else if (what.equals(END)) end();
        else act(what, player != null && !player.getPlayWhenReady());
        return START_NOT_STICKY;
    }

    private void take() {
        ExoPlayer p = PlayerHolder.getInstance().getOrCreate(this);
        if (player != p) {
            if (player != null) player.removeListener(listen);
            player = p;
            p.addListener(listen);
        }
        p.setAudioAttributes(p.getAudioAttributes(), true);  // a call, or another app's music, pauses it
        p.setHandleAudioBecomingNoisy(true);                 // so does pulling out the headphones
        p.setWakeMode(C.WAKE_MODE_LOCAL);                    // or it falls asleep with the screen
        main.removeCallbacks(keeper);
        main.postDelayed(keeper, KEEP_EVERY_MS);
        main.removeCallbacks(timeUp);
        if (film != null && film.stopsAtMs > 0) main.postDelayed(timeUp, Math.max(0, film.stopsAtMs - System.currentTimeMillis()));
        if (session != null) session.setActive(true);
        show();
    }

    private void act(@NonNull String what, boolean play) {
        if (player == null) return;
        long step = seconds() * 1000L, far = player.getDuration();
        switch (what) {
            case TOGGLE:
                player.setPlayWhenReady(play);
                break;
            case BACK:
                player.seekTo(Math.max(0, player.getCurrentPosition() - step));
                break;
            case FORWARD:
                long to = player.getCurrentPosition() + step;
                player.seekTo(far > 0 ? Math.min(far, to) : to);
                break;
            default:
        }
    }

    private int seconds() {
        return Math.max(1, SharedPreferencesManager.getInstance(this).getPlayerSeekSeconds());
    }

    /** Stops where it is; the place stays, so the film opens there. */
    private void end() {
        keepPlace();
        stop();
    }

    private void leave() {
        main.removeCallbacksAndMessages(null);
        if (player != null) {
            player.removeListener(listen);
            player.setWakeMode(C.WAKE_MODE_NONE);
        }
        player = null;
        if (session != null) session.setActive(false);
        stopForeground(true);
        stopSelf();
    }

    @Override public void onDestroy() {
        if (player != null) {
            keepPlace();
            player.pause();
            leave();
        }
        if (session != null) session.release();
        session = null;
        if (here == this) here = null;
        super.onDestroy();
    }

    private void keepPlace() {
        Film f = film;
        if (f == null || player == null) return;
        long at = player.getPlaybackState() == Player.STATE_ENDED ? 0 : PlayerRule.placeToSave(player.getCurrentPosition(), player.getDuration());
        SharedPreferencesManager prefs = SharedPreferencesManager.getInstance(this);
        prefs.setSavedPlaybackPositionMs(f.link, at);
        if (f.file != null) prefs.setSavedPlaybackPositionMsByFilename(f.file, at);
    }

    // ---- the notice

    private void show() {
        if (session == null || player == null || film == null) return;
        long far = player.getDuration();
        session.setMetadata(new MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, film.name)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, far > 0 ? far : -1).build());
        boolean on = player.getPlayWhenReady();
        session.setPlaybackState(new PlaybackStateCompat.Builder()
                .setActions(PlaybackStateCompat.ACTION_PLAY | PlaybackStateCompat.ACTION_PAUSE | PlaybackStateCompat.ACTION_PLAY_PAUSE
                        | PlaybackStateCompat.ACTION_REWIND | PlaybackStateCompat.ACTION_FAST_FORWARD | PlaybackStateCompat.ACTION_STOP
                        | PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS | PlaybackStateCompat.ACTION_SKIP_TO_NEXT | PlaybackStateCompat.ACTION_SEEK_TO)
                .setState(on ? PlaybackStateCompat.STATE_PLAYING : PlaybackStateCompat.STATE_PAUSED, player.getCurrentPosition(),
                        on ? player.getPlaybackParameters().speed : 0).build());
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null) nm.notify(NOTICE, notice());
    }

    @NonNull private Notification notice() {
        boolean on = player == null || player.getPlayWhenReady();
        Film f = film;
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat_notification)
                .setContentTitle(f == null ? getString(R.string.app_name) : f.name)
                .setOngoing(on).setOnlyAlertOnce(true).setSilent(true).setShowWhen(false)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .addAction(R.drawable.ic_fast_rewind_24, getString(R.string.player_skip_back, seconds()), to(BACK))
                .addAction(on ? R.drawable.ic_pause_24 : R.drawable.ic_play_arrow_24, getString(on ? R.string.player_pause : R.string.player_play), to(TOGGLE))
                .addAction(R.drawable.ic_fast_forward_24, getString(R.string.player_skip_forward, seconds()), to(FORWARD))
                .setDeleteIntent(to(END));
        if (f != null) {
            b.setContentIntent(PendingIntent.getActivity(this, 0, f.screen, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
            if (f.stopsAtMs > 0) b.setContentText(getString(R.string.play_on_until,
                    android.text.format.DateFormat.getTimeFormat(this).format(new java.util.Date(f.stopsAtMs))));
        }
        MediaStyle style = new MediaStyle().setShowActionsInCompactView(0, 1, 2);
        if (session != null) style.setMediaSession(session.getSessionToken());
        return b.setStyle(style).build();
    }

    @NonNull private PendingIntent to(@NonNull String what) {
        return PendingIntent.getService(this, 0, new Intent(this, PlayOn.class).setAction(what),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Nullable @Override public IBinder onBind(Intent i) {
        return null;
    }
}
