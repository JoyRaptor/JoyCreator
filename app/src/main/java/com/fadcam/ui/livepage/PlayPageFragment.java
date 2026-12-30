package com.fadcam.ui.livepage;

import android.content.Context;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.media.OldRecorder;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.VideoPlayerSettingsFragment;
import com.fadcam.ui.capture.CaptureChoice;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;
import com.fadcam.ui.player.LookPart;
import com.fadcam.ui.player.PlayerChoice;
import com.fadcam.ui.player.PlayerLook;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/** How videos play: a small player at the top does what is set under it (FR1-f, in place of FadCam's list). */
public final class PlayPageFragment extends Fragment {
    static final String SPEED = "pref_default_playback_speed";
    private static final float[] SPEEDS = {0.25f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1f, 1.5f, 2f, 3f, 4f, 6f, 8f, 10f};
    private static final int[] SKIPS = {5, 10, 15, 30}, HIDES = {0, 3, 5, 10, 15, 30}, STOPS = {0, 30, 60, 300, 900, 1800, 3600};
    private static final String ASK_SKIP = "play_page_skip", ASK_HIDE = "play_page_hide", ASK_STOP = "play_page_stop";

    private SharedPreferencesManager prefs;
    private LivePage page;
    private PlayLook look;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        page = new LivePage(c, getString(R.string.play_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.play_page);
        look = new PlayLook(c);
        look.setId(R.id.play_page_look);
        page.stage.addView(look);
        choices(c);
        return page;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        typed(ASK_SKIP, this::skips);
        typed(ASK_HIDE, this::hides);
        typed(ASK_STOP, n -> prefs.setBackgroundPlaybackTimerSeconds(n * 60));
    }

