import com.fadcam.ui.faditor.model.Clip;
import com.fadcam.ui.faditor.model.PreviewClock;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.List;

/** What stands round the editor screen's playing tick in CutSkipTest: a player that can be late over a cut, and the timeline view. */
abstract class CutSkipStage {
    static final String TAG = "FaditorEditor";
    static final long CUT_JUMP_SETTLE_MS = 30L;

    static final class FLog {
        static void d(String t, String m) {}
        static void w(String t, String m) {}
    }

    static final class Project {
        final Timeline timeline;
        Project(Timeline t) { timeline = t; }
        Timeline getTimeline() { return timeline; }
    }

    /**
     * The one player that holds every clip, as the red emulator run shows it (53028243040): at a cut its clock runs on in the clip it
     * was in, and only {@link #late} ms after the clip's end does it say that it is in the next one, counting from that clip's
     * start with the time it has run over. A seam it never tells of is {@code late = NEVER}.
     */
    final class Player {
        static final long NEVER = Long.MAX_VALUE;
        long late;
        boolean gapless = true, playing = true;
        int in;                 // the clip it is in
        double at;              // film ms in that clip, a loop's passes added up
        float speed = 1f;       // the speed it runs at
        String loaded;          // the clip the editor last told the manager of
        boolean frameKnown = true;   // false: nothing drawn since the last jump, as when a picture stood there and a film clip is still to come
        long skippedTo = -1, brought = -1;
        String broughtTo;

        Clip clip() { return project.getTimeline().getClip(in); }
        float speedOf(Clip c) { return c.getSpeedMultiplier() > 0 ? c.getSpeedMultiplier() : 1f; }
        long lengthOf(Clip c) { return Math.round(c.getVisualDurationMs() * (double) speedOf(c)); }

        /** The wall's clock goes on by {@code ms}. */
        void run(long ms) {
            if (!playing) return;
            at += ms * (double) speed;
            while (in + 1 < project.getTimeline().getClipCount() && late != NEVER
                    && (at - lengthOf(clip())) / speedOf(clip()) >= late) {
                double over = (at - lengthOf(clip())) / speedOf(clip());
                in++;
                at = over * speedOf(clip());
                speed = speedOf(clip());
                onGaplessSeam(in, true);
            }
        }

        /** The moment of the film it plays. */
        long film() { return project.getTimeline().getClipStartMs(in) + Math.round((long) at / (double) speedOf(clip())); }

        boolean isGapless() { return gapless; }
        boolean isPlaying() { return playing; }
        boolean getPlayWhenReady() { return playing; }
        long getCurrentPosition() { return (long) at; }
        long getCurrentTimelineMs(Timeline t) { return film(); }
        String getLoadedClipId() { return loaded; }
        String getPlayingClipId() { return clip().getId(); }
        void syncGaplessCurrentClip(Clip c) { loaded = c.getId(); }
        void setVolume(float v) {}
        void setPlaybackSpeed(float s, boolean pitch) { speed = s; }
        void setExactSeek(boolean exact) {}
        void seekTo(long ms) { at = ms; skippedTo = ms; }
        boolean bringTo(Clip c, long ms) {
            broughtTo = c.getId();
            brought = ms;
            in = project.getTimeline().indexOfClip(c);
            at = ms;
            onGaplessSeam(in, false);
            return true;
        }
        boolean restsOnDrawnFrame() { return true; }
        boolean restOnDrawnFrame() { if (frameKnown) at = Math.min(at, lengthOf(clip()) - 33); return true; }
    }

    /** EditorTimelineView's playhead, by its own rules (setPlayheadFraction, getSegmentAtPlayhead). */
    final class View {
        long head, lowest = Long.MAX_VALUE;   // lowest: also where it stood between two ticks
        int selected;
        long getPlayheadPositionMs() { return head; }
        void setPlayheadPositionMs(long ms) { head = ms; lowest = Math.min(lowest, ms); }
        void setPlayheadDrawOffsetMs(int ms) {}
        void setSelectedIndex(int i) { selected = i; }
        void setTimeline(Timeline t, int i) { selected = i; }
        void setTrimFromClip(Clip c) {}
        int getSegmentAtPlayhead() { return PreviewClock.clipAt(project.getTimeline(), head); }
        void setPlayheadFraction(float part) {
            Clip c = project.getTimeline().getClip(selected);
            long file = (long) (part * c.getSourceDurationMs());
            long past = file - c.getOutPointMs();
            long glide = past > 0 && past <= 500 ? PreviewClock.editorSpan(c.getSpeedMultiplier(), past) : 0;
            long into = Math.max(c.getInPointMs(), Math.min(file, c.getOutPointMs())) - c.getInPointMs();
            head = Math.min(project.getTimeline().getVideoTrackDurationMs(), project.getTimeline().getClipStartMs(selected)
                    + PreviewClock.editorSpan(c.getSpeedMultiplier(), into) + glide);
            lowest = Math.min(lowest, head);
        }
    }

    interface Pip { boolean isEmpty(); void setPlayheadMs(long ms, boolean plays); }

    Project project;
    final Player playerManager = new Player();
    final View editorTimeline = new View();
    int selectedClipIndex;
    String selectedClipId, transformSpineClipId, seamBroughtOn;
    long pendingSkipSeekTarget = -1, loopVisualOffsetMs, lastPlayheadAbsoluteMs;
    float lastUserPlayheadFraction;
    boolean transitionPlaybackActive, audioTailActive, userDragging;
    final Pip overlayVideoLayer = null;

    /** What the tick told: the seams with their clip's look and sound, and the clock everything timed to the film goes by. */
    final List<Integer> seams = new ArrayList<>();
    long shownMs = -1;

    abstract void onGaplessSeam(int newIndex, boolean autoAdvance);
    abstract long getAbsolutePlayheadMs(long inClip);

    void applyPreviewColorGrade(Clip c) { seams.add(project.getTimeline().indexOfClip(c)); }
    void updateCurrentTimeDisplay(long inClip) { shownMs = getAbsolutePlayheadMs(inClip); }
    void setPlayheadPositionMsWithLatency(long ms) { editorTimeline.setPlayheadPositionMs(ms); }
    float volumeOf(Timeline t, Clip c) { return 1f; }
    void exitTransformMode() {}
    boolean isMissing(Clip c) { return false; }
    void hideImagePreview() {}
    void showImagePreview(Object uri) {}
    void hideMissingOverlay() {}
    void showMissingOverlay(Clip c) {}
    void refreshToolRow() {}
    void updatePreviewTransforms() {}
    boolean filmWantsToPlay() { return playerManager.playing; }
    boolean stillHolds() { return false; }
    void seekAudioPlayersTo(long ms) {}
    void seekAudioPlayersToPlayhead() {}
    void awaitPicture() {}
    void pauseAudioPlayer() {}
    void updatePlayPauseButton(boolean plays) {}
    /** The exact seeks to the playhead's own frame. */
    int soughtAtHead;
    boolean seekExactAtPlayhead() { soughtAtHead++; return true; }
}
