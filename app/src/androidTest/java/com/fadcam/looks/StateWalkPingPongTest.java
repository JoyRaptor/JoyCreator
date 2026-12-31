package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.R;
import com.fadcam.ui.faditor.model.Clip;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STATE walk, ping-pong: {@link StateWalkLoopTest}'s walk with the return leg going backwards, on the preview and in the film. The
 * backward copy is the test's own ({@link StateWalkShapeHand#backwardCopy}): FFmpeg, which makes it on a phone, cannot run here.
 */
@RunWith(AndroidJUnit4.class)
public final class StateWalkPingPongTest {
    @Test public void theReturnLegGoesBackwards() throws Exception {
        StateWalkLoopTest.walk("ping-pong", R.id.loop_mode_pingpong, Clip.LOOP_MODE_PING_PONG);
    }
}