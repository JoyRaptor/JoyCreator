package com.fadcam.ui.capture.voice;

/** Everything a voice recording is at one moment: the take and its bookmarks. Immutable; one undo snapshot. */
public final class VoiceState {
    public static final VoiceState EMPTY = new VoiceState(VoiceTake.EMPTY, VoiceBookmarks.EMPTY);

    public final VoiceTake take;
    public final VoiceBookmarks bookmarks;

    public VoiceState(VoiceTake take, VoiceBookmarks bookmarks) {
        this.take = take;
        this.bookmarks = bookmarks;
    }

    @Override public boolean equals(Object o) {
        if (!(o instanceof VoiceState)) return false;
        VoiceState s = (VoiceState) o;
        return take.equals(s.take) && bookmarks.equals(s.bookmarks);
    }

    @Override public int hashCode() { return take.hashCode() * 31 + bookmarks.hashCode(); }

    @Override public String toString() { return take + " " + bookmarks; }
}
