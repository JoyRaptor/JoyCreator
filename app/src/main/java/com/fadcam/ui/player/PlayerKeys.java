package com.fadcam.ui.player;

import android.content.pm.ActivityInfo;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;

import com.fadcam.R;
import com.fadcam.ui.dialogkit.SlantButtonDrawable;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.type.Type;

/**
 * The seven buttons the owner keeps on screen (PLAY-g4, 12-29): loop, speed, save this frame, turn, fill, captions and
 * the small window. Bare icons; one that is on is solid cyan with its icon cut out. Speed opens a slanted set of six
 * over the bar. Each says its name to a hovering pen or mouse and to a screen reader.
 */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class PlayerKeys {

    static final float[] SPEEDS = {0.25f, 0.5f, 1f, 1.5f, 2f, 3f};

    private final PlayerActivity a;
    private final TextView loop, speed, frame, turn, fill, captions, small;
    private final LinearLayout speeds;
    private final float d;
    private boolean looping;

    PlayerKeys(@NonNull PlayerActivity a) {
        this.a = a;
        d = a.getResources().getDisplayMetrics().density;
        loop = key(R.id.player_loop, R.string.player_key_loop);
        speed = key(R.id.player_speed, R.string.player_key_speed);
        frame = key(R.id.player_frame, R.string.keep_save_frame);
        turn = key(R.id.player_turn, R.string.player_key_turn);
        fill = key(R.id.player_fill, R.string.player_key_fill);
        captions = key(R.id.player_captions, R.string.player_key_captions);
        small = key(R.id.player_small, R.string.player_key_small);
        speeds = a.findViewById(R.id.player_speeds);
        loop.setOnClickListener(v -> loop(!looping));
        speed.setOnClickListener(v -> { speeds(speeds.getVisibility() != View.VISIBLE); a.stay(); });
        frame.setOnClickListener(v -> { a.strip().keep(true); a.stay(); });
        turn.setOnClickListener(v -> { turn(); a.stay(); });
        fill.setOnClickListener(v -> { PlayerLook.set(a, LookPart.FILL, !PlayerLook.on(a, LookPart.FILL)); dress(); a.stay(); });
        captions.setOnClickListener(v -> { captions(!a.words().on()); a.stay(); });
        small.setOnClickListener(v -> a.small());
        makeWay(false);
        if (a.item.isAudio()) frame.setVisibility(View.GONE);
    }

    /** The buttons over the bar step aside while a finger on it is told how fine it goes. */
    void makeWay(boolean on) {
        boolean picture = !on && !a.item.isAudio();
        fill.setVisibility(picture ? View.VISIBLE : View.GONE);
        small.setVisibility(picture && PlayerSmall.can(a) ? View.VISIBLE : View.GONE);
        captions.setVisibility(on ? View.GONE : View.VISIBLE);
    }

    private TextView key(int id, int words) {
        TextView t = a.findViewById(id);
        PlayerActivity.label(t, a.getString(words));
        SheetKit.press(t);
        return t;
    }

    boolean looping() { return looping; }

    void loop(boolean on) {
        looping = on;
        ExoPlayer p = a.player();
        if (p != null) p.setRepeatMode(on ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
        a.say(a.getString(on ? R.string.player_loop_on : R.string.player_loop_off));
        dress();
        a.stay();
    }

    void captions(boolean on) {
        PlayerLook.set(a, LookPart.CAPTIONS, on);
        a.words().set(on, true);
        dress();
    }

    /** They could not be heard: the button is off again, and the next film does not ask either. */
    void captionsOff() {
        PlayerLook.set(a, LookPart.CAPTIONS, false);
        a.words().set(false, false);
        dress();
    }

    private void turn() {
        boolean side = a.getResources().getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
        a.setRequestedOrientation(side ? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    /** The set of speeds over the bar. */
    void speeds(boolean show) {
        speeds.setVisibility(show ? View.VISIBLE : View.GONE);
        if (show) fillSpeeds();
        dress();
    }

    private void fillSpeeds() {
        speeds.removeAllViews();
        for (int i = 0; i < SPEEDS.length; i++) {
            final float s = SPEEDS[i];
            boolean on = Math.abs(a.speed - s) < 0.01f;
            TextView t = new TextView(a);
            t.setText(a.getString(R.string.player_speed_now, PlayerActivity.speedWords(s)));
            Type.body(t, Type.MEDIUM);
            t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            t.setTextColor(on ? Studio.GROUND : Studio.INK);
            t.setGravity(Gravity.CENTER);
            SlantButtonDrawable b = new SlantButtonDrawable(on ? Studio.ARMED : Studio.alpha(Studio.RAISED, 0xE6), 0, false, 11 * d, 6 * d, d);
            b.setShape(i == 0, i == SPEEDS.length - 1, false);
            t.setBackground(b);
            t.setSelected(on);
            PlayerActivity.label(t, a.getString(R.string.player_speed_pick, PlayerActivity.speedWords(s)));
            SheetKit.press(t);
            t.setOnClickListener(v -> {
                PlayerHands.Video p = PlayerHands.open();
                if (p != null) p.setSpeed(s);
                speeds(false);
                a.stay();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round(44 * d), 1f);
            if (i > 0) lp.setMarginStart(Math.round(-7 * d));
            speeds.addView(t, lp);
        }
    }

    /** Every button as it stands now. */
    void dress() {
        a.fit(PlayerLook.on(a, LookPart.FILL) ? AspectRatioFrameLayout.RESIZE_MODE_ZOOM : AspectRatioFrameLayout.RESIZE_MODE_FIT);
        speed.setText(a.getString(R.string.player_speed_now, PlayerActivity.speedWords(a.speed)));
        paint(loop, looping);
        paint(speed, a.speed != 1f || speeds.getVisibility() == View.VISIBLE);
        paint(fill, PlayerLook.on(a, LookPart.FILL));
        paint(captions, a.words().on());
        paint(frame, false);
        paint(turn, false);
        paint(small, false);
        PlayerActivity.label(fill, a.getString(PlayerLook.on(a, LookPart.FILL) ? R.string.player_key_fit : R.string.player_key_fill));
        PlayerActivity.label(captions, a.getString(a.words().on() ? R.string.player_key_captions_off : R.string.player_key_captions));
        PlayerActivity.label(loop, a.getString(looping ? R.string.player_key_loop_off : R.string.player_key_loop));
    }

    private void paint(TextView t, boolean on) {
        t.setSelected(on);
        t.setTextColor(on ? Studio.GROUND : Studio.INK);
        if (on) {
            GradientDrawable o = new GradientDrawable();
            o.setShape(GradientDrawable.OVAL);
            o.setColor(Studio.ARMED);
            int in = Math.round(3 * d);
            t.setBackground(new android.graphics.drawable.InsetDrawable(o, in));
            t.setShadowLayer(0, 0, 0, 0);
        } else {
            t.setBackground(null);
            t.setShadowLayer(5 * d, 0, d, 0xA6000000);
        }
    }
}
