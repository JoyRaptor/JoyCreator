package com.fadcam.ui.faditor.audio.live;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.mp3.Mp3Places;

import com.fadcam.FLog;
import com.fadcam.ui.faditor.audio.CleanSoundSource;
import com.fadcam.ui.faditor.audio.bus.AudioGroups;
import com.fadcam.ui.faditor.compositor.LayerPreviewController;
import com.fadcam.ui.faditor.compositor.PreviewMuteGate;
import com.fadcam.ui.faditor.export.AacIndex;
import com.fadcam.ui.faditor.model.AudioClip;
import com.fadcam.ui.faditor.model.TimeMap;
import com.fadcam.ui.faditor.model.Timeline;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AUD-live: the preview's sound lanes as one mix that follows the film (design in tasks/jobs/VOX-3). The pieces are laid on the
 * film's own time as the export lays them. Called on the main thread; mixing and reading have threads of their own.
 */
public final class LiveLanes implements LaneSync {
    private static final String TAG = "LiveLanes";
    /** Play waits at most this long for the first sounds, as the lane players' start did. */
    private static final long WAIT_MS = 400;
    private static final long STOP_AFTER_MS = 400, PARK_AFTER_MS = 120;

    /** Told once for each project when a sound cannot be played, on the main thread. */
    public interface Trouble { void lanesNeedAWord(boolean noOutput); }

