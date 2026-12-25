package com.fadcam.ui.player.edit;

import android.content.Context;
import android.net.TrafficStats;
import android.os.Process;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.mediapipe.tasks.core.logging.TasksStatsLogger;
import com.google.mediapipe.tasks.core.logging.TasksStatsLoggerFactory;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * The face library's own reporter, called as its detector calls it at the start and at the end (TaskRunner.create and
 * close), without the detector: the engine is an ARM library that a PC emulator cannot run. It shows what becomes of a
 * report, not that a detector writes one; that is {@link NoUsageReportsTest}, on a real phone.
 */
@RunWith(AndroidJUnit4.class)
public class ReportCarrierTest {
    @Test public void aReportGoesNowhere() throws Exception {
        Context app = InstrumentationRegistry.getInstrumentation().getTargetContext().getApplicationContext();
        long sentBefore = TrafficStats.getUidTxBytes(Process.myUid());
        TasksStatsLogger reporter = TasksStatsLoggerFactory.create(app, "FaceLandmarker", "VIDEO");
        reporter.logSessionStart();
        reporter.logSessionEnd();
        new ReportWatch().nothingIsSent(sentBefore);
    }
}
