package com.fadcam.services;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.runner.RunWith;

/** With ours. Its webcam film closes itself behind a guard of its own (WebcamFilm), so that case is the old recorder's. */
@RunWith(AndroidJUnit4.class)
public class TakeEndsOursTest extends TakeEndsCase {
    @Override boolean old() { return false; }
}
