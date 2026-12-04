package com.fadcam.joyfolder.studio;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "Start a project" from shared files: what goes where. Pictures and clips make the main strip in the
 * order they were shared; sounds go on the sound lane, one after another. A sound is never put on the
 * main strip as if it were a video.
 *
 * <p>Pure Java so the harness pins the rule ({@code run-sharedstart.sh}).</p>
 */
public final class SharedStart {

    private SharedStart() {}

    public enum Kind { PICTURE, VIDEO, SOUND }

    /** The kind from a file's MIME type, else from its name; anything unknown is treated as a video. */
    public static Kind kindOf(String mime, String name) {
        if (mime != null) {
            if (mime.startsWith("image/")) return Kind.PICTURE;
            if (mime.startsWith("audio/")) return Kind.SOUND;
            if (mime.startsWith("video/")) return Kind.VIDEO;
        }
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        String ext = n.substring(n.lastIndexOf('.') + 1);
        switch (ext) {
            case "jpg": case "jpeg": case "png": case "webp": case "gif": case "bmp": case "heic": case "heif":
                return Kind.PICTURE;
            case "mp3": case "m4a": case "aac": case "wav": case "ogg": case "opus": case "flac": case "amr":
                return Kind.SOUND;
            default:
                return Kind.VIDEO;
        }
    }

    /** One piece of the new project: which shared file ({@code index}) and where it sits. */
    public static final class Piece {
        public final int index;
        public final Kind kind;
        /** Sound pieces: where on the timeline it starts. Strip pieces follow each other. */
        public final long startMs;
        public final long durationMs;

        Piece(int index, Kind kind, long startMs, long durationMs) {
            this.index = index;
            this.kind = kind;
            this.startMs = startMs;
            this.durationMs = durationMs;
        }
    }

    public static final class Plan {
        public final List<Piece> strip = new ArrayList<>();
        public final List<Piece> sounds = new ArrayList<>();
    }

    /**
     * @param kinds      the shared files' kinds, in shared order
     * @param durationMs each file's length; 0 or less when unreadable (ignored for pictures)
     * @param pictureMs  how long a picture holds
     * <p>An unreadable clip or sound is left out. With pictures only on the strip and sounds that run
     * longer, the last picture holds until the sound ends.</p>
     */
    public static Plan plan(List<Kind> kinds, long[] durationMs, long pictureMs) {
        Plan p = new Plan();
        long stripMs = 0;
        long soundMs = 0;
        boolean anyVideo = false;
        for (int i = 0; i < kinds.size(); i++) {
            Kind k = kinds.get(i);
            if (k == Kind.PICTURE) {
                p.strip.add(new Piece(i, k, stripMs, pictureMs));
                stripMs += pictureMs;
            } else if (durationMs[i] > 0) {
                if (k == Kind.VIDEO) {
                    anyVideo = true;
                    p.strip.add(new Piece(i, k, stripMs, durationMs[i]));
                    stripMs += durationMs[i];
                } else {
                    p.sounds.add(new Piece(i, k, soundMs, durationMs[i]));
                    soundMs += durationMs[i];
                }
            }
        }
        if (!anyVideo && !p.strip.isEmpty() && soundMs > stripMs) {
            Piece last = p.strip.remove(p.strip.size() - 1);
            p.strip.add(new Piece(last.index, last.kind, last.startMs, last.durationMs + soundMs - stripMs));
        }
        return p;
    }
}
