package com.fadcam.services;

import static org.junit.Assert.assertEquals;

import android.os.Build;
import android.os.ParcelFileDescriptor;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.FileInputStream;

/**
 * Not a test of the app: the steps that tell a throwaway emulator which recorder the classes that follow film with. Name
 * one of them first in a run and {@code #off} last, for example
 * {@code OursForUiTakesTest#ours,OverPictureTest,HoverMenuTest,OursForUiTakesTest#off}. See {@link UiTakesRecorder}.
 * The word is kept by the emulator itself, so it outlives the clean start each class gets and is gone with the emulator.
 */
@RunWith(AndroidJUnit4.class)
public class OursForUiTakesTest {

    @Before public void emulatorOnly() {
        Assume.assumeTrue("SKIPPED: a throwaway emulator only, never a phone", Build.HARDWARE.contains("ranchu") || Build.HARDWARE.contains("goldfish"));
    }

    /** The classes after this one film with our recorder, and fail if the old one wakes. */
    @Test public void ours() throws Exception { tell("ours"); }

    /** The classes after this one film as a person does who never touched the tick, and fail if ours wakes. */
    @Test public void old() throws Exception { tell("old"); }

    /** The guard's own proof: the old recorder is saved and ours is meant, so a class that films must fail. */
    @Test public void wrong() throws Exception { tell("wrong"); }

    /** Nothing is told any more. */
    @Test public void off() throws Exception {
        shell("setprop " + UiTakesRecorder.PROPERTY + " none");
        assertEquals("", UiTakesRecorder.told());
    }

    private static void tell(String what) throws Exception {
        shell("setprop " + UiTakesRecorder.PROPERTY + " " + what);
        assertEquals("the emulator did not keep the word", what, UiTakesRecorder.told());
    }

    private static void shell(String command) throws Exception {
        ParcelFileDescriptor out = InstrumentationRegistry.getInstrumentation().getUiAutomation().executeShellCommand(command);
        try (FileInputStream in = new ParcelFileDescriptor.AutoCloseInputStream(out)) {
            byte[] b = new byte[4096];
            while (in.read(b) > 0) { /* until it has ended */ }
        }
    }
}
