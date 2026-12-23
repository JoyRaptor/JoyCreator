package com.fadcam.ui.faditor.export;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Sending just the sound (W1-P014, pick H2): which kind of file, and how loud. Everything but a plain M4A is made in one
 * go from the exact mix, before anything squeezed it ({@link MixTap}): a WAV is what was heard, not an unpacked M4A, and
 * loudness is measured on the whole mix. Pure Java: the commands are tested against a real FFmpeg.
 */
public final class SoundFile {
    /** What a listener's phone needs is well under this; what an ear could tell is too. */
    public static final int KBPS = 192;
    /** What podcast players expect. */
    public static final int PODCAST_LUFS = -16;
    private static final double PEAK = -1.5, RANGE = 11;

    public enum Kind {
        M4A("m4a"), MP3("mp3"), WAV("wav");

        @NonNull public final String ext;

        Kind(@NonNull String ext) { this.ext = ext; }
    }

    @NonNull public final Kind kind;
    public final boolean podcast;

    public SoundFile(@NonNull Kind kind, boolean podcast) {
        this.kind = kind;
        this.podcast = podcast;
    }

    /** For an intent or a preference: "mp3-podcast". */
    @NonNull public String id() { return kind.ext + (podcast ? "-podcast" : ""); }

    @Nullable
    public static SoundFile of(@Nullable String id) {
        if (id != null) for (Kind k : Kind.values()) if (id.startsWith(k.ext)) return new SoundFile(k, id.endsWith("-podcast"));
        return null;
    }

    /** The phone's own encoder writes a plain M4A; anything else is made from the mix. */
    boolean fromMix() { return kind != Kind.M4A || podcast; }

    /** About how big it gets; an M4A of a simple sound comes out smaller. */
    public static long bytes(@NonNull Kind kind, long ms) { return ms * (kind == Kind.WAV ? 192 : KBPS / 8); }

    /** What the mix of this long takes on the phone while the file is made. */
    static long mixBytes(long ms) { return ms * 192; }

    @NonNull
    private static String from(@NonNull String mix, int rate, int channels) {
        return String.format(Locale.US, "-y -f s16le -ar %d -ac %d -i \"%s\"", rate, channels, mix);
    }

    /** Listens to all of it; what it says goes to {@code LoudnessAnalyzer.applyParams}. */
    @NonNull
    public static String measure(@NonNull String mix, int rate, int channels) {
        return from(mix, rate, channels) + String.format(Locale.US, " -af loudnorm=I=%d:TP=%.1f:LRA=%.0f:print_format=json -f null -", PODCAST_LUFS, PEAK, RANGE);
    }

    /** @param measured from {@link #measure}, null = leave it as loud as it is */
    @NonNull
    public String write(@NonNull String mix, int rate, int channels, @NonNull String out, @Nullable String measured) {
        String loud = measured == null ? "" : String.format(Locale.US, " -af \"loudnorm=%s:linear=true:I=%d:TP=%.1f:LRA=%.0f,aresample=%d\"",
                measured, PODCAST_LUFS, PEAK, RANGE, rate);
        String as = kind == Kind.MP3 ? "-c:a libmp3lame -b:a " + KBPS + "k -f mp3" : kind == Kind.WAV ? "-c:a pcm_s16le -f wav"
                : "-c:a aac -b:a " + KBPS + "k -movflags +faststart -f mp4";
        return from(mix, rate, channels) + loud + " " + as + " \"" + out + "\"";
    }
}
