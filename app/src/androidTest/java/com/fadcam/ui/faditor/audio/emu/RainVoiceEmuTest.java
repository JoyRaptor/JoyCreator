package com.fadcam.ui.faditor.audio.emu;

import static org.junit.Assert.assertTrue;

import android.util.Log;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.audio.RainVoiceCheck;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * PERF-a / AUD-RAIN as an instrumented test: {@link RainVoiceCheck} (the debug door's rain-voice room runs the same).
 * Note: the x86 emulator's ARM translation kills the app process before any test starts (runs 50221518705 and
 * 50221518880, the control too), so the phone queue runs this check through the door instead.
 */
@RunWith(AndroidJUnit4.class)
public final class RainVoiceEmuTest {
    @Test public void theVoiceChainDoesNotMakeSpeechInRainWorse() throws Exception {
        RainVoiceCheck.Result r = RainVoiceCheck.run();
        Log.i("RainVoiceEmu", r.line);
        assertTrue("the Voice chain made speech in rain worse: " + r.line, r.out >= r.in);
        assertTrue("the Voice chain is too slow to run live: " + r.line, r.percentOfRealTime < 25);
    }
}
