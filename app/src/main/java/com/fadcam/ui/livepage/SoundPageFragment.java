package com.fadcam.ui.livepage;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiofx.NoiseSuppressor;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.R;
import com.fadcam.SharedPreferencesManager;
import com.fadcam.media.Microphone;
import com.fadcam.ui.AudioSettingsFragment;
import com.fadcam.ui.BaseFragment;
import com.fadcam.ui.OverlayNavUtil;
import com.fadcam.ui.faditor.SheetKit;
import com.fadcam.ui.faditor.Studio;
import com.fadcam.ui.livepage.LivePage.Body;
import com.fadcam.ui.livepage.LivePage.Choice;
import com.fadcam.ui.picker.NumberInputBottomSheetFragment;
import com.fadcam.ui.type.Type;

import java.util.ArrayList;
import java.util.List;

/** "Sound": what the microphone of the next take hears, moving, and the last seconds of it to listen to. */
public class SoundPageFragment extends BaseFragment implements MicListener.Host {

    private static final int[] DETAILS = {96, 128, 192, 256, 320};
    private static final int[] RATES = {44100, 48000};
    private static final String ASK_DETAIL = "sound_page_detail";

    private final Handler main = new Handler(Looper.getMainLooper());
    private SharedPreferencesManager prefs;
    private LivePage page;
    private MicListener mic;
    private LevelView level;
    private TextView size, said, hear, allow;
    private float best;
    private boolean clipped, resumed;

