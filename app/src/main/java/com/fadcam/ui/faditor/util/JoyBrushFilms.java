package com.fadcam.ui.faditor.util;

import androidx.annotation.NonNull;

import java.io.File;
import java.io.IOException;

import cc.joycreator.joybrush.android.timelapse.JbFilmMaker;

/** JoyBrush's time-lapse is written by the film writer Studio has for GIFs; JoyBrush itself cannot see it. */
public final class JoyBrushFilms implements JbFilmMaker.Host {
    private JoyBrushFilms() { }

    public static void install() { JbFilmMaker.install(new JoyBrushFilms()); }

    @Override
    public void film(@NonNull File out, int w, int h, int fps, @NonNull int[] times, @NonNull JbFilmMaker.Pictures pictures) throws IOException {
        GifFilm.ofPictures(out, w, h, fps, times, pictures::at, pictures::goOn);
    }
}
