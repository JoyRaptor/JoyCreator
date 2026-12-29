package com.fadcam.ui.player;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import cc.joycreator.playing.SharedPlayer;

import com.fadcam.FLog;
import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import cc.joycreator.sound.SoundBar;
import com.fadcam.ui.faditor.ai.RoomChat;
import com.fadcam.ui.library.LibraryItem;

/**
 * Joy Creator's own video player (REB-REC; the owner's picks 12-10, "mixed · K2 B3 C2 D1 E2 F1 G1 H1 I1 J2", with
 * the ⋮ sheet folded into Joybot's chat). A soft shade, no top bar (swipe down from the top, or Back, closes), the
 * sound-wave seek bar, one big play with skips, hold for quick speed, every old gesture, resume with "Start over",
 * and Joybot lower left whenever the controls show: his chat holds share, Studio, frame, details, Recently deleted,
 * screen-off play, the sleep timer and the speeds ({@link PlayerHands}, {@link PlayerVideo}).
 *
 * <p>It plays through the same shared player as the classic one ({@link SharedPlayer}: fMP4 recordings keep their
 * seeking) and saves where you were in the same place, so the two players and the Library agree. The classic player
 * stays selectable in Settings &gt; Video player.
 */
public class PlayerActivity extends AppCompatActivity implements PlayerTouch.Host, RoomChat.Room {

    private static final String TAG = "PlayerActivity";
    /** The player screen that holds the shared player now; a closing older one must leave it alone. */
    @androidx.annotation.Nullable private static PlayerActivity holder;
    /** The Library's resume marks listen for this (the same broadcast the classic player sends). */
    static final String ACTION_POSITION = "com.fadcam.ACTION_PLAYBACK_POSITION_UPDATED";
    private static final long START_OVER_MS = 5_000L;
    private static final long SAVE_EVERY_MS = 5_000L;
    private static final long TICK_MS = 250L;

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferencesManager prefs;
    private ExoPlayer player;
    private PlayerView picture;
    private View controls;
    private TextView play, time, length, startOver, readout;
    private SoundBar wave;
    private ImageView joybot;
    private AudioManager audio;
    private RoomChat chat;
    private PlayerVideo video;
    private PlayerEdits edits;
    private PlayerEditStrip strip;

    Uri uri;
    LibraryItem item;
    /** The speed chosen in the chat (holding the picture plays faster only while held). */
    float speed = 1f;
    private boolean controlsShown = true;
    /** Videos start without sound (Settings, Video player); one tap on the button beside Joybot gives it back. */
    private boolean silent;
    /** Every jump lands where it was asked, not on the nearest key frame (PLAY-g1, g2). */
    private PlayerSeek seek;
    /** The finger on the bar. */
    @Nullable private FineScrub scrub;
    private float zoom = 1f, panX, panY;
    private long slideFromMs;
    private int slideFromVolume;
    private float slideFromBrightness = -1f;

