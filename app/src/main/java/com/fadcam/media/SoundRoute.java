package com.fadcam.media;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.FLog;

/** Has the phone listen for a take: a Bluetooth microphone gets its line, and for a camera other apps fall silent. All is put back after. */
public final class SoundRoute {
    private static final String TAG = "SoundRoute";

    @Nullable private final AudioManager am;
    private final AudioManager.OnAudioFocusChangeListener others = change -> FLog.i(TAG, "another app's sound: " + change);
    private final boolean bluetooth, alone;
    private int mode;
    private boolean loud, taken;
    @Nullable private Object asked;

    /** @param alone other apps' sound is not wanted in it */
    public SoundRoute(@NonNull Context c, boolean bluetooth, boolean alone) {
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        this.bluetooth = bluetooth;
        this.alone = alone;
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
            if (!alone) return;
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
    public synchronized void giveBack() {
        if (am == null || !taken) return;
        taken = false;
        try {
            if (bluetooth) {
                am.stopBluetoothSco();
                am.setBluetoothScoOn(false);
            }
            if (!alone) return;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && asked != null) am.abandonAudioFocusRequest((AudioFocusRequest) asked);
            else am.abandonAudioFocus(others);
            am.setMode(mode);
            am.setSpeakerphoneOn(loud);
        } catch (RuntimeException e) {
            FLog.w(TAG, "The phone's sound could not be put back", e);
        }
        asked = null;
    }
}
