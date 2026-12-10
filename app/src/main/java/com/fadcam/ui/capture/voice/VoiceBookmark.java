package com.fadcam.ui.capture.voice;

import java.util.Objects;

/**
 * A bookmark: a time in the take and an optional name (a short phrase, may be empty). Immutable.
 * {@code newAudio} is true when an overwrite replaced the audio under it, so the screen can say
 * the bookmark now points at different sound.
 */
public final class VoiceBookmark {
    public final long id;
    public final long atMs;
    public final String name;
    public final boolean newAudio;

    public VoiceBookmark(long id, long atMs, String name, boolean newAudio) {
        this.id = id;
        this.atMs = Math.max(0, atMs);
        this.name = name == null ? "" : name.trim();
        this.newAudio = newAudio;
    }

    VoiceBookmark named(String n) { return new VoiceBookmark(id, atMs, n, newAudio); }

    VoiceBookmark markedNewAudio() { return new VoiceBookmark(id, atMs, name, true); }

    @Override public boolean equals(Object o) {
        if (!(o instanceof VoiceBookmark)) return false;
        VoiceBookmark b = (VoiceBookmark) o;
        return id == b.id && atMs == b.atMs && newAudio == b.newAudio && name.equals(b.name);
    }

    @Override public int hashCode() { return Objects.hash(id, atMs, name, newAudio); }

    @Override public String toString() { return "#" + id + "@" + atMs + "'" + name + "'" + (newAudio ? "*" : ""); }
}
