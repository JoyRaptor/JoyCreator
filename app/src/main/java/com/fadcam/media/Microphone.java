package com.fadcam.media;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.media.audiofx.NoiseSuppressor;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.fadcam.FLog;
import com.fadcam.SharedPreferencesManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** Which microphone a take listens to, and how it is opened: one answer for the recorders and for the sound page. */
public final class Microphone {
    private static final String TAG = "Microphone";

    private static final Map<AudioRecord, NoiseSuppressor> QUIET = new WeakHashMap<>();

    private Microphone() { }

    /** A microphone somebody plugged in or paired. */
    public static boolean external(int type) {
        return type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_USB_DEVICE
                || type == AudioDeviceInfo.TYPE_USB_HEADSET || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                || type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLE_HEADSET;
    }

    /** One that is heard only over a Bluetooth call line. */
    public static boolean bluetooth(@Nullable AudioDeviceInfo d) {
        return d != null && (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || d.getType() == AudioDeviceInfo.TYPE_BLE_HEADSET);
    }

    /** The outside microphones there are now. */
    @NonNull
    public static List<AudioDeviceInfo> externals(@NonNull Context c) {
        List<AudioDeviceInfo> out = new ArrayList<>();
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return out;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) if (d != null && external(d.getType())) out.add(d);
        return out;
    }

    /** The one the next take uses; null for the phone's own. When the chosen one is gone, another outside one is taken. */
    @Nullable
    public static AudioDeviceInfo chosen(@NonNull Context c) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        if (!SharedPreferencesManager.AUDIO_INPUT_SOURCE_WIRED.equals(p.getAudioInputSource())) return null;
        List<AudioDeviceInfo> all = externals(c);
        int type = p.getAudioInputDeviceType();
        for (AudioDeviceInfo d : all) if (type == -1 || d.getType() == type) return d;
        return all.isEmpty() ? null : all.get(0);
    }

    /** As the camera's recorder opens it. @param from null for the phone's own */
    @NonNull
    public static AudioRecord open(@NonNull Context c, int rate, int channels, @Nullable AudioDeviceInfo from, boolean outside) {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            throw new SecurityException("RECORD_AUDIO permission not granted");
        }
        int mask = channels == 2 ? AudioFormat.CHANNEL_IN_STEREO : AudioFormat.CHANNEL_IN_MONO;
        int least = AudioRecord.getMinBufferSize(rate, mask, AudioFormat.ENCODING_PCM_16BIT);
        // The builder, not the old constructor: Android 9 and later would silence that one in the background.
        AudioRecord.Builder as = new AudioRecord.Builder()
                .setAudioSource(outside ? MediaRecorder.AudioSource.MIC : MediaRecorder.AudioSource.CAMCORDER)
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate).setChannelMask(mask).build())
                .setBufferSizeInBytes(Math.max(least * 2, rate * channels * 2));    // a second
        // The camera's sound counts as private unless told otherwise, and then every other app hears silence for as long as a
        // take goes on behind it. The app in front gets the microphone; the take goes on without sound, is told, and gets it back.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) as.setPrivacySensitive(false);
        AudioRecord mic = as.build();
        if (from != null) FLog.i(TAG, from.getProductName() + ": " + (mic.setPreferredDevice(from) ? "chosen" : "could not be chosen"));
        if (mic.getState() != AudioRecord.STATE_INITIALIZED) {
            mic.release();
            throw new IllegalStateException("AudioRecord initialization failed");
        }
        if (SharedPreferencesManager.getInstance(c).isNoiseSuppressionEnabled()) {
            NoiseSuppressor quiet = NoiseSuppressor.isAvailable() ? NoiseSuppressor.create(mic.getAudioSessionId()) : null;
            boolean on = false;
            if (quiet != null) {
                quiet.setEnabled(true);     // made switched off
                on = quiet.getEnabled();
                synchronized (QUIET) {
                    QUIET.put(mic, quiet);  // it ends when nobody holds it
                }
            }
            FLog.i(TAG, "noise suppression " + (on ? "on" : "not on this phone"));
        }
        return mic;
    }
}