    private final Player.Listener listen = new Player.Listener() {
        @Override public void onIsPlayingChanged(boolean playing) {
            if (seek.dragging()) return;             // it only waits for the finger
            play.setText(playing ? "pause" : "play_arrow");
            play.setContentDescription(getString(playing ? R.string.player_pause : R.string.player_play));
            androidx.appcompat.widget.TooltipCompat.setTooltipText(play, play.getContentDescription());
            if (playing && prefs.isPlayerKeepScreenOn()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            if (!playing) showControls(false);        // paused: controls and Joybot stay
            else scheduleHide();
        }

        @Override public void onTracksChanged(@NonNull androidx.media3.common.Tracks tracks) {
            if (strip != null) strip.refresh();       // a clip without sound isn't offered the sound tools
        }

        @Override public void onPlaybackStateChanged(int state) {
            if (state == Player.STATE_ENDED) {
                FLog.i(TAG, "reached the end: remembers the top");
                savePosition(0L);
                showControls(false);
            }
            tick();
        }

        @Override public void onPlayerError(@NonNull androidx.media3.common.PlaybackException error) {
            // A file that will not play: say so and keep the controls, never a silent black screen with "Pause".
            play.setText("play_arrow");
            play.setContentDescription(getString(R.string.player_play));
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            main.removeCallbacks(hideReadout);
            readout.setText(item.isAudio() ? R.string.player_cannot_play_sound : R.string.player_cannot_play);
            fade(readout, true);
            showControls(false);
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            tick();
            main.postDelayed(this, TICK_MS);
        }
    };

    private final Runnable saver = new Runnable() {
        @Override public void run() {
            if (player != null && player.isPlaying()) savePosition(player.getCurrentPosition());
            main.postDelayed(this, SAVE_EVERY_MS);
        }
    };

    private final Runnable hide = () -> {
        if (player != null && player.isPlaying() && !seek.dragging() && (chat == null || !chat.isOpen())) hideControls();
    };

    private final Runnable hideStartOver = () -> fade(startOver, false);
    private final Runnable hideReadout = () -> fade(readout, false);

    /** Only to look at, such as a film in the Trash: no Joybot, whose edits and moves are for films one keeps. */
    public static final String EXTRA_ONLY_LOOK = "only_look";

    /** Opens the player on a Library card (the card goes with it, for the Library's own actions). */
    public static void open(@NonNull Context c, @NonNull LibraryItem it, @NonNull Uri uri) {
        PlayerSubject.hand(it);
        Intent i = new Intent(c, PlayerActivity.class).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        if (it.captureCategory != null) i.putExtra("item_category", it.captureCategory);
        i.putExtra("item_display_name", it.fileName != null ? it.fileName : it.name);
        c.startActivity(i);
    }

    @Override
    protected void onCreate(@Nullable Bundle state) {
        super.onCreate(state);
        uri = getIntent().getData();
        if (uri == null) { finish(); return; }
        setContentView(R.layout.activity_player);
        prefs = SharedPreferencesManager.getInstance(this);
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        item = PlayerSubject.take(uri, getIntent().getStringExtra("item_display_name"),
                getIntent().getStringExtra("item_category"), getIntent().getType());
        immersive();

        picture = findViewById(R.id.player_picture);
        controls = findViewById(R.id.player_controls);
        play = findViewById(R.id.player_play);
        time = findViewById(R.id.player_time);
        length = findViewById(R.id.player_length);
        startOver = findViewById(R.id.player_start_over);
        readout = findViewById(R.id.player_readout);
        wave = findViewById(R.id.player_wave_view);
        wave.setPlain(!prefs.isAudioWaveformEnabled());
        joybot = findViewById(R.id.player_joybot);
        if (getIntent().getBooleanExtra(EXTRA_ONLY_LOOK, false)) joybot.setVisibility(View.GONE);
        ((TextView) findViewById(R.id.player_title)).setText(item.name);
        if (item.isAudio()) PlayerSound.dress(this);   // LIB-v3: a sound plays here too, never Android's chooser

        chat = new RoomChat(this, this);
        video = new PlayerVideo(this);
        edits = new PlayerEdits(this);
        wireButtons();
        strip = new PlayerEditStrip(this);
        findViewById(R.id.player_touch).setOnTouchListener(new PlayerTouch(this, this));

        holder = this;
        player = SharedPlayer.of(this);
        picture.setPlayer(player);
        seek = new PlayerSeek(player);
        player.addListener(listen);
        SharedPlayer.open(uri);
        speed = prefs.sharedPreferences.getFloat("pref_default_playback_speed", 1f);
        player.setPlaybackParameters(new PlaybackParameters(speed));
        silent = prefs.isPlaybackMuted();
        sound();

        long at = getIntent().getLongExtra(com.fadcam.forensics.ui.ForensicsEventsFragment.EXTRA_OPEN_AT_MS, -1L);
        if (at < 0) {
            long saved = prefs.getSavedPlaybackPositionMsWithFilenameFallback(uri.toString(), item.fileName);
            at = PlayerRule.resumeAt(saved, item.durationMs);
            FLog.i(TAG, "remembered place " + saved + " ms of " + item.durationMs + " ms: opens at " + at + " ms");
            if (at > 0) {                                     // owner's pick I1: carry on, with a way back
                startOver.setVisibility(View.VISIBLE);
                startOver.setAlpha(1f);
                main.postDelayed(hideStartOver, START_OVER_MS);
                FLog.i(TAG, "carries on at " + at + " ms, with Start over");
            }
        }
        seek.to(at);                                         // to its start too: the player may still have it somewhere
        player.play();

        wave.show(uri);
        showControls(true);
        edits.opened();                                       // PTK-r: an edited file plays with its edits
    }

    private void wireButtons() {
        int secs = Math.max(1, prefs.getPlayerSeekSeconds());
        TextView back = findViewById(R.id.player_skip_back), fwd = findViewById(R.id.player_skip_forward);
        back.setText(secs == 5 ? "replay_5" : secs == 30 ? "replay_30" : secs == 10 ? "replay_10" : "replay");
        fwd.setText(secs == 5 ? "forward_5" : secs == 30 ? "forward_30" : secs == 10 ? "forward_10" : "fast_forward");
        label(back, getString(R.string.player_skip_back, secs));
        label(fwd, getString(R.string.player_skip_forward, secs));
        label(play, getString(R.string.player_pause));
        label(joybot, getString(R.string.player_joybot));
        back.setOnClickListener(v -> { skip(false); scheduleHide(); });
        fwd.setOnClickListener(v -> { skip(true); scheduleHide(); });
        play.setOnClickListener(v -> togglePlay());
        View off = findViewById(R.id.player_silent);
        label(off, getString(R.string.player_sound_on));
        off.setOnClickListener(v -> { silent = false; sound(); scheduleHide(); });
        startOver.setOnClickListener(v -> {
            seek.to(0L);
            savePosition(0L);
            main.removeCallbacks(hideStartOver);
            fade(startOver, false);
        });
        TextView versionPill = findViewById(R.id.player_version);
        versionPill.setOnClickListener(v -> { showOriginal(!showOriginal); scheduleHide(); });
        com.fadcam.ui.lobby.arrival.JoybotOpen.markButton(joybot);
        joybot.setOnClickListener(v -> openJoybot());
        findViewById(R.id.player_wave).setContentDescription(getString(R.string.player_seek_bar));
        findViewById(R.id.player_wave).setOnTouchListener((v, ev) -> {
            if (player == null) return false;
            long dur = duration();
            if (dur <= 0) return true;
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    main.removeCallbacks(hide);
                    seek.begin();
                    scrub = new FineScrub(ev.getX(), v.getWidth(), getResources().getDisplayMetrics().density, dur, frameMs());
                    // fall through
                case MotionEvent.ACTION_MOVE:
                    if (scrub == null) return true;
                    seek.drag(scrub.move(ev.getX(), -ev.getY()), scrub.frameDp());
                    tick();
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (scrub == null) return true;
                    scrub = null;
                    seek.end();
                    listen.onIsPlayingChanged(player.isPlaying());        // a drag to the end: the button says play
                    tick();
                    savePosition(player.getCurrentPosition());
                    scheduleHide();
                    return true;
                default:
                    return true;
            }
        });
    }

