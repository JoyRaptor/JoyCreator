package com.fadcam.media;

import android.media.MediaCodec;
import android.media.MediaFormat;

import java.io.File;
import java.nio.ByteBuffer;

/**
 * FR1-engine: the film of a take ({@link TakeFilm}) when its file fails it. Whoever films must hear of it at once, so the take
 * goes on in another file; before, a file that would not begin cost twelve seconds of film until somebody noticed.
 */
public final class TakeFilmTest {
    static int pass, fail;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what);
        if (ok) pass++; else fail++;
    }

    static final MediaFormat PICTURE = new MediaFormat("picture"), SOUND = new MediaFormat("sound");
    static int told, cuts;
    static File at;

    static TakeFilm film(boolean sound, long most) throws Exception {
        PiecedFilm.fresh();
        told = cuts = 0;
        TakeFilm f = new TakeFilm(sound, most, 1, null, false, new TakeZero.Shared(), n -> {
            throw new java.io.IOException("the stand-in never opens it");
        }, new TakeFilm.Tell() {
            @Override public void cut(int number) { cuts++; }

            @Override public void whole() { }

            @Override public void silent() { }
        });
        return f;
    }

    static void open(TakeFilm f) throws Exception {
        f.open(at.getPath(), null);
        f.onLost(() -> told++);
    }

    /** One piece; false when the film threw it back at the encoder's thread. */
    static boolean add(TakeFilm f, boolean picture, long us, boolean whole, int bytes) {
        MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        i.set(0, bytes, us, whole ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
        try {
            f.add(picture, ByteBuffer.allocate(bytes), i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    static boolean say(TakeFilm f, boolean picture) {
        try {
            if (picture) f.pictureIs(PICTURE); else f.soundIs(SOUND);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ---- as it should go

    static void well() throws Exception {
        TakeFilm f = film(true, 1000);
        open(f);
        say(f, true);
        add(f, true, 0, true, 400);          // waits for the sound
        say(f, false);
        add(f, false, 0, false, 100);
        add(f, true, 33_000, false, 400);
        add(f, true, 66_000, false, 400);    // the file is full; no whole picture yet
        add(f, true, 100_000, true, 400);    // the next file begins with this one
        add(f, false, 100_000, false, 100);
        f.end();
        check(PiecedFilm.all.size() == 2 && cuts == 1, "a full file is followed by the next: " + PiecedFilm.all.size());
        PiecedFilm a = PiecedFilm.all.get(0), b = PiecedFilm.all.get(1);
        check(a.pictures.size() == 3 && a.sounds.size() == 1 && a.released, "the first has what came before the cut and is closed");
        check(b.goesOn && b.pictures.size() == 1 && b.pictures.get(0) == 100_000 && b.sounds.size() == 1 && b.stopped,
                "the second begins with the whole picture and has its sound");
        check(told == 0 && f.pictures() == 4, "nobody is told of trouble when there is none");
    }

    // ---- a file that fails

    static void nextWillNotBegin() throws Exception {
        TakeFilm f = film(true, 1000);
        open(f);
        say(f, true);
        say(f, false);
        add(f, true, 0, true, 600);
        add(f, true, 33_000, false, 600);
        PiecedFilm.noTrackIn = 1;
        boolean kept = add(f, true, 66_000, true, 600);
        check(told == 1, "the next file takes no track: whoever films is told at once (told " + told + ")");
        check(kept, "and the encoder's thread is not thrown at");
        long before = f.pictures();
        for (int i = 3; i < 40; i++) add(f, true, i * 33_000L, false, 600);
        check(told == 1 && f.pictures() == before, "told once, and nothing is counted as filmed that is not in a file");
        f.end();
        check(PiecedFilm.all.get(0).pictures.size() == 2 && PiecedFilm.all.get(0).released, "the file before it is whole");
    }

    static void nextWillNotStart() throws Exception {
        TakeFilm f = film(false, 1000);
        open(f);
        say(f, true);
        add(f, true, 0, true, 1200);
        PiecedFilm.noStartIn = 1;
        boolean kept = add(f, true, 33_000, true, 1200);
        check(told == 1 && kept, "the next file will not start: told at once (told " + told + ")");
        f.end();
    }

    static void firstWillNotBegin() throws Exception {
        TakeFilm f = film(false, 0);
        PiecedFilm.noTrackIn = 0;
        open(f);
        boolean said = say(f, true);
        check(told == 1, "the first file takes no track: told (told " + told + ")");
        check(said, "and the encoder's thread lives on, to be ended properly");
        add(f, true, 0, true, 100);
        f.end();
        check(f.pictures() == 0, "no picture is counted");

        f = film(false, 0);
        PiecedFilm.noStartIn = 0;
        open(f);
        said = say(f, true);
        check(told == 1 && said, "the first file will not start: told (told " + told + ")");
        f.end();
    }

    static void aPieceWillNotGoIn() throws Exception {
        TakeFilm f = film(false, 0);
        open(f);
        say(f, true);
        add(f, true, 0, true, 100);
        PiecedFilm.noWriteIn = 0;
        for (int i = 1; i < 30; i++) add(f, true, i * 33_000L, false, 100);
        check(told == 1, "pieces that will not go into the file: told once (told " + told + ")");
        check(f.pictures() == 1, "only what is in the file counts as filmed: " + f.pictures());
        f.end();
    }

    static void toldBeforeAnybodyListens() throws Exception {
        TakeFilm f = film(false, 0);
        PiecedFilm.lostAtOnce = true;
        f.open(at.getPath(), null);
        check(told == 0, "nobody listens yet");
        f.onLost(() -> told++);
        check(told == 1, "a file lost before anybody listened is told as soon as somebody does (told " + told + ")");
        f.onLost(() -> told++);
        check(told == 1, "and only once");
        f.end();
    }

    public static void main(String[] a) throws Exception {
        at = File.createTempFile("takefilm", ".mp4");
        try {
            well();
            nextWillNotBegin();
            nextWillNotStart();
            firstWillNotBegin();
            aPieceWillNotGoIn();
            toldBeforeAnybodyListens();
        } finally {
            at.delete();
        }
        System.out.println(pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
