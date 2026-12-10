package com.fadcam.ui.capture.voice;

/**
 * Which visualizer look the voice recorder shows, as saved in its settings: "bars" (the built-in
 * default), "studio:ID" (a Studio visualizer style) or "vislab:ID" (a VisLab look). Anything
 * unreadable falls back to bars. Pure.
 */
public final class VoiceLookKey {
    public enum Kind { BARS, STUDIO, VISLAB }

    public static final String BARS = "bars";
    private static final String STUDIO_PREFIX = "studio:", VISLAB_PREFIX = "vislab:";

    public final Kind kind;
    /** The style or look id; empty for bars. */
    public final String id;

    private VoiceLookKey(Kind kind, String id) {
        this.kind = kind;
        this.id = id;
    }

    public static VoiceLookKey parse(String key) {
        if (key != null) {
            if (key.startsWith(STUDIO_PREFIX) && key.length() > STUDIO_PREFIX.length()) {
                return new VoiceLookKey(Kind.STUDIO, key.substring(STUDIO_PREFIX.length()));
            }
            if (key.startsWith(VISLAB_PREFIX) && key.length() > VISLAB_PREFIX.length()) {
                return new VoiceLookKey(Kind.VISLAB, key.substring(VISLAB_PREFIX.length()));
            }
        }
        return new VoiceLookKey(Kind.BARS, "");
    }

    public static String studio(String id) { return STUDIO_PREFIX + id; }

    public static String vislab(String id) { return VISLAB_PREFIX + id; }

    public String key() {
        switch (kind) {
            case STUDIO: return studio(id);
            case VISLAB: return vislab(id);
            default: return BARS;
        }
    }
}
