package com.fadcam.ui.livestrip;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** "Recording saved" is only ever said about a recording that exists. */
public class LiveJobsStoppedTest {
    private static final LiveJobs.Kind REC = LiveJobs.Kind.RECORDING;
    private final LiveJobs jobs = new LiveJobs();

    @Test public void aTakeThatFilmedIsSaved() {
        jobs.start(REC, 0);
        jobs.stopped(REC, true, 1000);
        assertEquals(LiveJobs.State.DONE, jobs.lead(1001).state);
    }

    @Test public void aTakeThatNeverBeganIsNot() {
        jobs.start(REC, 0);
        jobs.stopped(REC, false, 1000);
        assertNull(jobs.lead(1001));
    }

    @Test public void anEmptyOneStopsBeingCalledSaved() {
        jobs.start(REC, 0);
        jobs.stopped(REC, true, 1000);
        jobs.notKept(REC);
        assertNull(jobs.lead(1001));
    }

    @Test public void theNextTakeIsLeftAlone() {
        jobs.start(REC, 0);
        jobs.stopped(REC, true, 1000);
        jobs.start(REC, 1100);
        jobs.notKept(REC);
        assertTrue(jobs.isLive(REC));
    }
}