    /** The shared player gives every file its sound again when it opens one, so this comes after each opening. */
    private void sound() {
        if (player != null) player.setVolume(silent ? 0f : 1f);
        findViewById(R.id.player_silent).setVisibility(silent ? View.VISIBLE : View.GONE);
    }

    static void label(@NonNull View v, @NonNull CharSequence words) {
        v.setContentDescription(words);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(v, words);                         // every button gets a hover label (stylus, mouse)
    }

    // ── Joybot ───────────────────────────────────────────────────────────────

    void openJoybot() {
        Intent i = new Intent(this, com.fadcam.ui.faditor.ai.ChatAssistantActivity.class)
                .putExtra("chat_room", "PLAYER")
                .putExtra("chat_subject_uri", uri.toString())
                .putExtra("chat_subject_name", item.name);
        float aspect = player != null && player.getVideoSize().height > 0
                ? player.getVideoSize().width / (float) player.getVideoSize().height : 0f;
        chat.open(joybot, i, aspect);
        main.removeCallbacks(hide);
    }

    @Nullable @Override public View workArea() { return findViewById(R.id.player_root); }

    /** The picture stays whole under a see-through panel; only the controls move clear of it. */
    @Override public boolean makeRoom(@NonNull int[] in) {
        controls.setPadding(in[0], in[1], in[2], in[3]);
        return true;
    }

