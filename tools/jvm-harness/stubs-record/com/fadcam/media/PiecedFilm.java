package com.fadcam.media;

import android.media.MediaCodec;
import android.media.MediaFormat;

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** JVM-harness stand-in for the real file: remembers what it was given, and fails where a test says so. */
final class PiecedFilm implements FilmFile {
    /** Every file made, in order. */
    static final List<PiecedFilm> all = new ArrayList<>();
    /** The file with this number (0 = the first) fails there; -1 = none. */
    static int noTrackIn = -1, noStartIn = -1, noWriteIn = -1;
    /** The first file says at once, before anybody listens, that it cannot be written. */
    static boolean lostAtOnce;

    final int number;
    final List<String> tracks = new ArrayList<>();
    final List<Long> pictures = new ArrayList<>(), sounds = new ArrayList<>();
    boolean started, stopped, released, goesOn;
    Runnable listener;
    private int pictureTrack = -1;

    PiecedFilm(FileOutputStream file, FileLine line) throws IOException {
        this();
        file.close();
    }

    PiecedFilm(FileLine line, Opening opening) { this(); }

    private PiecedFilm() {
        number = all.size();
        all.add(this);
    }

    static void fresh() {
        all.clear();
        noTrackIn = noStartIn = noWriteIn = -1;
        lostAtOnce = false;
    }

    @Override public void goesOn() { goesOn = true; }

    @Override public void leads(TakeZero.Shared s) { }

    @Override public void follows(TakeZero.Shared s) { }

    @Override public void showOnRemote() { }

    @Override public void setOrientationHint(int degrees) { }

    @Override public void setLocation(float latitude, float longitude) { }

    @Override public void setWriteFailureListener(Runnable l) {
        listener = l;
        if (lostAtOnce && number == 0 && l != null) l.run();
    }

    @Override public int addTrack(MediaFormat format) {
        if (number == noTrackIn) throw new IllegalStateException("This track cannot go in the film");
        tracks.add(format.name);
        if (format.name.startsWith("picture")) pictureTrack = tracks.size() - 1;
        return tracks.size() - 1;
    }

    @Override public void start() {
        if (number == noStartIn) throw new IllegalStateException("the film starts while GONE");
        started = true;
    }

    @Override public void writeSampleData(int track, ByteBuffer data, MediaCodec.BufferInfo info) {
        if (!started || stopped) throw new IllegalStateException("a sample is written while it does not film");
        if (number == noWriteIn) throw new IllegalStateException("A sample could not be written");
        (track == pictureTrack ? pictures : sounds).add(info.presentationTimeUs);
    }

    @Override public void stop() { stopped = true; }

    @Override public boolean hasSound() { return false; }

    @Override public void release() { released = true; }

    @Override public void releaseLater() {
        stopped = true;
        released = true;
    }
}