    private final Context app;
    private final Trouble trouble;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final HandlerThread open = new HandlerThread("lane-open"), read = new HandlerThread("lane-read", Process.THREAD_PRIORITY_AUDIO), index = new HandlerThread("lane-index", Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler indexer;
    private final FilmClock clock = new FilmClock();
    private final SourceReaders readers;
    private final LaneMixer mixer;
    private final LaneOutput output;
    private final Map<String, Float> gates = new ConcurrentHashMap<>();
    /** All lanes shut from outside (a voiceover is being recorded). */
    private final List<FilePieceSound> sounding = Collections.synchronizedList(new ArrayList<>());
    private final Set<String> asked = new HashSet<>(), counted = new HashSet<>();

    @Nullable private Timeline timeline;
    private List<AudioClip> clips = Collections.emptyList();
    private List<LanePiece> pieces = Collections.emptyList();
    @Nullable private TimeMap map;
    private boolean closed, told;
    private int generation;
    private long stoppedAt;
    /** How long after "play" the film is usually heard. */
    private static double startsAfterMs = 60;

    public LiveLanes(@NonNull Context context, @NonNull Trouble trouble) {
        app = context.getApplicationContext();
        this.trouble = trouble;
        open.start();
        read.start();
        index.start();
        indexer = new Handler(index.getLooper());
        readers = new SourceReaders(app, new DefaultMediaSourceFactory(app, Mp3Places.with(CleanSoundSource.exactExtractors())), new Handler(open.getLooper()), new Handler(read.getLooper()));
        FilePieceSound.Tools tools = new FilePieceSound.Tools(readers, c -> { Float g = gates.get(c.getId()); return g == null ? 1f : g; }, this::cannotPlay);
        mixer = new LaneMixer(new PieceSound.Opener() {
            @Override public PieceSound open(LanePiece piece, long skip) {
                FilePieceSound s = new FilePieceSound(tools, piece, skip) {
                    @Override public void close() { super.close(); sounding.remove(this); }
                };
                sounding.add(s);
                return s;
            }

            @Override public int takes(LanePiece before, LanePiece piece) {
                if (before != null) {   // the reader that has the one before runs on into this one
                    LaneSpec a = (LaneSpec) before.what, b = (LaneSpec) piece.what;
                    if (a.uri.equals(b.uri) && b.inMs >= a.outMs - 1 && b.inMs <= a.outMs + SourceRun.PASS_US / 1000) return 0;
                }
                LaneSpec s = (LaneSpec) piece.what;
                return Math.round(readers.opensInMs(s.uri, s.inMs) * LaneMixer.RATE / 1000);
            }
        });
        output = new LaneOutput(app, mixer, clock, () -> main.post(() -> say(true)), readers::tell);
    }

    // ── the editor's side ──

    /** What the editor holds for each clip. */
    @NonNull
    public List<LanePlayer> players(@NonNull List<AudioClip> now) {
        List<LanePlayer> l = new ArrayList<>();
        for (AudioClip c : now) l.add(new Handle(c));
        return l;
    }

    @Override public void bind(@Nullable Timeline tl, @Nullable List<AudioClip> now, @Nullable List<LanePlayer> players) {
        timeline = tl;
        clips = now == null ? Collections.emptyList() : new ArrayList<>(now);
        lay();
    }

    /** Lays the pieces out as the export does: file time, jumps left out, muted lanes too (a gate shuts them, so unmuting is instant). */
    private void lay() {
        List<LanePiece> all = new ArrayList<>();
        map = timeline == null ? null : TimeMap.of(timeline);
        if (map != null) for (AudioClip c : clips) {
            if (c == null) continue;
            long start = c.getOffsetMs(), end = c.getEndOnTimelineMs();
            List<long[]> kept = map.cuts().isEmpty() ? Collections.singletonList(new long[]{start, end}) : map.cuts().keptRanges(start, end);
            for (int n = 0; n < kept.size(); n++) {
                long[] k = kept.get(n);
                long in = c.timelineToSourceMs(k[0]), out = Math.min(c.getOutPointMs(), c.timelineToSourceMs(k[1]));
                if (k[1] <= k[0] || out <= in) continue;
                Uri uri = c.getSourceUri();
                if (counted.add(uri.toString())) indexer.post(() -> count(uri));
                float fit = AacIndex.fitIfKnown(uri, in, out);
                if (Float.isNaN(fit)) {
                    fit = 1f;
                    if (asked.add(uri.toString())) indexer.post(() -> { AacIndex.fit(app, uri, 0, 1); main.post(this::fitKnown); });
                }
                long[] soft = com.fadcam.ui.faditor.sound.SoftJoin.of(clips, c, n == 0, n == kept.size() - 1);      // as the export does it
                LaneSpec s = new LaneSpec(c, uri, in, out, c.getSpeed(), fit, k[0] - start, soft[0], soft[1], frames(k[1] - k[0]));
                long at = map.editorToFileMs(k[0]);
                all.add(new LanePiece(s.key(), s.line(at), frames(at), frames(k[1] - k[0]), s));
            }
        }
        pieces = all;
        gates();
        mixer.setPieces(all);
        output.poke();
    }

    /** An MP3 is gone through once here, or every piece from the middle of it would do that before it is heard. */
    private void count(Uri uri) {
        long t0 = SystemClock.elapsedRealtime();
        try {
            if (Mp3Places.learn(app, uri) > 0) FLog.d(TAG, uri.getLastPathSegment() + ": " + Mp3Places.say(uri) + ", in " + (SystemClock.elapsedRealtime() - t0) + " ms");
        } catch (java.io.IOException | RuntimeException e) { FLog.w(TAG, "could not go through " + uri.getLastPathSegment() + ": " + e); }
    }

    /** A file's own clock is known now: a piece that has to be fitted is read again, the others go on as they are. */
    private void fitKnown() { if (!closed) lay(); }

    private void gates() {
        Set<String> here = new HashSet<>();
        for (AudioClip c : clips) {
            if (c == null) continue;
            here.add(c.getId());
            boolean off = timeline == null || PreviewMuteGate.hushed() || c.isMuted() || LayerPreviewController.isAudioClipTrackMuted(timeline, c);
            gates.put(c.getId(), off ? 0f : timeline.getAudioGroups().gainFor(AudioGroups.laneSource(c.getLayerId())));
        }
        gates.keySet().retainAll(here);
    }

    private static long frames(long ms) { return ms * LaneMixer.RATE / 1000; }

    private long film(long editorMs) { return frames(map == null ? editorMs : map.editorToFileMs(editorMs)); }

    @Override public void armForPlay(long playheadMs, @NonNull Runnable startMaster) {
        final int mine = ++generation;
        main.removeCallbacks(park);
        stoppedAt = 0;
        final long at = film(playheadMs);
        boolean soon = false;
        for (LanePiece p : pieces) soon |= p.end() > at && p.start < at + LaneMixer.RATE / 2;
        if (pieces.isEmpty()) { startMaster.run(); return; }
        gates();
        clock.stop();
        readers.rest(false);
        output.warm(at);
        final long began = SystemClock.elapsedRealtime();
        final boolean wait = soon;
        main.post(new Runnable() {
            @Override public void run() {
                if (mine != generation || closed) return;
                long waited = SystemClock.elapsedRealtime() - began;
                if (waited < WAIT_MS && wait && !output.ready()) { main.postDelayed(this, 10); return; }
                clock.expect(System.nanoTime() + Math.round(startsAfterMs * 1e6), at);
                startMaster.run();
                FLog.d(TAG, "play from " + playheadMs + " after " + waited + " ms, first sounds " + (output.sounds() ? "read" : "not read yet"));
            }
        });
    }

    @Override public void parkOnPause(long playheadMs) {
        generation++;
        clock.stop();
        readers.rest(true);
        output.park(film(playheadMs));
    }

    private long parkAt;
    private final Runnable park = this::parkNow;

    private void parkNow() { if (!closed && !output.playing()) output.park(film(parkAt)); }

    @Override public void onPlayheadScrubbed(long playheadMs) {
        if (output.playing()) return;   // the clock follows a jump by itself
        parkAt = playheadMs;
        main.removeCallbacks(park);
        main.postDelayed(park, PARK_AFTER_MS);
    }

    @Override public void tick(long playheadMs, boolean isPlaying) { tick(playheadMs, isPlaying, System.nanoTime()); }

    @Override public void tick(long playheadMs, boolean isPlaying, long atNs) {
        if (pieces.isEmpty()) return;
        if (!isPlaying) {
            long now = SystemClock.elapsedRealtime();
            if (stoppedAt == 0) stoppedAt = now;
            else if (now - stoppedAt > STOP_AFTER_MS && output.playing()) parkOnPause(playheadMs);
            return;
        }
        stoppedAt = 0;
        gates();
        long at = film(playheadMs);
        if (!output.playing()) {   // it began to play without being armed
            readers.rest(false);
            output.warm(at);
        }
        long late = clock.seen(atNs, at);
        if (late != Long.MIN_VALUE && Math.abs(late) < 400_000_000L) startsAfterMs = Math.max(0, Math.min(400, startsAfterMs + late / 1e6 / 2));
    }

    /** The loudspeaker was made silent for the microphone, or may sound again. */
    public void hushChanged() { gates(); }

    /** For the debug checks: what the mix has been through. */
    @NonNull
    public String report() {
        return "pieces " + pieces.size() + ", opened " + readers.opened() + " times in " + Math.round(readers.opensInMs()) + " ms, decoders " + readers.count() + ", missed " + mixer.missed() * 1000 / LaneMixer.RATE + " ms, put right at once " + output.jumps() + " times, film starts after " + Math.round(startsAfterMs) + " ms";
    }

    public void close() {
        if (closed) return;
        closed = true;
        generation++;
        main.removeCallbacksAndMessages(null);
        output.end();
        // the last pieces let go of their readers first
        new Thread(() -> {
            try { output.join(2000); } catch (InterruptedException ignored) { }
            readers.close();
            index.quitSafely();
            new Handler(read.getLooper()).postDelayed(open::quitSafely, 500);
            new Handler(read.getLooper()).postDelayed(read::quitSafely, 2500);
        }, "lane-close").start();
    }

    private void cannotPlay(@NonNull AudioClip clip, @NonNull Exception why) {
        FLog.w(TAG, "sound " + clip.getId() + " cannot be played: " + why);
        if (why instanceof IllegalStateException && "no sound in it".equals(why.getMessage())) return;   // the export leaves it out too
        main.post(() -> say(false));
    }

    private void say(boolean noOutput) {
        if (closed || told && !noOutput) return;
        told = true;
        trouble.lanesNeedAWord(noOutput);
    }

    private final class Handle implements LanePlayer {
        private final AudioClip clip;

        Handle(AudioClip c) { clip = c; }

        @Override public boolean isReady() { return clip != null; }
        @Override public void start() { }
        @Override public void pause() { }
        @Override public boolean isPlaying() { return false; }   // its curve is in the mix, sample by sample: nobody has to push it
        @Override public boolean getPlayWhenReady() { return false; }
        @Override public void seekTo(long sourceMs) { }
        @Override public long getCurrentPosition() { return 0; }
        @Override public long getDuration() { return 0; }
        @Override public void release() { }

        @Override public void setVolume(float left, float right) {
            gates();   // mute, lane mute and the group's volume come from the project itself
            refresh();
        }

        @Override public void refresh() {
            synchronized (sounding) { for (FilePieceSound s : sounding) if (s.clip() == clip) s.refresh(); }
        }
    }
}