    @Override public void chatClosed() { scheduleHide(); }

    /** The video in front is what Joybot's chat is about. */
    @Nullable @Override public String selectedId() { return uri != null ? uri.toString() : null; }

    // ── controls ─────────────────────────────────────────────────────────────

    boolean silent() { return silent; }

    void soundOn() { silent = false; sound(); }

    void togglePlay() {
        if (player == null) return;
        if (player.isPlaying()) player.pause();
        else {
            if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();      // after an error: try again
            if (player.getPlaybackState() == Player.STATE_ENDED) seek.to(0L);
            player.play();
        }
    }

    private void showControls(boolean thenHide) {
        controlsShown = true;
        controls.animate().cancel();
        controls.setVisibility(View.VISIBLE);
        controls.animate().alpha(1f).setDuration(160).start();
        tick();
        if (thenHide) scheduleHide();
    }

    private void hideControls() {
        controlsShown = false;
        controls.animate().cancel();
        controls.animate().alpha(0f).setDuration(220).withEndAction(() -> {
            if (!controlsShown) controls.setVisibility(View.INVISIBLE);
        }).start();
    }

    private void scheduleHide() {
        main.removeCallbacks(hide);
        int secs = prefs.getPlayerControlsTimeoutSeconds();
        if (secs > 0) main.postDelayed(hide, secs * 1000L);
    }

    private void tick() {
        if (player == null) return;
        long pos = seek.dragging() ? seek.wanted() : player.getCurrentPosition(), dur = duration();
        // Only when the words change: a label rewritten four times a second keeps the screen from ever going idle
        // (screen readers re-announce it; adb's screen dump never finishes, emulator run 48514598157).
        setIfChanged(time, scrub == null ? PlayerRule.clock(pos) : getString(scrub.step() == FineScrub.Step.BAR ? R.string.player_scrub_bar
                : scrub.step() == FineScrub.Step.SLOW ? R.string.player_scrub_slow : R.string.player_scrub_frames, PlayerRule.fineClock(pos)));
        setIfChanged(length, dur > 0 ? PlayerRule.clock(dur) : "");
        if (dur > 0) wave.setProgress(Math.max(0f, Math.min(1f, pos / (float) dur)));
    }

    private float frameMs() {
        androidx.media3.common.Format f = player != null ? player.getVideoFormat() : null;
        return f != null && f.frameRate > 1f ? 1000f / f.frameRate : 1000f / 30f;
    }

    private static void setIfChanged(@NonNull TextView v, @NonNull String words) {
        if (!words.contentEquals(v.getText())) v.setText(words);
    }

    long duration() {
        if (player == null) return 0L;
        long d = player.getDuration();
        return d != C.TIME_UNSET && d > 0 ? d : Math.max(0L, item.durationMs);
    }

    @Override public void skip(boolean forward) {
        if (player == null) return;
        long to = PlayerRule.skip(player.getCurrentPosition(), forward, prefs.getPlayerSeekSeconds(), duration());
        FLog.i(TAG, "skip " + (forward ? "forward" : "back") + " from " + player.getCurrentPosition() + " to " + to
                + " ms (length " + duration() + " ms)");
        seek.to(to);
        say((forward ? "+" : "−") + Math.max(1, prefs.getPlayerSeekSeconds()) + " s");
        savePosition(to);
        tick();
    }

