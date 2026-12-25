package com.fadcam.media;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

/** Has the phone listen for a camera's take: other apps fall silent, a Bluetooth microphone gets its line. All is put back after. */
public final class SoundRoute {
    private static final String TAG = "SoundRoute";

    @Nullable private final AudioManager am;
    private final AudioManager.OnAudioFocusChangeListener others = change -> FLog.i(TAG, "another app's sound: " + change);
    private final boolean bluetooth;
    private int mode;
    private boolean loud, taken;
    @Nullable private Object asked;

    public SoundRoute(@NonNull Context c, boolean bluetooth) {
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        this.bluetooth = bluetooth;
    }

    @SuppressWarnings("deprecation")
    public void take() {
        if (am == null || taken) return;
        taken = true;
        mode = am.getMode();
        loud = am.isSpeakerphoneOn();
        try {
            if (bluetooth) {
                am.startBluetoothSco();
                am.setBluetoothScoOn(true);
            }
            am.setMode(bluetooth ? AudioManager.MODE_IN_COMMUNICATION : AudioManager.MODE_NORMAL);
            am.setSpeakerphoneOn(!bluetooth);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                AudioFocusRequest r = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                        .setOnAudioFocusChangeListener(others).build();
                am.requestAudioFocus(r);
                asked = r;
            } else {
                am.requestAudioFocus(others, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (RuntimeException e) {      // the take has its sound without this too
            FLog.w(TAG, "The phone's sound stays as it is", e);
        }
    }

    @SuppressWarnings("deprecation")
    public void giveBack() {
        if (am == null || !taken) return;
        taken = false;
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && asked != null) am.abandonAudioFocusRequest((AudioFocusRequest) asked);
            else am.abandonAudioFocus(others);
            am.setMode(mode);
            am.setSpeakerphoneOn(loud);
            if (bluetooth) {
                am.stopBluetoothSco();
                am.setBluetoothScoOn(false);
            }
        } catch (RuntimeException e) {
            FLog.w(TAG, "The phone's sound could not be put back", e);
        }
        asked = null;
    }
}