    private void typed(String key, IntConsumer then) {
        getParentFragmentManager().setFragmentResultListener(key, getViewLifecycleOwner(), (k, b) -> {
            int n = b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER, 0);
            if (n > 0) then.accept(n);
            page.refresh();
        });
    }

    @Override public void onResume() {
        super.onResume();
        look.run(true);
        page.refresh();
    }

    @Override public void onPause() {
        look.run(false);
        super.onPause();
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private void choices(Context c) {
        Choice speed = new Choice("speed", getString(R.string.play_page_speed), () -> times(speed()), this::speeds).id(R.id.play_page_speed);
        page.tiles(new int[]{3}, speed,
                new Choice("bolt", getString(R.string.play_page_hold), () -> times(prefs.getQuickSpeed()), this::hold).id(R.id.play_page_hold),
                new Choice("forward_10", getString(R.string.play_page_skip), () -> getString(R.string.play_page_seconds, prefs.getPlayerSeekSeconds()),
                        this::skip).id(R.id.play_page_skip));
        page.section(getString(R.string.play_page_screen));
        page.row(new Choice("timer", getString(R.string.play_page_hide), () -> length(prefs.getPlayerControlsTimeoutSeconds()), this::hide)
                .id(R.id.play_page_hide));
        page.row(Choice.tick("graphic_eq", getString(R.string.play_page_wave), "", prefs::isAudioWaveformEnabled, on -> {
            prefs.setAudioWaveformEnabled(on);
            look.changed();
        }).id(R.id.play_page_wave));
        page.row(Choice.tick("visibility", getString(R.string.play_page_awake), "", prefs::isPlayerKeepScreenOn, prefs::setPlayerKeepScreenOn)
                .id(R.id.play_page_awake));
        page.section(getString(R.string.play_page_sound));
        page.row(Choice.tick("volume_off", getString(R.string.play_page_silent), "", prefs::isPlaybackMuted, on -> {
            prefs.setPlaybackMuted(on);
            look.changed();
        }).id(R.id.play_page_silent));
        page.row(Choice.tick("headphones", getString(R.string.play_page_behind), "", prefs::isBackgroundPlaybackEnabled,
                prefs::setBackgroundPlaybackEnabled).id(R.id.play_page_behind));
        page.row(new Choice("bedtime", getString(R.string.play_page_stop), () -> length(prefs.getBackgroundPlaybackTimerSeconds()), this::stop)
                .id(R.id.play_page_stop).cannot(() -> prefs.isBackgroundPlaybackEnabled() ? null : getString(R.string.play_page_stop_needs)));
        page.section(getString(R.string.play_page_before));
        page.row(Choice.tick("play_circle", getString(R.string.play_page_middle), "", () -> PlayerLook.on(requireContext(), LookPart.MIDDLE), on -> {
            PlayerLook.before(requireContext(), on);
            look.changed();
        }).id(R.id.play_page_middle));
        page.row(Choice.tick("history", getString(R.string.play_page_old_player), "", () -> PlayerChoice.classic(requireContext()),
                on -> PlayerChoice.setClassic(requireContext(), on)).id(R.id.play_page_old_player));
        page.row(Choice.tick("videocam", getString(R.string.play_page_old_camera), "", () -> CaptureChoice.classic(requireContext()),
                on -> CaptureChoice.setClassic(requireContext(), on)).id(R.id.play_page_old_camera));
        page.row(Choice.tick("radio_button_checked", getString(R.string.play_page_old_recorder), "", () -> OldRecorder.on(requireContext()),
                on -> OldRecorder.set(requireContext(), on)).id(R.id.play_page_old_recorder));
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new VideoPlayerSettingsFragment(), "VideoPlayerSettingsFragment")));
        page.open(speed);
    }

    private float speed() {
        return prefs.sharedPreferences.getFloat(SPEED, 1f);
    }

    private void speeds(Body b) {
        pace(b, speed(), v -> {
            prefs.sharedPreferences.edit().putFloat(SPEED, v).apply();
            look.changed();
        });
        b.say(getString(R.string.play_page_speed_hint));
    }

    private void hold(Body b) {
        pace(b, prefs.getQuickSpeed(), v -> {
            prefs.setQuickSpeed(v);
            look.showFaster();
        });
        b.say(getString(R.string.play_page_hold_hint));
    }

    private void pace(Body b, float now, Consumer<Float> pick) {
        List<Float> all = new ArrayList<>();
        int at = -1;
        for (float v : SPEEDS) {
            if (Math.abs(v - now) < 0.001f) at = all.size();
            all.add(v);
        }
        if (at < 0) {
            at = all.size();
            all.add(now);
        }
        List<String> words = new ArrayList<>();
        for (float v : all) words.add(times(v));
        b.chips(words, at, i -> pick.accept(all.get(i)));
    }

    private void skip(Body b) {
        int now = prefs.getPlayerSeekSeconds();
        b.numbers(SKIPS, now, n -> getString(R.string.play_page_seconds, n), this::skips,
                () -> type(ASK_SKIP, R.string.play_page_skip_title, 300, now));
        b.say(getString(R.string.play_page_skip_hint));
    }

    private void skips(int seconds) {
        prefs.setPlayerSeekSeconds(seconds);
        look.changed();
        look.skip(true);
    }

    private void hide(Body b) {
        int now = prefs.getPlayerControlsTimeoutSeconds();
        b.numbers(HIDES, now, this::length, this::hides, () -> type(ASK_HIDE, R.string.play_page_hide_title, 86400, Math.max(1, now)));
        b.say(getString(now == 0 ? R.string.play_page_hide_never : R.string.play_page_hide_hint));
    }

    private void hides(int seconds) {
        prefs.setPlayerControlsTimeoutSeconds(seconds);
        look.changed();
    }

    private void stop(Body b) {
        int now = prefs.getBackgroundPlaybackTimerSeconds();
        b.numbers(STOPS, now, this::length, prefs::setBackgroundPlaybackTimerSeconds,
                () -> type(ASK_STOP, R.string.play_page_stop_title, 1440, Math.max(1, now / 60)));
        b.say(getString(R.string.play_page_stop_hint));
    }

    private void type(String key, int title, int most, int now) {
        NumberInputBottomSheetFragment.newInstance(getString(title), 1, most, Math.min(most, now), "1 - " + most, 0, most, "", "", key)
                .show(getParentFragmentManager(), key);
    }

    private String length(int s) {
        return s == 0 ? getString(R.string.camera_page_never) : s < 60 || s % 60 != 0 ? getString(R.string.play_page_seconds, s)
                : s % 3600 != 0 ? getString(R.string.play_page_minutes, s / 60) : getString(R.string.play_page_hours, s / 3600);
    }

    private String times(float v) {
        return getString(R.string.player_speed_now, number(v));
    }

    static String number(float v) {
        return v == Math.round(v) ? String.valueOf(Math.round(v)) : String.valueOf(v);
    }
}
