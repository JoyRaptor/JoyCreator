package com.fadcam.ui.faditor.model;

/**
 * How a project's film is written. Size, quality and kind of file are saved with the project under these very words
 * (ProjectStorage), so a word here is never renamed. The rest is asked for one export and forgotten.
 */
public class ExportSettings {

    /** The film's size; ORIGINAL leaves it as filmed. */
    public enum Resolution { ORIGINAL, FHD_1080P, HD_720P, SD_480P }

    /** How much room the video may take. */
    public enum Quality { HIGH, MEDIUM, LOW }

    public enum Format { MP4, WEBM }

    private Resolution resolution = Resolution.ORIGINAL;
    private Quality quality = Quality.HIGH;
    private Format format = Format.MP4;

    /**
     * One-button audio cleanup: when on, the exported file gets a post-pass that
     * removes background noise, smooths dynamics, and performs two-pass loudness
     * normalization with true-peak limiting (ffmpeg highpass + afftdn + dynaudnorm
     * + two-pass loudnorm). Best for amateur footage recorded in noisy rooms or
     * with scenes at very different volumes.
     */
    private boolean cleanAudio = false;

    /** The name typed in the export window, without an ending; null or blank lets ExportManager name the file. */
    private String outputFileName = null;

    /**
     * W1-P020 stems: which part of the mix this audio-only export keeps ({@code null} = the
     * whole mix; see {@link com.fadcam.ui.faditor.export.StemPlan}) and the length every stem
     * is padded to, so all stems line up. One-shot, set in the export process; never saved.
     */
    private transient String stemKey = null;
    private transient long stemLengthMs = 0L;

    /** W1-P014 (H2): "send just the sound" as this file ({@code export.SoundFile#id}); null = as always. One-shot, never saved. */
    private transient String soundFile = null;

    /**
     * "5.1 surround sound" (W1-P019): the export writes 6-channel AAC (FL FR FC LFE BL BR)
     * instead of stereo. Off by default; the export falls back to stereo on a phone whose
     * AAC encoder cannot do six channels.
     */
    private boolean surround51 = false;

    public Resolution getResolution() { return resolution; }

    public void setResolution(Resolution r) { resolution = r; }

    public Quality getQuality() { return quality; }

    public void setQuality(Quality q) { quality = q; }

    public Format getFormat() { return format; }

    public void setFormat(Format f) { format = f; }

    public boolean isCleanAudio() { return cleanAudio; }

    public void setCleanAudio(boolean on) { cleanAudio = on; }

    public String getOutputFileName() { return outputFileName; }

    public void setOutputFileName(String name) { outputFileName = name; }

    /** The stem this export writes, or null for the normal mix. */
    public String getStemKey() { return stemKey; }

    public long getStemLengthMs() { return stemLengthMs; }

    public void setStem(String key, long lengthMs) {
        stemKey = key;
        stemLengthMs = Math.max(0L, lengthMs);
    }

    public String getSoundFile() { return soundFile; }

    public void setSoundFile(String id) { soundFile = id; }

    public boolean isSurround51() { return surround51; }

    public void setSurround51(boolean on) { surround51 = on; }

    @Override
    public String toString() {
        return resolution + " " + quality + " " + format;
    }
}
