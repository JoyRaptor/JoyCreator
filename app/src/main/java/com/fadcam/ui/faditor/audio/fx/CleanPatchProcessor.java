package com.fadcam.ui.faditor.audio.fx;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.media3.common.C;
import androidx.media3.common.audio.BaseAudioProcessor;

import com.fadcam.ui.faditor.export.VolumeAudioProcessor;
import com.fadcam.ui.faditor.model.AudioParams;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * W1-P014 (pick E1): the Clean cards of a sound. Each has a cleaned copy of its own stretch, made ahead
 * ({@code BakedAudioCache.Request.stretch}); here it takes the recording's place on that stretch, with a melt outside
 * each end. First in the chain, on the recording's own samples: speed, voice, cards and volume hear a recording that was
 * clean there all along. A copy that is not there leaves the recording as it is.
 */
public final class CleanPatchProcessor extends BaseAudioProcessor {
    /** How long the change from one to the other takes: the room's noise goes and comes back without a click. */
    static final double MELT_MS = 40;
    private static final int RATE = 48_000;

    /** Where a project keeps its cleaned copies, for one that has moved since its cards were made. */
    @Nullable public static volatile File home;

    private static final class Patch {
        String name;
        long from, to, fileFrom;
        ShortBuffer sound;
    }

    private volatile List<Patch> patches = Collections.emptyList();
    /** Where the clip begins in its recording. */
    private volatile long inMs;
    @Nullable private volatile VolumeAudioProcessor.StreamClock clock;
    private boolean resync;
    private double startMs;
    private long frames;

    /** Whether any Clean card of this clip is to be heard. A recording that was cleaned as a whole needs none. */
    public static boolean wanted(@NonNull AudioParams clip) {
        AudioFxStack s = clip.getAudioFx();
        if (s == null || clip.isBakedSource()) return false;
        for (AudioFxCard c : s.cards()) if (isClean(c) && c.enabled) return true;
        return false;
    }

    static boolean isClean(@NonNull AudioFxCard c) { return AudioFxTypes.CLEAN.equals(c.id) && c.hasStretch() && c.file != null; }

    /** The clip's cards as they are now. Any thread; copies that are open already stay open. */
    public void setClip(@NonNull AudioParams clip) {
        inMs = clip.getInPointMs();
        setCards(wanted(clip) ? clip.getAudioFx() : null);
    }

    /** The cards of a recording that is not cleaned as a whole; null for none. */
    public void setCards(@Nullable AudioFxStack cards) {
        List<Patch> now = new ArrayList<>(), were = patches;
        if (cards != null) for (AudioFxCard c : cards.cards()) {
            if (!isClean(c) || !c.enabled) continue;
            Patch p = new Patch();
            p.name = c.file;
            p.from = c.stretchFrom();
            p.to = c.stretchTo();
            for (Patch w : were) if (w.name.equals(p.name)) { p.sound = w.sound; p.fileFrom = w.fileFrom; }
            if (p.sound == null) open(p);
            if (p.sound != null) now.add(p);
        }
        patches = now;
    }

    /** The file of a card: where it was made, else in this project's own folder. */
    @Nullable
    public static File fileOf(@NonNull String path) {
        File f = new File(path), h = home;
        if (f.isFile()) return f;
        File here = h == null ? null : new File(h, f.getName());
        return here != null && here.isFile() ? here : null;
    }

    /** Where in the recording the copy begins: its name says so ("s1400-..."). */
    static long fileFrom(@NonNull String path) {
        String n = path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
        int dash = n.indexOf('-');
        try {
            return n.startsWith("s") && dash > 1 ? Long.parseLong(n.substring(1, dash)) : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static void open(@NonNull Patch p) {
        File f = fileOf(p.name);
        p.fileFrom = fileFrom(p.name);
        if (f == null || p.fileFrom < 0) return;
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            ByteBuffer b = r.getChannel().map(FileChannel.MapMode.READ_ONLY, 0, r.length()).order(ByteOrder.LITTLE_ENDIAN);
            for (int at = 12; at + 8 <= b.limit(); ) {   // a WAV: named parts, the sound is "data"
                int size = b.getInt(at + 4);
                if (b.getInt(at) == 0x61746164) {
                    b.position(at + 8);
                    b.limit(size < 0 ? b.limit() : Math.min(b.limit(), at + 8 + size));
                    p.sound = b.slice().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer();
                    return;
                }
                if (size < 0) return;
                at += 8 + size + (size & 1);
            }
        } catch (IOException | IllegalArgumentException ignored) {
            // the recording plays as it is
        }
    }

    /** Export: the first sample is this moment of the recording. */
    public void setStartMs(double sourceMs) { startMs = sourceMs; }

    /** Preview: where in the clip the sound goes on after a seek. */
    public void setStreamClock(@Nullable VolumeAudioProcessor.StreamClock c) {
        clock = c;
        resync = c != null;
    }

    @Override
    @NonNull
    protected AudioFormat onConfigure(@NonNull AudioFormat in) {
        return in.encoding == C.ENCODING_PCM_16BIT ? in : AudioFormat.NOT_SET;
    }

    @Override
    public void queueInput(@NonNull ByteBuffer input) {
        int bytes = input.remaining();
        if (bytes == 0) return;
        VolumeAudioProcessor.StreamClock c = clock;
        if (resync && c != null) {
            resync = false;
            frames = 0;
            long us = c.nextInputClipUs();
            startMs = inMs + (us == C.TIME_UNSET ? 0 : us / 1000.0);
        }
        ByteBuffer out = replaceOutputBuffer(bytes).order(ByteOrder.nativeOrder());
        out.put(input);
        out.flip();
        int ch = inputAudioFormat.channelCount, n = bytes / (2 * ch);
        double per = 1000.0 / inputAudioFormat.sampleRate, ms = startMs + frames * per;
        for (Patch p : patches) if (ms < p.to + MELT_MS && ms + n * per > p.from - MELT_MS) lay(p, out.asShortBuffer(), ch, n, ms, per);
        frames += n;
    }

    private static void lay(@NonNull Patch p, @NonNull ShortBuffer x, int ch, int n, double ms, double per) {
        for (int f = 0; f < n; f++) {
            double t = ms + f * per, g = Math.min(1, 1 + Math.min(t - p.from, p.to - t) / MELT_MS);
            if (g <= 0) continue;
            double at = (t - p.fileFrom) * RATE / 1000;
            int i = (int) Math.floor(at);
            if (i < 0 || i >= p.sound.limit()) continue;   // the copy ends where the recording does
            double v = between(p.sound, i, at - i);
            for (int k = f * ch; k < (f + 1) * ch; k++) {
                x.put(k, (short) Math.max(-32768, Math.min(32767, Math.round(x.get(k) + (v - x.get(k)) * g))));
            }
        }
    }

    /** Between two samples, along the curve through their neighbours (a recording at another rate). */
    private static double between(@NonNull ShortBuffer s, int i, double u) {
        double b = s.get(i);
        if (u < 1e-6) return b;
        int last = s.limit() - 1;
        double a = s.get(Math.max(0, i - 1)), c = s.get(Math.min(last, i + 1)), d = s.get(Math.min(last, i + 2));
        return b + 0.5 * u * (c - a + u * (2 * a - 5 * b + 4 * c - d + u * (3 * (b - c) + d - a)));
    }

    @Override
    protected void onFlush() {
        frames = 0;
        resync = clock != null;
    }
}
