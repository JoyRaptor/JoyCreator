package com.fadcam.ui.livepage;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import cc.joycreator.sound.SoundBar;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.faditor.model.BandedWaveformData;
import com.fadcam.ui.faditor.waveform.BandWaveformExtractor;
import com.fadcam.ui.lobby.JoybotActs;
import com.fadcam.ui.player.LookPart;
import com.fadcam.ui.player.PlayRow;
import com.fadcam.ui.player.PlayerLook;
import com.fadcam.ui.player.PlayerWave;
import com.fadcam.ui.type.Type;

/**
 * The video player in small, with a film of Joybot turning: it plays, skips, speeds up under a held finger and hides
 * its buttons just as the player will with what is set on the page under it.
 */
@SuppressLint("ViewConstructor")
public final class PlayLook extends FrameLayout {
    /** His film is a minute long, then starts again. */
    static final long LONG_MS = 60_000L;
    private static final int TICK_MS = 33;
    /** The turn on his sheet: the first cell is him standing. */
    private static final int FIRST = 1, CELLS = 9;
    private static final float CELLS_A_SECOND = 9f;

    private final SharedPreferencesManager prefs;
    private final Scene scene;
    private final FrameLayout over;
    private final TextView back, play, forward, time, said, off;
    private final SoundBar wave;
    /** The bar and the buttons as the player has them now (PLAY-g4). */
    private final PlayerWave tape;
    private final PlayRow row;
    /** Where the buttons stand in the earlier look. */
    private final LinearLayout middle;

    private double at = 6_000;
    private long last;
    private boolean on, playing = true, held, buttons = true;

    PlayLook(@NonNull Context c) {
        super(c);
        prefs = SharedPreferencesManager.getInstance(c);
        setBackgroundColor(Studio.PANEL);
        scene = new Scene(c);
        scene.setId(R.id.play_page_film);
        SheetKit.label(scene, c.getString(R.string.play_page_film));
        addView(scene);

        over = new FrameLayout(c);
        over.setId(R.id.play_page_buttons);
        back = key(c);
        play = key(c);
        forward = key(c);
        back.setId(R.id.play_page_skip_back);
        play.setId(R.id.play_page_play);
        forward.setId(R.id.play_page_skip_forward);
        row = new PlayRow(c, null);
        for (View v : new View[]{new View(c), new View(c), back, play, forward, new View(c), new View(c)}) row.addView(v);

        LinearLayout foot = new LinearLayout(c);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setPadding(dp(12), 0, dp(12), dp(10));
        wave = new SoundBar(c);
        wave.setId(R.id.play_page_wave_view);
        wave.setLevels(sound());
        wave.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        time = new TextView(c);
        time.setTextColor(Studio.INK);
        time.setTextSize(11);
        time.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        Type.mono(time, Type.MEDIUM);
        time.setPadding(0, 0, 0, dp(2));
        foot.addView(time);
        tape = new PlayerWave(c, null);
        tape.show(sounds(), LONG_MS);
        FrameLayout bar = new FrameLayout(c);
        bar.addView(tape);
        bar.addView(wave);
        foot.addView(bar, new LinearLayout.LayoutParams(-1, dp(32)));
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, -2);
        rp.topMargin = dp(8);
        foot.addView(row, rp);
        over.addView(foot, new LayoutParams(-1, -2, Gravity.BOTTOM));
        middle = new LinearLayout(c);
        middle.setGravity(Gravity.CENTER_VERTICAL);
        middle.setVisibility(GONE);
        over.addView(middle, new LayoutParams(-2, -2, Gravity.CENTER));
        addView(over);

        said = LivePage.glass(c, "", true);
        said.setId(R.id.play_page_said);
        said.setAlpha(0f);
        LayoutParams sp = new LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        sp.topMargin = dp(10);
        addView(said, sp);
        off = LivePage.glass(c, c.getString(R.string.play_page_no_sound), false);
        off.setId(R.id.play_page_off);
        LayoutParams op = new LayoutParams(-2, -2, Gravity.TOP | Gravity.START);
        op.setMargins(dp(10), dp(10), 0, 0);
        addView(off, op);