    /** LIB-v5: the file was renamed or moved: its new card and name (it keeps playing, now from its new link). */
    void became(@NonNull LibraryItem now) {
        FLog.i(TAG, "now " + now.key);
        item = now;
        Uri was = uri;
        if (now.uri != null) uri = Uri.parse(now.uri);
        ((TextView) findViewById(R.id.player_title)).setText(now.name);
        // The old link names a file that is gone: the next jump past what is loaded said "can't be played" (edge hunt 12-22).
        if (!uri.equals(was) && (!edited() || showOriginal || version == null)) show();
    }

    void say(@NonNull String words) { say(words, 900L); }

    /** Words over the picture for {@code ms} (a longer sentence stays longer). */
    void say(@NonNull String words, long ms) {
        working = false;
        showFilm(false);
        readout.setText(words);
        main.removeCallbacks(hideReadout);
        fade(readout, true);
        main.postDelayed(hideReadout, ms);
    }

    // ── PTK-1: the toolkit's edits ───────────────────────────────────────────

    private boolean working;

    @NonNull PlayerEdits edits() { return edits; }

    /** An edit is being made: what and how far, over the picture until it is done. */
    void working(@NonNull String what, int percent) {
        working = true;
        main.removeCallbacks(hideReadout);
        boolean stop = com.fadcam.ui.player.edit.QuickEditRunner.canStop();
        setIfChanged(readout, com.fadcam.ui.player.edit.QuickEditRunner.stopping() ? getString(R.string.ptk_stopping)
                : getString(stop ? R.string.ptk_making_stop : R.string.ptk_making, what, percent));
        if (stop != readout.isClickable()) {             // a long one can be called off: tap it
            if (stop) {
                readout.setOnClickListener(v -> {
                    com.fadcam.ui.player.edit.QuickEditRunner.stop();
                    readout.setText(R.string.ptk_stopping);
                    noStop();
                });
                androidx.appcompat.widget.TooltipCompat.setTooltipText(readout, getString(R.string.ptk_stop_hint));
            } else noStop();
        }
        if (readout.getVisibility() != View.VISIBLE || readout.getAlpha() < 1f) fade(readout, true);
        showFilm(true);
    }

    /** VOX-3f: the Rendering animation under the words while an edit is being made; gone the moment it is not. */
    private void showFilm(boolean making) {
        View film = findViewById(R.id.player_film);
        if (film == null || (film.getVisibility() == View.VISIBLE) == making) return;
        film.animate().cancel();
        film.setAlpha(1f);
        film.setVisibility(making ? View.VISIBLE : View.GONE);
    }

    /** The readout is only words again (a tap goes through to the picture). */
    private void noStop() {
        readout.setOnClickListener(null);
        readout.setClickable(false);
        androidx.appcompat.widget.TooltipCompat.setTooltipText(readout, null);
        readout.setLongClickable(false);
    }

    void workingDone() {
        if (!working) return;
        working = false;
        showFilm(false);
        noStop();
        fade(readout, false);
    }

    /** False only when what plays is known to have no sound at all. */
    boolean hasSound() {
        if (player == null) return true;
        androidx.media3.common.Tracks t = player.getCurrentTracks();
        return t.isEmpty() || t.containsType(androidx.media3.common.C.TRACK_TYPE_AUDIO);
    }

    /** PTK-r: what plays now: the render of the baked part of this file's recipe, or null for the original. */
    @Nullable private java.io.File version;
    /** PTK-r: the recipe's live end over {@link #version} (trims as the clip, turns/crops/B&W as GPU effects). */
    @Nullable private com.fadcam.ui.player.edit.LiveLook look;
    /** PTK-r: the one-tap way back: the original plays though the file has edits. */
    private boolean showOriginal;

    /** True when this file has edits on (whichever version is showing). */
    boolean edited() { return version != null || look != null; }

