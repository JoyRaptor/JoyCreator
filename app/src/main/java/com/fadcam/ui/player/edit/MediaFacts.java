package com.fadcam.ui.player.edit;

import java.util.Locale;

/**
 * What a recipe needs to know about the file being edited, read once before the edit (FFprobe on the phone). The
 * picture size is as it SHOWS, with the phone's rotation already applied (FFmpeg turns the picture upright when it
 * reads it). Pure data.
 */
public final class MediaFacts {
    public final long durationMs;
    /** Shown size (rotation applied); 0 for a sound file. */
    public final int width, height;
    public final double fps;
    public final boolean hasVideo, hasAudio;
    /** Bits per second of the picture, 0 when unknown. */
    public final long videoBitrate;
    /** "aac", "opus", "mp3" ... lower case, "" when unknown or none. */
    public final String audioCodec;
    public final long sizeBytes;
    /** The source file's ending, lower case, without the dot ("mp4", "m4a", "wav"). */
    public final String ext;

    public MediaFacts(long durationMs, int width, int height, double fps, boolean hasVideo, boolean hasAudio,
                      long videoBitrate, String audioCodec, long sizeBytes, String ext) {
        this.durationMs = durationMs;
        this.width = width;
        this.height = height;
        this.fps = fps > 0 && fps < 1000 ? fps : 30;
        this.hasVideo = hasVideo;
        this.hasAudio = hasAudio;
        this.videoBitrate = videoBitrate;
        this.audioCodec = audioCodec == null ? "" : audioCodec.toLowerCase(Locale.ROOT);
        this.sizeBytes = sizeBytes;
        this.ext = ext == null ? "" : ext.toLowerCase(Locale.ROOT);
    }

    public double seconds() { return durationMs / 1000.0; }

    /** A sound file (or a video with no picture). */
    public boolean soundOnly() { return !hasVideo; }

    @Override public String toString() {
        return String.format(Locale.ROOT, "%d ms %dx%d %.2f fps video=%s audio=%s(%s) %d b/s %d bytes .%s",
                durationMs, width, height, fps, hasVideo, hasAudio, audioCodec, videoBitrate, sizeBytes, ext);
    }
}
