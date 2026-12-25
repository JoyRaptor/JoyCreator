package com.fadcam.motion;
import androidx.annotation.Nullable;
import java.util.List;
/** The recorder's old decision, cut out of RecordingService as it stood. */
public class OldRule {
    public final com.fadcam.motion.domain.detector.MotionDetector motionDetector = new com.fadcam.motion.domain.detector.OpenCvMog2MotionDetector();
    public final com.fadcam.motion.domain.detector.EfficientDetLite1Detector efficientDetDetector;
    final com.fadcam.motion.domain.policy.MotionPolicy motionPolicy = new com.fadcam.motion.domain.policy.MotionPolicy();
    final com.fadcam.motion.domain.state.MotionStateMachine motionStateMachine = new com.fadcam.motion.domain.state.MotionStateMachine(motionPolicy);
    public List<com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult> given;
    public float score; final int sens; long motionFramesAnalyzed; boolean motionOpenCvActive = true, motionSafeMode = false;
    float motionScoreEma = Float.NaN; int motionConsecutivePersonHits; long motionPersonLikelyUntilMs;
    public OldRule(int sens, com.fadcam.motion.domain.detector.EfficientDetLite1Detector d) { this.sens = sens; efficientDetDetector = d; }
    public String state() { return motionStateMachine.getState().name(); }
    public com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction processMotionFrame(
            float rawMotionScore,
            @Nullable com.fadcam.motion.domain.detector.EfficientDetLite1Detector.FramePacket framePacket,
            long nowMs
    ) {
        motionFramesAnalyzed++;
        // OpenCV MOG2 outputs are intentionally conservative; normalize to policy scale.
        if (motionOpenCvActive) {
            rawMotionScore = Math.min(1f, rawMotionScore * 1.35f);
        }
        if (Float.isNaN(motionScoreEma)) {
            motionScoreEma = rawMotionScore;
        } else {
            // Rise fast to avoid missed starts; decay slower to avoid threshold chatter.
            float riseAlpha = 0.72f;
            float fallAlpha = 0.34f;
            float alpha = rawMotionScore >= motionScoreEma ? riseAlpha : fallAlpha;
            motionScoreEma = (alpha * rawMotionScore) + ((1f - alpha) * motionScoreEma);
        }
        float motionScore = motionScoreEma;
        List<com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult> detections =
                (given != null)
                        ? given
                        : java.util.Collections.emptyList();
        com.fadcam.motion.domain.detector.EfficientDetLite1Detector.DetectionResult primaryDetection =
                efficientDetDetector != null ? efficientDetDetector.choosePrimary(detections) : null;
        float personConfidence = efficientDetDetector != null ? efficientDetDetector.bestPersonConfidence(detections) : 0f;
        boolean personDetectedRaw = efficientDetDetector != null && efficientDetDetector.hasPerson(detections);
        if (personDetectedRaw) {
            motionConsecutivePersonHits++;
        } else {
            motionConsecutivePersonHits = Math.max(0, motionConsecutivePersonHits - 1);
        }
        int requiredHits = motionSafeMode ? 3 : 2;
        boolean personDetected = personDetectedRaw && motionConsecutivePersonHits >= requiredHits;
        if (personDetectedRaw && personConfidence >= 0.62f) {
            motionPersonLikelyUntilMs = nowMs + 2500L;
        }
        // Keep person-confirmed signal stable across single-frame classifier misses.
        if (!personDetected && motionConsecutivePersonHits >= requiredHits && personConfidence >= 0.55f) {
            personDetected = true;
        }
        boolean personLikely = personDetected
                || (personDetectedRaw && personConfidence >= 0.70f)
                || nowMs <= motionPersonLikelyUntilMs;
        float debugChangedArea = 0f;
        float debugStrongArea = 0f;
        float debugMeanDelta = 0f;
        float debugBackgroundDelta = 0f;
        float debugMaxDelta = 0f;
        float debugCenterX = 0.5f;
        float debugCenterY = 0.5f;
        boolean debugGlobalSuppressed = false;
        if (motionDetector instanceof com.fadcam.motion.domain.detector.MotionDebugInfoProvider) {
            com.fadcam.motion.domain.detector.MotionDebugInfoProvider detector =
                    (com.fadcam.motion.domain.detector.MotionDebugInfoProvider) motionDetector;
            debugChangedArea = detector.getLastChangedAreaRatio();
            debugStrongArea = detector.getLastStrongAreaRatio();
            debugMeanDelta = detector.getLastMeanDelta();
            debugBackgroundDelta = detector.getLastBackgroundDelta();
            debugMaxDelta = detector.getLastMaxDelta();
            debugCenterX = detector.getLastMotionCenterX();
            debugCenterY = detector.getLastMotionCenterY();
            debugGlobalSuppressed = detector.isLastGlobalMotionSuppressed();
        }
        com.fadcam.motion.domain.state.MotionSessionState stateBefore =
                motionStateMachine != null ? motionStateMachine.getState() : null;
        if (motionStateMachine != null) {
            com.fadcam.motion.domain.model.MotionSettings settings = new com.fadcam.motion.domain.model.MotionSettings(
                    false,
                    com.fadcam.motion.domain.model.MotionTriggerMode.ANY_MOTION,
                    sens,
                    6,
                    220,
                    10000,
                    0,
                    false);
            float startThreshold = motionPolicy.startThresholdFromSensitivity(settings.getSensitivity());
            com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction action =
                    motionStateMachine.onSignal(settings, new com.fadcam.motion.domain.model.MotionSignal(
                            nowMs,
                            motionScore,
                            personDetected));
            if (action == com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction.NONE
                    && motionStateMachine.getState() != com.fadcam.motion.domain.state.MotionSessionState.RECORDING
                    && !debugGlobalSuppressed
                    && personLikely
                    && personConfidence >= 0.70f
                    && debugChangedArea >= 0.008f
                    && debugMeanDelta >= 0.005f
                    && debugStrongArea >= 0.008f) {
                // Dedicated far-subject lane: small distant motion often has tiny changed area.
                float farAssistFloor = Math.max(
                        motionPolicy.stopThresholdFromSensitivity(settings.getSensitivity()) + 0.02f,
                        startThreshold * 0.88f
                );
                float farAssistScore = Math.max(motionScore, Math.min(1f, farAssistFloor));
                if (farAssistScore > motionScore) {
                    action = motionStateMachine.onSignal(settings, new com.fadcam.motion.domain.model.MotionSignal(
                            nowMs,
                            farAssistScore,
                            true));
                    motionScore = farAssistScore;
                }
            }
            if (action == com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction.NONE
                    && motionStateMachine.getState() != com.fadcam.motion.domain.state.MotionSessionState.RECORDING
                    && !debugGlobalSuppressed
                    && motionOpenCvActive
                    && debugChangedArea >= 0.004f
                    && debugChangedArea <= 0.085f
                    && debugMeanDelta >= 0.007f
                    && (debugStrongArea >= 0.018f || debugMaxDelta >= 0.58f)
                    && rawMotionScore >= 0.06f) {
                // Edge-entry lane: catches partial face / hand / corner movement bursts.
                float edgeAssistFloor = Math.max(
                        motionPolicy.stopThresholdFromSensitivity(settings.getSensitivity()) + 0.03f,
                        startThreshold * 0.90f
                );
                float edgeAssistScore = Math.max(motionScore, Math.min(1f, edgeAssistFloor));
                if (edgeAssistScore > motionScore) {
                    action = motionStateMachine.onSignal(settings, new com.fadcam.motion.domain.model.MotionSignal(
                            nowMs,
                            edgeAssistScore,
                            personLikely));
                    motionScore = edgeAssistScore;
                }
            }
            if (action == com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction.NONE
                    && motionStateMachine.getState() != com.fadcam.motion.domain.state.MotionSessionState.RECORDING
                    && !debugGlobalSuppressed
                    && motionOpenCvActive
                    && personLikely
                    && personConfidence >= 0.66f
                    && debugMeanDelta >= 0.008f
                    && debugMaxDelta >= 0.48f
                    && (debugChangedArea >= 0.003f || debugStrongArea >= 0.010f)) {
                // Micro-entry lane: partial face/hand at edge should start quickly.
                float microEntryFloor = Math.max(
                        motionPolicy.stopThresholdFromSensitivity(settings.getSensitivity()) + 0.045f,
                        startThreshold * 0.94f
                );
                float microEntryScore = Math.max(motionScore, Math.min(1f, microEntryFloor));
                if (microEntryScore > motionScore) {
                    action = motionStateMachine.onSignal(settings, new com.fadcam.motion.domain.model.MotionSignal(
                            nowMs,
                            microEntryScore,
                            true));
                    motionScore = microEntryScore;
                }
            }
            if (action == com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction.NONE
                    && motionStateMachine.getState() != com.fadcam.motion.domain.state.MotionSessionState.RECORDING
                    && !debugGlobalSuppressed
                    && debugChangedArea >= 0.05f
                    && debugMeanDelta >= 0.010f
                    && debugStrongArea >= 0.020f
                    && personLikely) {
                // Assist far/low-contrast motion so starts are not missed when person is confirmed.
                float assistedFloor = Math.max(startThreshold * 0.84f,
                        motionPolicy.stopThresholdFromSensitivity(settings.getSensitivity()) + 0.015f);
                float assistedScore = Math.max(motionScore, Math.min(1f, assistedFloor));
                if (assistedScore > motionScore) {
                    action = motionStateMachine.onSignal(settings, new com.fadcam.motion.domain.model.MotionSignal(
                            nowMs,
                            assistedScore,
                            personLikely));
                    motionScore = assistedScore;
                }
            }
            if (action == com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction.NONE
                    && stateBefore == com.fadcam.motion.domain.state.MotionSessionState.IDLE
                    && personDetectedRaw
                    && personConfidence >= (debugGlobalSuppressed ? 0.78f : 0.60f)
                    && (!debugGlobalSuppressed || debugChangedArea < 0.45f)) {
                float boostedScore = Math.max(
                        motionScore,
                        startThreshold + (debugGlobalSuppressed ? 0.08f : 0.03f)
                );
                action = motionStateMachine.onSignal(settings, new com.fadcam.motion.domain.model.MotionSignal(
                        nowMs,
                        Math.min(1f, boostedScore),
                        true
                ));
                if (action != com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction.NONE) {
                    motionScore = boostedScore;
                    personDetected = true;
                }
            }
            score = motionScore; return action;
        }
        return null;
    }
}