    /**
     * PTK-r: the file's recipe changed (an edit went on or off, Undo, Revert) or was found on opening: play its
     * render with its live end, or the original for none, near the same moment. The file itself is the same card.
     */
    void playVersion(@Nullable java.io.File v, @Nullable com.fadcam.ui.player.edit.LiveLook live) {
        version = v;
        look = live;
        showOriginal = false;
        show();
        versionPill();
    }

    /** The one-tap way back: the original, or the edits again. */
    void showOriginal(boolean on) {
        if (!edited() || on == showOriginal) return;
        showOriginal = on;
        FLog.i(TAG, on ? "shows the original" : "shows the edits");
        show();
        versionPill();
    }

    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void show() {
        long at = player != null ? player.getCurrentPosition() : 0L;
        boolean was = player != null && player.isPlaying();
        boolean edits = edited() && !showOriginal;
        Uri link = edits && version != null ? Uri.fromFile(version) : uri;
        com.fadcam.ui.player.edit.LiveLook l = edits ? look : null;
        if (l != null && (l.startS > 0 || l.endS >= 0)) {
            SharedPlayer.open(link, Math.round(l.startS * 1000), l.endS < 0 ? -1 : Math.round(l.endS * 1000));
        } else {
            SharedPlayer.open(link);
        }
        sound();
        if (liveFx == null) liveFx = new LiveEffects(picture);
        liveFx.show(l);
        seek.to(Math.max(0L, at));
        if (player != null && was) player.play();
        wave.show(link);
        if (strip != null) strip.refresh();
        showControls(true);
    }

    /** PTK-r: the live look's drawer on this screen's picture (made on first use). */
    @Nullable private LiveEffects liveFx;

    /** Takes the live look off the picture and lets go of the shared player (no listener of ours left on it). */
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    private void plainPlayer() {
        if (liveFx != null) liveFx.show(null);
    }

    private void versionPill() {
        TextView pill = findViewById(R.id.player_version);
        if (!edited()) { pill.setVisibility(View.GONE); return; }
        pill.setVisibility(View.VISIBLE);
        pill.setText(showOriginal ? R.string.ptk_version_original : R.string.ptk_version_edited);
        label(pill, getString(showOriginal ? R.string.ptk_version_original_hint : R.string.ptk_version_edited_hint));
    }

    /** The player moves on to another file (Save as new made one, or Undo went back): it plays from the start. */
    void follow(@NonNull LibraryItem now) {
        if (now.uri == null) return;
        savePosition(player != null ? player.getCurrentPosition() : 0L);
        became(now);
        plainPlayer();
        version = null;
        look = null;
        showOriginal = false;
        versionPill();
        FLog.i(TAG, "follows " + now.key);
        SharedPlayer.open(uri);
        sound();
        seek.to(0L);
        if (player != null) player.play();
        wave.show(uri);
        if (strip != null) strip.refresh();
        showControls(true);
    }

    private static void fade(@NonNull View v, boolean in) {
        v.animate().cancel();
        if (in) {
            v.setVisibility(View.VISIBLE);
            v.animate().alpha(1f).setDuration(120).start();
        } else {
            v.animate().alpha(0f).setDuration(200).withEndAction(() -> v.setVisibility(View.GONE)).start();
        }
    }

    // ── gestures (PlayerTouch.Host) ──────────────────────────────────────────

    @Override public void toggleControls() {
        if (controlsShown) hideControls();
        else showControls(player != null && player.isPlaying());
    }

    @Override public void quickSpeed(boolean on) {
        if (player == null) return;
        float to = on ? prefs.getQuickSpeed() : speed;
        player.setPlaybackParameters(new PlaybackParameters(to));
        if (on) {
            readout.setText(getString(R.string.player_speed_now, speedWords(to)));
            main.removeCallbacks(hideReadout);
            fade(readout, true);
        } else {
            fade(readout, false);
        }
    }

    @Override public void slideStart(@NonNull PlayerRule.Gesture g) {
        if (player != null) slideFromMs = player.getCurrentPosition();
        if (g == PlayerRule.Gesture.SEEK && player != null) seek.begin();
        if (audio != null) slideFromVolume = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
        if (slideFromBrightness < 0f) slideFromBrightness = startBrightness();
    }

