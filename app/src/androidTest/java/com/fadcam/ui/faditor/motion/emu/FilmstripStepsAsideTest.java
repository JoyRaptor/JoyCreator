package com.fadcam.ui.faditor.motion.emu;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.compositor.VideoChip;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.lang.reflect.Method;
import java.util.List;

/** 12-23: the filmstrip lets its reader go while a film on screen waits for the video chip, and still gets every picture. */
@RunWith(AndroidJUnit4.class)
public final class FilmstripStepsAsideTest {

    private static final int N = 12;

    @Test public void itWaitsAndThenHasTheSamePictures() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "TEST_aside.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 360);
        Object who = new Object();
        try {
            List<Bitmap> plain = sweep(app, film);
            VideoChip.want(who);
            Thread done = new Thread(() -> {
                SystemClock.sleep(2500);
                VideoChip.settled(who);
            });
            long t = SystemClock.elapsedRealtime();
            done.start();
            List<Bitmap> aside = sweep(app, film);
            t = SystemClock.elapsedRealtime() - t;
            MotionEmu.log("with a film waiting: " + t + " ms");
            assertTrue("it waited for the film (" + t + " ms)", t >= 2400);
            assertEquals(N, plain.size());
            assertEquals(N, aside.size());
            for (int i = 0; i < N; i++) assertTrue("picture " + i + " is the same", plain.get(i).sameAs(aside.get(i)));
        } finally {
            VideoChip.settled(who);
            film.delete();
        }
    }

    /** Asked at any moment of the reading, it picks up where it was. */
    @Test public void askedHalfwayItStillHasTheSamePictures() throws Exception {
        Context app = MotionEmu.ins().getTargetContext();
        File film = new File(app.getCacheDir(), "TEST_aside_half.mp4");
        MotionFootageTransitionTest.film(film, 640, 360, 360);
        Object who = new Object();
        try {
            sweep(app, film);
            long whole = SystemClock.elapsedRealtime();
            List<Bitmap> plain = sweep(app, film);
            whole = SystemClock.elapsedRealtime() - whole;
            int waited = 0;
            for (int tenth = 2; tenth <= 9; tenth++) {
                long ask = whole * tenth / 10;
                Thread film2 = new Thread(() -> {
                    SystemClock.sleep(ask);
                    VideoChip.want(who);
                    SystemClock.sleep(1500);
                    VideoChip.settled(who);
                });
                long t = SystemClock.elapsedRealtime();
                film2.start();
                List<Bitmap> aside = sweep(app, film);
                t = SystemClock.elapsedRealtime() - t;
                film2.join();
                if (t >= ask + 1400) waited++;
                MotionEmu.log("asked at " + ask + " of " + whole + " ms: took " + t + " ms");
                assertEquals(N, aside.size());
                for (int i = 0; i < N; i++) {
                    assertTrue("asked at " + ask + " ms: picture " + i + " is the same", plain.get(i).sameAs(aside.get(i)));
                }
            }
            assertTrue("it stepped aside halfway at least 3 times of 8 (" + waited + ")", waited >= 3);
        } finally {
            VideoChip.settled(who);
            film.delete();
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Bitmap> sweep(Context app, File film) throws Exception {
        long[] at = new long[N];
        for (int i = 0; i < N; i++) at[i] = i * 900_000L;
        Method m = Class.forName("com.fadcam.ui.faditor.timeline.FilmstripSweepExtractor")
                .getDeclaredMethod("sweep", Context.class, Uri.class, long[].class, int.class);
        m.setAccessible(true);
        List<Bitmap> got = (List<Bitmap>) m.invoke(null, app, Uri.fromFile(film), at, 96);
        assertNotNull("the filmstrip has pictures", got);
        return got;
    }
}
