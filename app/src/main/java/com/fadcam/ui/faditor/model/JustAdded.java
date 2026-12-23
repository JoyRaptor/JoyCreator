package com.fadcam.ui.faditor.model;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where a new clip goes on the film (owner, 12-23), one rule for every way in: Add, the asset browser, black clips, Joybot.
 *
 * <ul>
 *   <li><b>Just added something, playhead not moved since:</b> right after it, anywhere in the film. A brand new project counts
 *       as just added, so four adds come out in the order they were made.</li>
 *   <li><b>The person moved the playhead</b> (scrubbed, tapped, played): the cut nearest to it.</li>
 * </ul>
 *
 * <p><b>Undo needs no hook here.</b> Each spot remembers the one before it, and a spot counts only while its clip is in the
 * film. Undo takes the clip out, so the spot before it holds again; Redo puts the clip back, and its own spot with it.
 *
 * <p>Kept per project for as long as the app runs, so Joybot, which works on its own copy of the project, shares it with the
 * editor and a rebuilt editor screen still knows it. Clips are remembered by id for the same reason.
 */
public final class JustAdded {

    private static final Map<String, JustAdded> ALL = new HashMap<>();

    @NonNull
    public static synchronized JustAdded of(@NonNull String projectId) {
        JustAdded j = ALL.get(projectId);
        if (j == null) ALL.put(projectId, j = new JustAdded());
        return j;
    }

    private static final class Spot {
        final String clipId;
        @Nullable final Spot before;

        Spot(String clipId, @Nullable Spot before) { this.clipId = clipId; this.before = before; }
    }

    @Nullable private Spot top;
    private boolean brandNew;
    /** The playhead when the editor last handed the project over; -1 = never open in this run of the app. */
    private long playheadMs = -1;

    /** The project was made just now: its first opening counts as just added. */
    public synchronized void made() { brandNew = true; }

    /** The project was opened. An existing film starts by the playhead; a new one after what it was made with. */
    public synchronized void opened(@NonNull Timeline tl) {
        top = null;
        int n = SpineTail.realClipCount(tl);
        if (brandNew && n > 0) top = new Spot(tl.getClip(n - 1).getId(), null);
        brandNew = false;
    }

    public synchronized void added(@NonNull Clip clip) { top = new Spot(clip.getId(), top); }

    /** Several at once, in film order. */
    public synchronized void added(@NonNull List<Clip> clips) { for (Clip c : clips) added(c); }

    /** The person moved the playhead: from here the playhead decides, until the next add. */
    public synchronized void playheadMoved() { top = null; }

    public synchronized void setPlayheadMs(long ms) { playheadMs = ms; }

    /** The place after the clip just added, or -1 when the playhead decides. */
    public synchronized int indexAfter(@NonNull Timeline tl) {
        int n = SpineTail.realClipCount(tl);
        for (Spot s = top; s != null; s = s.before) {
            for (int i = 0; i < n; i++) if (s.clipId.equals(tl.getClip(i).getId())) return i + 1;
        }
        return -1;
    }

    /** Where the next clip goes with the playhead at {@code atMs}. */
    public int indexFor(@NonNull Timeline tl, long atMs) {
        int after = indexAfter(tl);
        return after >= 0 ? after : nearestCut(tl, atMs);
    }

    /** {@link #indexFor(Timeline, long)} for Joybot, who has no playhead: the editor's last one, or the end of the film. */
    public int indexFor(@NonNull Timeline tl) {
        long at;
        synchronized (this) { at = playheadMs; }
        return indexFor(tl, at < 0 ? Long.MAX_VALUE : at);
    }

    /**
     * The cut nearest {@code ms}: in the first half of a clip = before it, in the second half = after it. Reads the timeline's
     * own starts and spans (loops, overlaps and speed included), the numbers the tape is drawn from. Never after the automatic
     * black under a long song: that black belongs at the very end.
     */
    public static int nearestCut(@NonNull Timeline tl, long ms) {
        int n = SpineTail.realClipCount(tl);
        for (int i = 0; i < n; i++) if (ms < tl.getClipStartMs(i) + tl.getClipSpanMs(i) / 2) return i;
        return n;
    }
}