    @Override public void slide(@NonNull PlayerRule.Gesture g, float dx, float dy, int width, int height) {
        switch (g) {
            case SEEK: {
                long delta = PlayerRule.seekDeltaMs(dx, width);
                if (player == null) break;
                seek.drag(PlayerRule.clamp(slideFromMs + delta, duration()), frameMs() * width / 8000f / getResources().getDisplayMetrics().density);
                readout.setText((delta >= 0 ? "+" : "−") + Math.abs(delta / 1000L) + " s");
                main.removeCallbacks(hideReadout);
                fade(readout, true);
                tick();
                break;
            }
            case VOLUME: {
                if (audio == null) return;
                int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int v = PlayerRule.volume(slideFromVolume, max, dy, height);
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                if (silent && v > slideFromVolume) { silent = false; sound(); }     // turned up: they want to hear it
                readout.setText(getString(R.string.player_volume, max > 0 ? Math.round(v * 100f / max) : 0));
                main.removeCallbacks(hideReadout);
                fade(readout, true);
                break;
            }
            case BRIGHTNESS: {
                float b = PlayerRule.brightness(slideFromBrightness, dy, height);
                WindowManager.LayoutParams lp = getWindow().getAttributes();
                lp.screenBrightness = Math.max(0.01f, b);
                getWindow().setAttributes(lp);
                readout.setText(getString(R.string.player_brightness, Math.round(b * 100f)));
                main.removeCallbacks(hideReadout);
                fade(readout, true);
                break;
            }
            default:
                break;
        }
    }

    @Override public void slideEnd(@NonNull PlayerRule.Gesture g, boolean cancelled) {
        if (g == PlayerRule.Gesture.CLOSE && !cancelled) { finish(); return; }
        if (g == PlayerRule.Gesture.SEEK && player != null) {
            seek.end();
            if (cancelled) seek.to(slideFromMs);
        }
        if (g == PlayerRule.Gesture.BRIGHTNESS) slideFromBrightness = getWindow().getAttributes().screenBrightness;
        if (g == PlayerRule.Gesture.SEEK && player != null) savePosition(player.getCurrentPosition());
        main.postDelayed(hideReadout, 600L);
    }

    @Override public void zoomBy(float factor) {
        zoom = Math.max(1f, Math.min(3f, zoom * factor));
        applyZoom();
    }

    @Override public void panBy(float dx, float dy) {
        float maxX = picture.getWidth() * (zoom - 1f) / 2f, maxY = picture.getHeight() * (zoom - 1f) / 2f;
        panX = Math.max(-maxX, Math.min(maxX, panX + dx));
        panY = Math.max(-maxY, Math.min(maxY, panY + dy));
        applyZoom();
    }

    @Override public void zoomEnded() {
        if (zoom < 1.1f) { zoom = 1f; panX = 0f; panY = 0f; applyZoom(); }
    }

    @Override public boolean zoomed() { return zoom > 1.05f; }

    private void applyZoom() {
        View surface = picture.getVideoSurfaceView();
        if (surface == null) return;
        surface.setScaleX(zoom);
        surface.setScaleY(zoom);
        surface.setTranslationX(panX);
        surface.setTranslationY(panY);
    }

