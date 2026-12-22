package cc.joycreator.remote;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

import com.fadcam.FLog;

/**
 * "Ring this phone" from a browser: a two-tone call that plays until someone stops it, from the browser or from the
 * Remote notice on the phone. It sounds as an alarm, at the alarm's own loudness turned right up, so a phone with its
 * media sound at nothing is still found; the loudness goes back afterwards. The sound is made here, not a file.
 */
public final class RemoteRing {

    private static final int RATE = 22050;

    private final Context app;
    private AudioTrack track;
    private int before = -1;

    public RemoteRing(Context c) {
        app = c.getApplicationContext();
    }

    public synchronized boolean ringing() {
        return track != null;
    }

    public synchronized boolean start() {
        if (track != null) return true;
        try {
            short[] sound = sound();
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(sound.length * 2).build();
            t.write(sound, 0, sound.length);
            t.setLoopPoints(0, sound.length, -1);
            loud();
            t.play();
            track = t;
            return true;
        } catch (RuntimeException e) {
            FLog.w("RemoteRing", "Cannot ring: " + e);
            quiet();
            return false;
        }
    }

    public synchronized void stop() {
        if (track == null) return;
        try {
            track.stop();
        } catch (IllegalStateException ignored) {
            // it never began
        }
        track.release();
        track = null;
        quiet();
    }

    private void loud() {
        AudioManager am = app.getSystemService(AudioManager.class);
        if (am == null) return;
        try {
            int was = am.getStreamVolume(AudioManager.STREAM_ALARM);
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
            before = was;
        } catch (SecurityException e) {
            // Do not disturb: it rings as loud as the owner's alarms do
        }
    }

    private void quiet() {
        AudioManager am = app.getSystemService(AudioManager.class);
        if (am == null || before < 0) return;
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, before, 0);
        } catch (SecurityException ignored) {
            // it was allowed a moment ago; the owner changed it since
        }
        before = -1;
    }

    /** Two calls of high and low, then a breath: 1.6 seconds, looped. */
    static short[] sound() {
        short[] s = new short[RATE * 16 / 10];
        double turn = 0;
        for (int i = 0; i < s.length; i++) {
            double t = i / (double) RATE;
            int note = (int) (t / 0.25);                         // a quarter second each, four of them
            turn += 2 * Math.PI * (note % 2 == 0 ? 988 : 740) / RATE;
            double in = t - note * 0.25, edge = Math.min(1, Math.min(in, 0.25 - in) / 0.01);   // no clicks
            double v = Math.sin(turn) + 0.4 * Math.sin(3 * turn);
            s[i] = note < 4 ? (short) (v / 1.4 * edge * 30000) : 0;
        }
        return s;
    }
}
