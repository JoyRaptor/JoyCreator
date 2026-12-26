package cc.joycreator.portal;

import android.content.ComponentName;
import android.content.Context;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import com.fadcam.FLog;

import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * What plays on this phone, for Omniplay on the owner's own devices. The players say it themselves; nothing here asks
 * by the clock, so a silent phone does nothing. It works only while {@link PortalTextsListener} is connected (Android's
 * notification access), never starts a stopped engine, and never logs a title.
 */
final class PortalPlaying {

    private static PortalPlaying one;

    private final Context app;
    private final Handler hands;
    private final ComponentName listener;
    private final MediaSessionManager sessions;
    private final MediaSessionManager.OnActiveSessionsChangedListener changed = this::players;
    private final List<MediaController> watched = new ArrayList<>();
    private Said last;

    /** One notice to the engine. */
    static final class Said {
        final String title;
        final String artist;
        final boolean playing;
        final long position;
        final long length;
        /** When, on the phone's running clock. */
        final long at;

        Said(String title, String artist, boolean playing, long position, long length, long at) {
            this.title = title;
            this.artist = artist;
            this.playing = playing;
            this.position = position;
            this.length = length;
            this.at = at;
        }

        /** Players repeat themselves: only another title, play, pause or a jump of more than two seconds is news. */
        boolean newsAfter(Said old) {
            if (old == null) return true;
            if (!title.equals(old.title) || !artist.equals(old.artist) || playing != old.playing || length != old.length) return true;
            long due = old.position + (old.playing ? at - old.at : 0);
            return Math.abs(position - due) > 2000;
        }
    }

    /** What says the messages also lets us hear the players. Main thread. */
    static synchronized void begin(Context c) {
        if (one != null) return;
        PortalPlaying p = new PortalPlaying(c.getApplicationContext());
        if (p.sessions == null) {
            p.hands.getLooper().quit();
            return;
        }
        one = p;
        p.hands.post(p::listen);
    }

    static synchronized void end() {
        if (one == null) return;
        PortalPlaying p = one;
        one = null;
        p.hands.post(p::leave);
    }

    /** The engine has just started and knows nothing yet. Any thread. */
    static synchronized void again() {
        if (one == null) return;
        PortalPlaying p = one;
        p.hands.post(() -> {
            p.last = null;
            p.say();
        });
    }

    private PortalPlaying(Context app) {
        this.app = app;
        listener = new ComponentName(app, PortalTextsListener.class);
        sessions = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
        HandlerThread t = new HandlerThread("portal-playing");
        t.start();
        hands = new Handler(t.getLooper());
    }

    private final MediaController.Callback heard = new MediaController.Callback() {
        @Override public void onPlaybackStateChanged(PlaybackState state) {
            say();
        }

        @Override public void onMetadataChanged(MediaMetadata metadata) {
            say();
        }
    };

    private void listen() {
        try {
            sessions.addOnActiveSessionsChangedListener(changed, listener, hands);
            players(sessions.getActiveSessions(listener));
        } catch (SecurityException e) {
            FLog.w("Portal", "the players may not be heard");
        }
    }

    private void leave() {
        sessions.removeOnActiveSessionsChangedListener(changed);
        players(null);
        hands.getLooper().quitSafely();
    }

    private void players(List<MediaController> now) {
        for (MediaController c : watched) c.unregisterCallback(heard);
        watched.clear();
        if (now != null) watched.addAll(now);
        for (MediaController c : watched) c.registerCallback(heard, hands);
        say();
    }

    /** The one that plays, else the one used last: Android lists that first. */
    private MediaController front() {
        for (MediaController c : watched) {
            PlaybackState s = c.getPlaybackState();
            if (s != null && s.getState() == PlaybackState.STATE_PLAYING) return c;
        }
        return watched.isEmpty() ? null : watched.get(0);
    }

    private void say() {
        long at = SystemClock.elapsedRealtime();
        Said now = read(front(), at);
        if (!now.newsAfter(last)) return;
        last = now;
        PortalEngine engine = PortalHub.of(app).engine;
        if (!(engine instanceof RustPortalEngine)) return;
        try {
            JSONObject args = new JSONObject().put("title", now.title).put("artist", now.artist)
                    .put("playing", now.playing).put("position", now.position).put("length", now.length);
            int volume = volume();
            if (volume >= 0) args.put("volume", volume);
            ((RustPortalEngine) engine).commandIfRunning(
                    new JSONObject().put("cmd", "playing_is").put("args", args).toString());
        } catch (JSONException e) {
            FLog.w("Portal", "what plays could not be passed on");
        }
    }

    private static Said read(MediaController c, long at) {
        MediaMetadata m = c == null ? null : c.getMetadata();
        PlaybackState s = c == null ? null : c.getPlaybackState();
        String title = m == null ? "" : text(m, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        if (title.isEmpty()) return new Said("", "", false, 0, 0, at);
        boolean playing = s != null && s.getState() == PlaybackState.STATE_PLAYING;
        long position = s == null ? 0 : Math.max(0, s.getPosition());
        if (playing && s.getLastPositionUpdateTime() > 0) {
            position += (long) ((at - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        }
        return new Said(title, text(m, MediaMetadata.METADATA_KEY_ARTIST, MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
                playing, Math.max(0, position), Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION)), at);
    }

    private static String text(MediaMetadata m, String key, String other) {
        CharSequence t = m.getText(key);
        if (t == null || t.length() == 0) t = m.getText(other);
        return t == null ? "" : t.toString();
    }

    private int volume() {
        AudioManager a = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        int most = a == null ? 0 : a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        return most <= 0 ? -1 : Math.round(a.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / most);
    }
}
