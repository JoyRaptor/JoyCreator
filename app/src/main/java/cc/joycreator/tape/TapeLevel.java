package cc.joycreator.tape;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.AudioParams;
import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.FadeRamp;
import com.fadcam.ui.faditor.model.SoundHandOver;
import com.fadcam.ui.faditor.model.VolumeEnvelope;
import com.fadcam.ui.faditor.model.VolumeKeyframe;

import java.util.Arrays;
import java.util.List;

/**
 * How loud a sound is set, moment by moment, for the tape that is drawn of it: its level, its fades and keys, and the cross-fade
 * pills over its lane, put together as the film does it ({@code VolumeAudioProcessor}). Pan is not counted; what
 * the sound's own cards do to it is in the tape that is drawn ({@link HeardTapes}).
 * Made to be set anew for every sound that is drawn, without new memory each time.
 */
public final class TapeLevel {
    private String id = "";
    private boolean heard;
    private float level = 1f, speed = 1f;
    private long inMs, fadeInMs, fadeOutMs, lengthMs;
    private long[] times = new long[0];
    private float[] shares = new float[0];
    @Nullable private SoundHandOver handOver;

    /** @param heard false for a sound that is off: it cannot be too loud */
    @NonNull
    public TapeLevel of(@NonNull AudioParams p, boolean heard) {
        id = p.getId();
        this.heard = heard;
        level = p.getVolumeLevel();
        speed = p instanceof AudioClip ? Math.max(0.01f, p.soundSpeed()) : 1f;   // a film clip's tape is drawn on the timeline's clock
        inMs = p.getInPointMs();
        lengthMs = p.getTrimmedDurationMs();
        List<? extends VolumeKeyframe> keys = p.getVolumeKeyframes();
        if (times.length != keys.size()) {
            times = new long[keys.size()];
            shares = new float[keys.size()];
        }
        for (int i = 0; i < times.length; i++) {
            times[i] = keys.get(i).timeMs;
            shares[i] = keys.get(i).volume;
        }
        handOver = p instanceof AudioClip ? ((AudioClip) p).getHandOver() : null;
        boolean fades = p instanceof Clip && ((Clip) p).isOverlayClip();   // a film clip's own handles fade its picture only
        fadeInMs = fades ? ((Clip) p).getMasterFadeInMs() : 0;
        fadeOutMs = fades ? ((Clip) p).getMasterFadeOutMs() : 0;
        return this;
    }

    /** The sound this is the volume of. */
    @NonNull public String id() { return id; }

    public boolean heard() { return heard; }

    /** What its samples are multiplied with at a moment of its recording. */
    public float at(long sourceMs) {
        long ms = Math.round((sourceMs - inMs) / (double) speed);
        float g = level * VolumeEnvelope.gainAt(times, shares, ms, 1f);
        if (fadeInMs > 0 || fadeOutMs > 0) g *= FadeRamp.factorAt(fadeInMs, fadeOutMs, lengthMs, ms);
        return handOver == null ? g : g * handOver.at(ms);
    }

    /** The most it can be anywhere. */
    public float most() {
        float m = times.length == 0 ? 1f : 0f;
        for (float s : shares) m = Math.max(m, s);
        return level * m;
    }

    /** Another number whenever {@link #at} says something else: what was painted of the old one no longer holds. */
    public long mark() {
        long h = Float.floatToIntBits(level);
        h = h * 31 + Float.floatToIntBits(speed);
        h = h * 31 + inMs;
        h = h * 31 + lengthMs;
        h = h * 31 + fadeInMs;
        h = h * 31 + fadeOutMs;
        h = h * 31 + Arrays.hashCode(times);
        h = h * 31 + Arrays.hashCode(shares);
        return h * 31 + (handOver == null ? 0 : handOver.hashCode());
    }
}