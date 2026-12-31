package com.fadcam.motion.domain.policy;

import com.fadcam.motion.domain.model.MotionSettings;
import com.fadcam.motion.domain.model.MotionSignal;
import com.fadcam.motion.domain.model.MotionTriggerMode;
import com.fadcam.motion.domain.state.MotionSessionState;

public class MotionPolicy {
    /** Less than this is a quiet room's own noise. */
    private static final float QUIET = 0.12f;

    public boolean isTriggerSatisfied(MotionSettings settings, MotionSignal signal, MotionSessionState state) {
        float requiredScore;
        if (state == MotionSessionState.RECORDING
                || state == MotionSessionState.POST_ROLL
                || state == MotionSessionState.PENDING) {
            // While arming/holding, use stop threshold so short dips do not cancel a valid trigger.
            requiredScore = stopThresholdFromSensitivity(settings.getSensitivity());
        } else {
            requiredScore = startThresholdFromSensitivity(settings.getSensitivity());
        }
        if (signal.getMotionScore() < requiredScore) {
            return false;
        }
        return settings.getTriggerMode() == MotionTriggerMode.ANY_MOTION || signal.isPersonDetected();
    }

    public float startThresholdFromSensitivity(int sensitivity) {
        int clamped = Math.max(0, Math.min(100, sensitivity));
        // Higher sensitivity lowers threshold. Tuned for faster indoor trigger response.
        // Never below what filming goes on from: Capture's mark stands at this number, and a mark that is reached must film.
        return Math.max(QUIET, 0.78f - (clamped / 100f) * 0.70f);
    }

    public float stopThresholdFromSensitivity(int sensitivity) {
        // Hysteresis: keep some separation from start threshold, but not so low that
        // quiet-scene noise keeps sessions stuck in RECORDING.
        return Math.max(QUIET, startThresholdFromSensitivity(sensitivity) - 0.05f);
    }
}