    private float startBrightness() {
        float b = getWindow().getAttributes().screenBrightness;
        if (b >= 0f) return b;
        try {
            return Math.max(0f, Math.min(1f, Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS) / 255f));
        } catch (Exception e) {
            return 0.5f;
        }
    }

    static String speedWords(float s) {
        return s == Math.round(s) ? String.valueOf(Math.round(s)) : String.valueOf(s);
    }

    // ── where you were ───────────────────────────────────────────────────────

    void savePosition(long at) {
        long ms = PlayerRule.placeToSave(at, duration());
        try {
            prefs.setSavedPlaybackPositionMs(uri.toString(), ms);
            if (item.fileName != null) prefs.setSavedPlaybackPositionMsByFilename(item.fileName, ms);
            sendBroadcast(new Intent(ACTION_POSITION).setPackage(getPackageName())
                    .putExtra("extra_uri", uri.toString()).putExtra("extra_position_ms", ms));
        } catch (Exception e) {
            FLog.w(TAG, "position not saved", e);
        }
    }

    // ── lifecycle ────────────────────────────────────────────────────────────

    private void immersive() {
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        WindowInsetsControllerCompat c = WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView());
        c.hide(WindowInsetsCompat.Type.systemBars());
        c.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            getWindow().getAttributes().layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
        }
    }

    private boolean inFront;

    /** True while the player is the screen in front (not under Joybot's own chat screen). */
    boolean isInFront() { return inFront; }

    @Override
    protected void onResume() {
        super.onResume();
        inFront = true;
        PlayerHands.attach(video);
        if (player != null && holder != this) {                 // another player screen had the picture meanwhile
            holder = this;
            picture.setPlayer(null);
        }
        if (player != null && picture.getPlayer() == null) picture.setPlayer(player);
        video.backFromScreenOff();
        main.post(ticker);
        main.postDelayed(saver, SAVE_EVERY_MS);
        chat.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        inFront = false;
        chat.onPause();
        main.removeCallbacks(ticker);
        main.removeCallbacks(saver);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (player != null) {
            FLog.i(TAG, "leaving at " + player.getCurrentPosition() + " ms (playing " + player.isPlaying() + ")");
            savePosition(player.getCurrentPosition());
            if (!video.handOffToScreenOff() && !chat.isOpen()) player.pause();
        }
    }

    @Override
    protected void onDestroy() {
        PlayerHands.detach(video);
        if (chat != null) chat.onDestroy();
        main.removeCallbacksAndMessages(null);
        boolean mine = holder == this;
        if (mine) holder = null;
        if (player != null) player.removeListener(listen);
        if (seek != null) seek.close(mine);
        plainPlayer();                                        // PTK-r: no listener of the live look left on the shared player
        // A video reopened quickly gets a new player screen before this one is gone; both share one player, so only
        // the screen holding it may pause it or stop the screen-off service (it paused the new one, run 48632140822).
        if (mine) {
            if (video != null) video.closing();
            if (player != null) {
                savePosition(player.getCurrentPosition());
                if (!video.playsWithScreenOff() || isFinishing()) player.pause();
            }
        }
        if (wave != null) wave.close();
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        chat.onConfigurationChanged(c);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (chat != null) chat.onTouch(ev);
        return super.dispatchTouchEvent(ev);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_FILE) { picked(resultCode, data); return; }
        chat.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        chat.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    private static final int PICK_FILE = 4716;
    @Nullable private java.util.function.BiConsumer<String, String> pick;

    /** A song or a logo for a quick edit, by Android's own file picker. */
    void pickFile(boolean sound, @NonNull java.util.function.BiConsumer<String, String> then) {
        pick = then;
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(sound ? "audio/*" : "image/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(open, PICK_FILE);
        } catch (android.content.ActivityNotFoundException e) {
            pick = null;
            say(getString(R.string.ptk_no_picker), 3000L);
        }
    }

    private void picked(int resultCode, @Nullable Intent data) {
        java.util.function.BiConsumer<String, String> then = pick;
        pick = null;
        android.net.Uri u = data == null ? null : data.getData();
        if (then == null || resultCode != RESULT_OK || u == null) return;
        try {
            // the edit is a recipe: it reads the song again whenever its render has to be made again
            getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException e) {
            com.fadcam.FLog.w("PlayerActivity", "this file can only be read for now: " + e.getMessage());
        }
        String name = null;
        try (android.database.Cursor c = getContentResolver().query(u,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (RuntimeException ignored) { }
        then.accept(u.toString(), name == null ? getString(R.string.ptk_chosen_file) : name);
    }

    @Nullable ExoPlayer player() { return player; }
    @NonNull PlayerSeek seek() { return seek; }
    @NonNull PlayerView picture() { return picture; }
}