        back.setOnClickListener(v -> skip(false));
        forward.setOnClickListener(v -> skip(true));
        play.setOnClickListener(v -> {
            playing = !playing;
            dress();
            show(true);
        });
        GestureDetector touch = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(@NonNull MotionEvent e) { return true; }
            @Override public boolean onSingleTapConfirmed(@NonNull MotionEvent e) { show(!buttons); return true; }
            @Override public boolean onDoubleTap(@NonNull MotionEvent e) { skip(e.getX() > getWidth() / 2f); return true; }
            @Override public void onLongPress(@NonNull MotionEvent e) { faster(true); }
        });
        scene.setClickable(true);
        scene.setOnTouchListener((v, e) -> {
            touch.onTouchEvent(e);
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) faster(false);
            return true;
        });
        dress();
    }

    private int dp(float v) { return SheetKit.dp(getContext(), v); }

    private TextView key(Context c) {
        TextView t = new TextView(c);
        t.setTypeface(SheetKit.icons(c));
        t.setGravity(Gravity.CENTER);
        SheetKit.press(t);
        return t;
    }

    /** The same talk in the Studio's four bands. */
    private static BandedWaveformData sounds() {
        float[] talk = sound();
        float[][] bands = new float[BandedWaveformData.BAND_COUNT][talk.length * 16];
        for (int i = 0; i < bands[0].length; i++) {
            double t = i / 16.0, v = talk[i / 16] * (0.6 + 0.4 * Math.sin(i * 0.9));
            bands[0][i] = (float) (v * v * 0.24);
            bands[1][i] = (float) (v * v * 0.2);
            bands[2][i] = (float) (v * v * 0.06 * (1 + Math.sin(t * 1.7)));
            bands[3][i] = (float) (v * v * 0.03 * (1 + Math.cos(t * 2.9)));
        }
        return new BandedWaveformData(bands, bands[0].length * 1000f / LONG_MS, LONG_MS, 0,
                new int[]{BandWaveformExtractor.DEFAULT_LOW, BandWaveformExtractor.DEFAULT_PRES, BandWaveformExtractor.DEFAULT_HIGH}, true);
    }

    /** The shape of a sound: somebody talking, with breaths. */
    private static float[] sound() {
        float[] out = new float[64];
        for (int i = 0; i < out.length; i++) {
            double talk = Math.max(0, Math.sin(i * 0.42) + 0.35), grain = 0.55 + 0.45 * Math.sin(i * 2.3) * Math.cos(i * 1.1);
            out[i] = (float) Math.min(1, 0.06 + 0.7 * talk * grain);
        }
        return out;
    }

    // ── what the page tells it ──────────────────────────────────────────────

    /** The page is in front, or not. */
    void run(boolean go) {
        if (on == go) return;
        on = go;
        removeCallbacks(tick);
        last = SystemClock.uptimeMillis();
        if (on) {
            post(tick);
            show(true);
        } else {
            removeCallbacks(hide);
            faster(false);
        }
    }

    /** Something was set: read it all again. */
    void changed() {
        dress();
        show(true);
    }

    /** As if a finger were held on the film for a moment. */
    void showFaster() {
        faster(false);
        faster(true);
        removeCallbacks(slower);
        postDelayed(slower, 1800L);
    }

    void skip(boolean ahead) {
        int s = seconds();
        at = Math.max(0, Math.min(LONG_MS - 1, at + (ahead ? s : -s) * 1000.0));
        say((ahead ? "+" : "−") + s + " s");
        show(true);
        draw();
    }

    public double at() { return at; }

    boolean buttonsShown() { return buttons; }

    /** How fast the film runs now. */
    public float speed() {
        return held ? prefs.getQuickSpeed() : prefs.sharedPreferences.getFloat(PlayPageFragment.SPEED, 1f);
    }

    // ── playing ─────────────────────────────────────────────────────────────

    private int seconds() { return Math.max(1, prefs.getPlayerSeekSeconds()); }

    private void dress() {
        int s = seconds();
        back.setText(s == 5 ? "replay_5" : s == 30 ? "replay_30" : s == 10 ? "replay_10" : "replay");
        forward.setText(s == 5 ? "forward_5" : s == 30 ? "forward_30" : s == 10 ? "forward_10" : "fast_forward");
        play.setText(playing ? "pause" : "play_arrow");
        SheetKit.label(back, getContext().getString(R.string.player_skip_back, s));
        SheetKit.label(forward, getContext().getString(R.string.player_skip_forward, s));
        SheetKit.label(play, getContext().getString(playing ? R.string.player_pause : R.string.player_play));
        wave.setPlain(!prefs.isAudioWaveformEnabled());
        tape.setPlain(!prefs.isAudioWaveformEnabled());
        boolean old = PlayerLook.on(getContext(), LookPart.OLD_WAVE);
        wave.setVisibility(old ? VISIBLE : GONE);
        tape.setVisibility(old ? GONE : VISIBLE);
        row.setSlanted(PlayerLook.on(getContext(), LookPart.SLANTED));
        row.setMiddle(PlayerLook.on(getContext(), LookPart.MIDDLE) ? middle : null, 0.7f);
        off.setVisibility(prefs.isPlaybackMuted() ? VISIBLE : GONE);
        draw();
    }

    private void faster(boolean yes) {
        if (held == yes) return;
        held = yes;
        if (yes) {
            removeCallbacks(quiet);
            said.setText(getContext().getString(R.string.player_speed_now, PlayPageFragment.number(speed())));
            said.animate().cancel();
            said.setAlpha(1f);
        } else {
            removeCallbacks(slower);
            post(quiet);
        }
    }

    private void say(CharSequence words) {
        said.setText(words);
        said.animate().cancel();
        said.setAlpha(1f);
        removeCallbacks(quiet);
        postDelayed(quiet, 900L);
    }

    private void show(boolean yes) {
        buttons = yes;
        removeCallbacks(hide);
        over.animate().cancel();
        if (yes) over.setVisibility(VISIBLE);
        over.animate().alpha(yes ? 1f : 0f).setDuration(yes ? 160 : 220)
                .withEndAction(() -> { if (!buttons) over.setVisibility(INVISIBLE); }).start();
        int wait = prefs.getPlayerControlsTimeoutSeconds();
        if (yes && playing && wait > 0) postDelayed(hide, wait * 1000L);
    }

    private final Runnable slower = () -> faster(false);
    private final Runnable quiet = this::hush;
    private final Runnable hide = this::fade;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            long now = SystemClock.uptimeMillis();
            if (playing) at = (at + (now - last) * (double) speed()) % LONG_MS;
            last = now;
            draw();
            postDelayed(this, TICK_MS);
        }
    };

    private void hush() { said.animate().alpha(0f).setDuration(200).start(); }

    private void fade() { if (playing) show(false); }

    private void draw() {
        int s = (int) (at / 1000);
        String words = s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60;
        if (!words.contentEquals(time.getText())) time.setText(words);
        if (over.getVisibility() == VISIBLE) {
            wave.setProgress((float) (at / LONG_MS));
            tape.setProgress((float) (at / LONG_MS));
        }
        scene.show(FIRST + (int) (at / 1000 * CELLS_A_SECOND) % CELLS);
    }

    @Override protected void onDetachedFromWindow() {
        run(false);
        for (Runnable r : new Runnable[]{tick, hide, quiet, slower}) removeCallbacks(r);
        super.onDetachedFromWindow();
    }

    /** The film itself. */
    private static final class Scene extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Rect from = new Rect();
        private final RectF to = new RectF();
        @Nullable private JoybotActs.Act turn;
        @Nullable private Bitmap sheet;
        private int cell = FIRST;

        Scene(Context c) {
            super(c);
            Context app = c.getApplicationContext();
            new Thread(() -> {
                JoybotActs all = JoybotActs.shipped(app);
                JoybotActs.Act act = all == null ? null : all.named("spin");
                Bitmap b = act == null ? null : all.openNow(act);
                new Handler(Looper.getMainLooper()).post(() -> {
                    turn = act;
                    sheet = b;
                    invalidate();
                });
            }, "PlayLook").start();
        }

        void show(int n) {
            if (n == cell) return;
            cell = n;
            invalidate();
        }

        @Override protected void onDraw(@NonNull Canvas canvas) {
            if (sheet == null || sheet.isRecycled() || turn == null) return;
            int across = turn.cols(), w = sheet.getWidth() / across, h = sheet.getHeight() / turn.rows();
            from.set(cell % across * w, cell / across * h, (cell % across + 1) * w, (cell / across + 1) * h);
            float tall = Math.min(getHeight() * 1.02f, getWidth() * h / (float) w), wide = tall * w / h;
            to.set((getWidth() - wide) / 2f, (getHeight() - tall) / 2f, (getWidth() + wide) / 2f, (getHeight() + tall) / 2f);
            canvas.drawBitmap(sheet, from, to, paint);
        }
    }
}
