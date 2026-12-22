package cc.joycreator.avatar.perform;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import org.json.JSONObject;

/**
 * Plays a take's voice with the take (P17): one static {@link AudioTrack} holding the whole voice, started, stopped and
 * re-started by {@link VoiceSync}'s decision every frame. The room calls {@link #frame}; everything else is inside.
 */
public final class TakeVoicePlayer {
    private AudioTrack track;
    private int rate;
    private double seconds;
    private int loadedKey;
    private boolean sounding;
    private double lastPh;

    /**
     * Once a frame. {@code voice} is the take's {@code voice} record (null: none); {@code playing} is the take playing and not recording;
     * {@code ph} is the take's clock.
     */
    public void frame(JSONObject voice, boolean playing, double ph) {
        int key = voice == null ? 0 : voice.optString("wav", "").hashCode() * 31 + voice.optInt("n");
        if (key != loadedKey) load(voice, key);
        if (track == null) {
            lastPh = ph;
            return;
        }
        double at = sounding ? track.getPlaybackHeadPosition() / (double) rate : 0;
        if (sounding && track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) sounding = false;           // it ran out by itself
        switch (VoiceSync.decide(playing, sounding, ph, lastPh, at, seconds)) {
            case PLAY_FROM:
                try {
                    track.stop();
                    track.reloadStaticData();
                    track.setPlaybackHeadPosition((int) Math.min(track.getBufferSizeInFrames() - 1, Math.max(0, Math.round(ph * rate))));
                    track.play();
                    sounding = true;
                } catch (RuntimeException e) {
                    sounding = false;
                }
                break;
            case STOP:
                try {
                    track.stop();
                } catch (RuntimeException ignored) {
                }
                sounding = false;
                break;
            default:
                break;
        }
        lastPh = ph;
    }

    private void load(JSONObject voice, int key) {
        release();
        loadedKey = key;
        Wav.Pcm p = TakeVoiceFile.read(voice);
        if (p == null || p.d.length == 0) return;
        short[] s = new short[p.d.length];
        for (int i = 0; i < s.length; i++) s[i] = (short) Math.max(-32768, Math.min(32767, Math.round(p.d[i] * 32767f)));
        try {
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(p.rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(s.length * 2)
                    .build();
            t.write(s, 0, s.length);
            track = t;
            rate = p.rate;
            seconds = p.seconds();
        } catch (RuntimeException e) {
            track = null;
        }
    }

    /** Where the sound is now, seconds, while it plays; NaN when it is not playing. The take's clock follows it (VoiceSync.follow). */
    public double heardAt() {
        if (!sounding || track == null || rate == 0) return Double.NaN;
        try {
            if (track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) return Double.NaN;
            return track.getPlaybackHeadPosition() / (double) rate;
        } catch (RuntimeException e) {
            return Double.NaN;
        }
    }

    /** Where the take's clock should be this frame, before {@link #frame} is asked: caught up with the sound, except when the loop just came round. */
    public double follow(double ph) {
        return ph < lastPh - 0.1 ? ph : VoiceSync.follow(ph, heardAt(), seconds());
    }

    /** The voice's length, seconds (0: none loaded). */
    public double seconds() {
        return track == null ? 0 : seconds;
    }

    /** Is the voice sounding now? (Checked by the emulator test.) */
    public boolean sounding() {
        return sounding && track != null && track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING;
    }

    /** Where the sound is, in seconds. */
    public double positionSeconds() {
        return track == null || rate == 0 ? 0 : track.getPlaybackHeadPosition() / (double) rate;
    }

    /** Lets go of the sound (leaving the room). */
    public void release() {
        sounding = false;
        if (track != null) {
            try {
                track.release();
            } catch (RuntimeException ignored) {
            }
        }
        track = null;
        loadedKey = 0;
    }
}
