package com.fadcam.vislab.audio;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Build;

import androidx.annotation.NonNull;

/**
 * The room's turn at the phone's sound (Android's audio focus). A call or an alarm: the song waits, and goes on after it.
 * Another player started: it stops until the person presses play. Main thread.
 */
public final class SoundTurn {

    public interface Listener {
        /** Something short needs the sound: wait ({@code true}), or go on again. */
        void hush(boolean on);

        /** Another player has the sound for good. */
        void lost();
    }

    private final AudioManager am;
    private final Listener listener;
    private final AudioManager.OnAudioFocusChangeListener changes = this::changed;
    private AudioFocusRequest request;
    private boolean mine, hushed;

    public SoundTurn(@NonNull Context c, @NonNull Listener l) {
        am = (AudioManager) c.getApplicationContext().getSystemService(Context.AUDIO_SERVICE);
        listener = l;
    }

    /** True while a call or the like has the sound and the room's turn comes again after it. */
    public boolean hushed() {
        return hushed;
    }

    /** The room starts playing. */
    public void take() {
        if (mine) return;
        mine = true;
        hushed = false;
        int got;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (request == null) {
                request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        .setAcceptsDelayedFocusGain(true)      // opened during a call: the turn comes when it ends
                        .setOnAudioFocusChangeListener(changes)
                        .build();
            }
            got = am.requestAudioFocus(request);
            if (got == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) hush(true);
        } else {
            am.requestAudioFocus(changes, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
    }

    /** The room is quiet by its own choice: others may have the sound. */
    public void give() {
        if (!mine) return;
        mine = false;
        hushed = false;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) am.abandonAudioFocusRequest(request);
        else am.abandonAudioFocus(changes);
    }

    private void hush(boolean on) {
        if (hushed == on) return;
        hushed = on;
        listener.hush(on);
    }

    private void changed(int change) {
        if (!mine) return;                                       // (a word on its way when the turn was given up)
        if (change == AudioManager.AUDIOFOCUS_GAIN) hush(false);
        else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) hush(true);
        else if (change == AudioManager.AUDIOFOCUS_LOSS) {
            give();
            listener.lost();
        }                                                        // (a short sound over it, "may duck": Android turns the song down itself)
    }
}
