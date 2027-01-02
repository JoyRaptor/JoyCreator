package com.fadcam.looks;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.joybot.DirectRunner;
import com.fadcam.ui.faditor.ai.joybot.Idea;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Collections;

/** Joybot takes five short stretches out of a screen film with its webcam ({@link WebcamWalk}). */
@RunWith(AndroidJUnit4.class)
public final class StateWalkWebcamTest extends WebcamWalk {
    private void joybot(String name, Idea.Step step) {
        AIChatState.liveWriteRequest = name;
        DirectRunner.Result r = DirectRunner.run(Look.app(), h.project().getId(), Collections.singletonList(step), "Joybot: cut", null, null);
        AIChatState.liveWriteRequest = "";
        if (r.error != null || !r.changed) throw new AssertionError("he could not: " + r.error + " / " + r.details);
    }

    @Test public void joybotCutsTheFillers() throws Exception {
        walk("walk-webcam-fillers", false, () -> joybot("walk-webcam-fillers", Idea.Step.of("cut_all_fillers", "clipId", f.timeline().getClip(0).getId())));
    }

    @Test public void joybotCutsFive() throws Exception {
        walk("walk-webcam-joybot", true, () -> {
            StringBuilder ops = new StringBuilder();
            for (long[] c : CUTS) {
                ops.append(ops.length() == 0 ? "" : ",").append("{\"type\":\"REMOVE_SPAN\",\"clipId\":\"").append(f.timeline().getClip(0).getId())
                        .append("\",\"startMs\":").append(c[0]).append(",\"endMs\":").append(c[1]).append('}');
            }
            joybot("walk-webcam-joybot", Idea.Step.of("apply_edit_script", "script", "{\"version\":1,\"description\":\"Take the ums out\",\"operations\":[" + ops + "]}"));
        });
    }
}
