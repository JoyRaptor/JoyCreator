package com.fadcam.ui.library;

import java.util.Locale;

/**
 * LIB-m1 / LIB-m2 (owner, 12-17): keep a part of a video as its own file, beside the video in the Library. Pure: the
 * names and the FFmpeg arguments ({@code tools/jvm-harness/run-videokeep.sh}).
 *
 * <ul>
 *   <li><b>The sound</b>, as M4A or MP3: {@code "Lecture 3 - sound.m4a"}. M4A copies the video's own AAC sound as it
 *       is (no second encode, no loss, done in a moment); any other sound is encoded to AAC. MP3 is encoded with
 *       libmp3lame, which our FFmpeg build ({@code ffmpeg-kit-full-6.0}) carries.</li>
 *   <li><b>A frame</b>, as PNG or JPG: {@code "Lecture 3 @ 01m23.456s.png"}: the exact moment to the millisecond,
 *       zero-padded so a folder sorts the frames of one video in time order, and safe in any file system.</li>
 * </ul>
 */
public final class VideoKeep {

    private VideoKeep() {}

    public enum Sound {
        M4A("m4a", "audio/mp4"), MP3("mp3", "audio/mpeg");
        public final String ext, mime;
        Sound(String ext, String mime) { this.ext = ext; this.mime = mime; }
    }

    public enum Picture {
        PNG("png", "image/png"), JPG("jpg", "image/jpeg");
        public final String ext, mime;
        Picture(String ext, String mime) { this.ext = ext; this.mime = mime; }
    }

    /** The video's name without its extension, with the characters no file system takes made plain. */
    public static String base(String videoName) {
        String b = videoName == null ? "" : videoName.trim();
        int dot = b.lastIndexOf('.');
        if (dot > 0) b = b.substring(0, dot);
        b = b.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_").trim();
        return b.isEmpty() ? "Video" : b;
    }

    /** {@code "Lecture 3 - sound.m4a"}. */
    public static String soundName(String videoName, Sound kind) {
        return base(videoName) + " - sound." + kind.ext;
    }

    /** {@code "Lecture 3 @ 01m23.456s.png"}; an hour or more reads {@code 1h02m03.004s}. */
    public static String frameName(String videoName, long positionMs, Picture kind) {
        long ms = Math.max(0L, positionMs);
        long h = ms / 3_600_000L, m = (ms / 60_000L) % 60, s = (ms / 1000L) % 60, f = ms % 1000L;
        String at = h > 0
                ? String.format(Locale.ROOT, "%dh%02dm%02d.%03ds", h, m, s, f)
                : String.format(Locale.ROOT, "%02dm%02d.%03ds", m, s, f);
        return base(videoName) + " @ " + at + "." + kind.ext;
    }

    /** True when the video's sound can go into an M4A as it is (AAC in any of its spellings). */
    public static boolean copiesAsIs(String audioMime) {
        if (audioMime == null) return false;
        String m = audioMime.toLowerCase(Locale.ROOT);
        return m.equals("audio/mp4a-latm") || m.equals("audio/aac") || m.equals("audio/mp4a") || m.startsWith("audio/aac");
    }

    /**
     * The FFmpeg command: the first sound track only, no picture, no subtitles, the video's metadata kept.
     *
     * @param in        a path or an FFmpeg SAF parameter for the video
     * @param out       a path for the new file
     * @param audioMime the video's sound track (MediaExtractor's mime), null when unknown
     */
    public static String soundCommand(String in, String out, Sound kind, String audioMime) {
        String codec;
        if (kind == Sound.MP3) codec = "-c:a libmp3lame -q:a 2";
        else if (copiesAsIs(audioMime)) codec = "-c:a copy";
        else codec = "-c:a aac -b:a 192k";
        String box = kind == Sound.M4A ? " -movflags +faststart -f mp4" : " -f mp3";
        return "-y -i " + quote(in) + " -map 0:a:0 -vn -sn -dn -map_metadata 0 " + codec + box + " " + quote(out);
    }

    static String quote(String s) {
        return "\"" + s.replace("\"", "\\\"") + "\"";
    }
}
