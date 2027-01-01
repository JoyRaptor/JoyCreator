package com.fadcam.services;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.runner.RunWith;

/** With the old recorder, which everybody has. */
@RunWith(AndroidJUnit4.class)
public class TakeEndsOldTest extends TakeEndsCase {
    @Override boolean old() { return true; }

    @org.junit.Test public void webcamBreaksAsItStops() throws Exception { webcamBreaks(); }
}
