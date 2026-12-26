package cc.joycreator.portal;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;

import com.fadcam.FLog;

/**
 * Plays what the far computer plays: 48 kHz, stereo, 16 bit, in pieces of 5 ms. A little is kept waiting to even out
 * the link; when too much waits, the oldest goes, so that the sound never falls behind the picture.
 */
final class PortalSound {

    private static final int RATE = 48000;
    private final AudioManager manager;
    private final Runnable taken;
    private final PortalSoundQueue queue = new PortalSoundQueue();
    private final AudioManager.OnAudioFocusChangeListener focus = this::focus;
    private AudioFocusRequest request;
    private volatile boolean on, hushed;
    private Thread thread;

    /** @param taken called when another app took the sound over for good */
    PortalSound(Context c, Runnable taken) {
        manager = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        this.taken = taken;
    }

    private static AudioAttributes kind() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build();
    }

    void start() {
        if (on) return;
        on = true;
        hushed = false;
        queue.clear();
        if (manager != null) {
            if (Build.VERSION.SDK_INT >= 26) {
                request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(kind()).setOnAudioFocusChangeListener(focus).build();
                manager.requestAudioFocus(request);
            } else {
                manager.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        }
        if (manager != null && manager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            // turned all the way down: show the slider, else it seems broken
            manager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_SAME, AudioManager.FLAG_SHOW_UI);
        }
        thread = new Thread(this::play, "portal-sound");
        thread.start();
    }

    void stop() {
        if (!on) return;
        on = false;
        thread.interrupt();
        thread = null;
        if (manager == null) return;
        if (Build.VERSION.SDK_INT >= 26) manager.abandonAudioFocusRequest(request);
        else manager.abandonAudioFocus(focus);
    }

    private void focus(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            if (on) taken.run();
        } else {                                    // a call or a spoken direction: quiet until it is over
            hushed = change != AudioManager.AUDIOFOCUS_GAIN;
        }
    }

    /** From the engine's thread. */
    void piece(byte[] pcm) {
        if (on && !hushed) queue.put(pcm);
    }

    private void play() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
        AudioFormat form = new AudioFormat.Builder().setSampleRate(RATE)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
        int least = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT);
        AudioTrack track = null;
        try {
            AudioTrack.Builder b = new AudioTrack.Builder().setAudioAttributes(kind()).setAudioFormat(form)
                    .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(least, 4 * 960));
            if (Build.VERSION.SDK_INT >= 26) b.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY);
            track = b.build();
            track.play();
            while (on) {
                byte[] pcm = queue.take();
                if (track.write(pcm, 0, pcm.length) < 0) break;
            }
        } catch (InterruptedException e) {
            // told to stop
        } catch (RuntimeException e) {
            FLog.w("Portal", "the sound could not be played");
        } finally {
            if (track != null) track.release();
        }
    }
}