    private final ActivityResultLauncher<String> ask = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted && !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)) openAppSettings();
                sync();
            });

    /** Something is plugged in or pulled out: the list and the picture follow. */
    private final AudioDeviceCallback plugs = new AudioDeviceCallback() {
        private boolean first = true;

        @Override public void onAudioDevicesAdded(AudioDeviceInfo[] added) {
            if (first) first = false; else changed(true);       // the first call lists what was there already
        }

        @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] removed) {
            changed(true);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent, @Nullable Bundle state) {
        Context c = requireContext();
        prefs = SharedPreferencesManager.getInstance(c);
        page = new LivePage(c, getString(R.string.sound_page_title), () -> OverlayNavUtil.dismiss(requireActivity()));
        page.setId(R.id.sound_page);
        mic = new MicListener(c, this);
        picture(c);
        choices(c);
        return page;
    }

    @Override public void onViewCreated(@NonNull View v, @Nullable Bundle state) {
        super.onViewCreated(v, state);
        getParentFragmentManager().setFragmentResultListener(ASK_DETAIL, getViewLifecycleOwner(), (k, b) -> {
            prefs.setAudioBitrate(b.getInt(NumberInputBottomSheetFragment.RESULT_NUMBER) * 1000);
            changed(false);
        });
        ((AudioManager) requireContext().getSystemService(Context.AUDIO_SERVICE)).registerAudioDeviceCallback(plugs, main);
        changed(false);
    }

    @Override public void onDestroyView() {
        ((AudioManager) requireContext().getSystemService(Context.AUDIO_SERVICE)).unregisterAudioDeviceCallback(plugs);
        super.onDestroyView();
    }

    @Override public void onResume() {
        super.onResume();
        resumed = true;
        sync();
        main.postDelayed(judge, 1000L);
    }

    @Override public void onPause() {
        resumed = false;
        main.removeCallbacks(judge);
        mic.stop();
        super.onPause();
    }

    // ── the picture ─────────────────────────────────────────────────────────

    private void picture(Context c) {
        FrameLayout s = page.stage;
        level = new LevelView(c);
        level.setId(R.id.sound_page_level);
        s.addView(level);
        size = LivePage.glass(c, "", true);
        size.setId(R.id.sound_page_size);
        SheetKit.label(size, getString(R.string.sound_page_size_hint));
        s.addView(size, at(Gravity.TOP | Gravity.START, 10, 10));
        LinearLayout foot = new LinearLayout(c);
        foot.setOrientation(LinearLayout.VERTICAL);
        foot.setGravity(Gravity.CENTER_HORIZONTAL);
        said = LivePage.glass(c, "", false);
        said.setId(R.id.sound_page_said);
        foot.addView(said);
        allow = SheetKit.pillButton(c, getString(R.string.sound_page_allow), true, v -> ask.launch(Manifest.permission.RECORD_AUDIO));
        allow.setId(R.id.sound_page_allow);
        hear = SheetKit.pillButton(c, "", false, v -> {
            if (mic.playing()) mic.stopPlaying(); else mic.play();
        });
        hear.setId(R.id.sound_page_hear);
        for (View v : new View[]{allow, hear}) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.topMargin = SheetKit.dp(c, 8);
            foot.addView(v, lp);
        }
        s.addView(foot, at(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 16, 12));
    }

    private FrameLayout.LayoutParams at(int gravity, int x, int y) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, gravity);
        lp.setMargins(dp(x), dp(y), dp(x), dp(y));
        return lp;
    }

    private void sync() {
        if (page == null || !isAdded()) return;
        if (resumed && prefs.isRecordAudioEnabled() && !take()) mic.start(); else mic.stop();
        onState();
    }

    /** A take has the microphone: it must never lose it to a page. */
    private boolean take() {
        return prefs.isRecordingInProgress() || prefs.isScreenRecordingInProgress();
    }

    @Override public void onLevel(float peak) {
        level.add(peak);
        best = Math.max(best, peak);
        if (peak >= LevelView.TOO_LOUD) clipped = true;
    }

    /** Once a second or so: what a person should make of it. */
    private final Runnable judge = new Runnable() {
        @Override public void run() {
            if (mic.listening() == take()) sync();
            say();
            best = 0f;
            clipped = false;
            main.postDelayed(this, 1200L);
        }
    };

    private void say() {
        if (page == null || !isAdded()) return;
        int words;
        boolean ok = false;
        if (!prefs.isRecordAudioEnabled()) words = R.string.sound_page_off;
        else if (take()) words = R.string.sound_page_take;
        else if (!mic.allowed()) words = R.string.sound_page_ask;
        else if (mic.playing()) words = R.string.sound_page_playing;
        else if (!mic.gives()) words = R.string.sound_page_nothing;
        else {
            ok = true;
            words = clipped ? R.string.sound_page_too_loud : LevelView.height(best) > 0.45f ? R.string.sound_page_good
                    : R.string.sound_page_quiet;
        }
        said.setText(words);
        level.dim(!ok);
    }

    @Override public void onState() {
        if (page == null || !isAdded()) return;
        boolean on = prefs.isRecordAudioEnabled() && !take();
        allow.setVisibility(on && !mic.allowed() ? View.VISIBLE : View.GONE);
        hear.setVisibility(on && mic.listening() && mic.gives() ? View.VISIBLE : View.GONE);
        String what = getString(mic.playing() ? R.string.sound_page_stop : R.string.sound_page_hear, MicListener.KEPT_S);
        hear.setText(what);
        SheetKit.label(hear, what);
        if (!on || !mic.allowed()) level.clear();
        say();
    }

    /** @param microphone it listens in another way now */
    private void changed(boolean microphone) {
        if (page == null || !isAdded()) return;
        if (microphone) mic.again();
        float mb = prefs.isRecordAudioEnabled() ? prefs.getAudioBitrate() * 60f / 8f / 1_000_000f : 0f;
        size.setText(getString(R.string.sound_page_size, mb));
        size.setVisibility(mb > 0 ? View.VISIBLE : View.GONE);
        sync();
        page.refresh();
    }

    // ── the choices ─────────────────────────────────────────────────────────

    private CharSequence off() {
        return prefs.isRecordAudioEnabled() ? null : getString(R.string.sound_page_needs_sound);
    }

    private void choices(Context c) {
        Choice from = new Choice("mic", getString(R.string.sound_page_mic), () -> name(Microphone.chosen(requireContext())), this::from)
                .id(R.id.sound_page_mic).cannot(this::off);
        page.tiles(new int[]{3}, from,
                new Choice("tune", getString(R.string.camera_page_detail), () -> getString(R.string.sound_page_kbps, prefs.getAudioBitrate() / 1000),
                        this::detail).id(R.id.sound_page_detail).cannot(this::off),
                new Choice("graphic_eq", getString(R.string.sound_page_rate), () -> khz(prefs.getAudioSamplingRate()), this::rate)
                        .id(R.id.sound_page_rate).cannot(this::off));
        page.section(getString(R.string.camera_page_more));
        page.row(Choice.tick("volume_up", getString(R.string.sound_page_record), "", prefs::isRecordAudioEnabled, on -> {
            prefs.setRecordAudioEnabled(on);
            changed(false);
        }).id(R.id.sound_page_record));
        page.row(Choice.tick("noise_aware", getString(R.string.sound_page_calm), getString(R.string.sound_page_calm_hint),
                prefs::isNoiseSuppressionEnabled, on -> {
                    prefs.setNoiseSuppressionEnabled(on);
                    changed(true);
                }).id(R.id.sound_page_calm)
                .cannot(() -> !NoiseSuppressor.isAvailable() ? getString(R.string.sound_page_calm_none) : off()));
        page.foot(SheetKit.pillButton(c, getString(R.string.camera_page_old), false,
                v -> OverlayNavUtil.show(requireActivity(), new AudioSettingsFragment(), "AudioSettingsFragment")));
        page.open(from);
    }

    private void from(Body b) {
        List<AudioDeviceInfo> all = new ArrayList<>();
        all.add(null);
        all.addAll(Microphone.externals(b.context()));
        AudioDeviceInfo now = Microphone.chosen(b.context());
        List<String> words = new ArrayList<>();
        int at = 0;
        for (int i = 0; i < all.size(); i++) {
            words.add(name(all.get(i)));
            if (now != null && all.get(i) != null && all.get(i).getId() == now.getId()) at = i;
        }
        b.chips(words, at, i -> {
            AudioDeviceInfo d = all.get(i);
            prefs.setAudioInputSource(d == null ? SharedPreferencesManager.AUDIO_INPUT_SOURCE_PHONE : SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED);
            prefs.setAudioInputDeviceType(d == null ? -1 : d.getType());
            prefs.setAudioInputDeviceName(d == null || d.getProductName() == null ? null : d.getProductName().toString());
            changed(true);
        });
        boolean gone = now == null && SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED.equals(prefs.getAudioInputSource());
        b.say(getString(gone ? R.string.sound_page_mic_gone : all.size() > 1 ? R.string.sound_page_mic_hint : R.string.sound_page_mic_one));
    }

    private void detail(Body b) {
        int now = prefs.getAudioBitrate() / 1000;
        List<Integer> values = new ArrayList<>();
        for (int k : DETAILS) values.add(k);
        if (!values.contains(now)) values.add(now);
        List<String> words = new ArrayList<>();
        for (int k : values) words.add(String.valueOf(k));
        words.add(getString(R.string.camera_page_other));
        b.chips(words, values.indexOf(now), i -> {
            if (i < values.size()) {
                prefs.setAudioBitrate(values.get(i) * 1000);
                changed(false);
                return;
            }
            NumberInputBottomSheetFragment.newInstance(getString(R.string.sound_page_detail_title), 64, 384, Math.max(64, Math.min(384, now)),
                    "64 - 384 kbps", 128, 320, getString(R.string.helper_audio_bitrate_low_hint), getString(R.string.helper_audio_bitrate_high_hint),
                    ASK_DETAIL).show(getParentFragmentManager(), ASK_DETAIL);
        });
        b.say(getString(now < 128 ? R.string.sound_page_detail_low : now <= 192 ? R.string.sound_page_detail_mid : R.string.sound_page_detail_high));
    }

    private void rate(Body b) {
        List<String> words = new ArrayList<>();
        int at = -1;
        for (int i = 0; i < RATES.length; i++) {
            words.add(khz(RATES[i]));
            if (RATES[i] == prefs.getAudioSamplingRate()) at = i;
        }
        b.chips(words, at, i -> {
            prefs.setAudioSamplingRate(RATES[i]);
            changed(true);
        });
        b.say(getString(prefs.getAudioSamplingRate() == 48000 ? R.string.sound_page_rate_48 : R.string.sound_page_rate_44));
    }

    private static String khz(int hz) {
        return hz % 1000 == 0 ? hz / 1000 + " kHz" : hz / 1000f + " kHz";
    }

    private String name(@Nullable AudioDeviceInfo d) {
        if (d == null) return getString(R.string.sound_page_phone);
        switch (d.getType()) {
            case AudioDeviceInfo.TYPE_WIRED_HEADSET: return getString(R.string.sound_page_headset);
            case AudioDeviceInfo.TYPE_USB_DEVICE:
            case AudioDeviceInfo.TYPE_USB_HEADSET: return named(d, "USB");
            default: return named(d, "Bluetooth");
        }
    }

    private static String named(AudioDeviceInfo d, String kind) {
        CharSequence n = d.getProductName();
        return n == null || n.length() == 0 || n.toString().equals(android.os.Build.MODEL) ? kind : n.toString();
    }

    private void openAppSettings() {
        Context c = getContext();
        if (c == null) return;
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", c.getPackageName(), null)));
        } catch (Exception ignored) { }
    }

    private int dp(float v) {
        return SheetKit.dp(requireContext(), v);
    }
}
