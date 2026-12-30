package cc.joycreator.watch;

import com.fadcam.motion.domain.detector.MotionDebugInfoProvider;
import com.fadcam.motion.domain.detector.MotionDetector;
import com.fadcam.motion.domain.model.MotionSettings;
import com.fadcam.motion.domain.model.MotionSignal;
import com.fadcam.motion.domain.model.MotionTriggerMode;
import com.fadcam.motion.domain.policy.MotionPolicy;
import com.fadcam.motion.domain.state.MotionSessionState;
import com.fadcam.motion.domain.state.MotionStateMachine;
import com.fadcam.motion.domain.state.MotionStateMachine.TransitionAction;
import java.nio.ByteBuffer;

/**
 * FadCam's, kept only to compare against: the old decision as it stands inside RecordingService.processMotionFrame (the smoothing
 * and the five ways a seen person helps a take begin), over the app's real old detector, rules and state machine. It cannot be run
 * where it lives, because that is a running Android service. Goes when the old motion code goes; nothing of ours is built on it.
 * The person finder itself is not here (it needs a phone): how sure it is of a person is handed in. Plain Java: the PC test
 * (tools/jvm-harness/run-watcholdnew.sh) compiles this very file, and the phone test uses it too.
 */
public final class OldGlue {
    private final MotionDetector detector;
    private final MotionPolicy policy = new MotionPolicy();
    private final MotionStateMachine machine = new MotionStateMachine(policy);
    private final MotionSettings settings;
    /** True when the detector is the OpenCV one: its numbers are raised by a third, and one more way to begin is open. */
    private final boolean openCv;
    private float ema = Float.NaN;
    private int personHits;
    private long personLikelyUntil;
    /** The smoothed amount of movement after the last look. */
    public float score;

    public OldGlue(MotionDetector detector, boolean openCv, int easily, int lastMs, int tailMs) {
        this.detector = detector;
        this.openCv = openCv;
        settings = new MotionSettings(true, MotionTriggerMode.ANY_MOTION, easily, 6, lastMs, tailMs, 0, false);
    }

    public boolean films() {
        return machine.getState() == MotionSessionState.RECORDING || machine.getState() == MotionSessionState.POST_ROLL;
    }

    public TransitionAction look(ByteBuffer luma, int w, int h, int row, int pixel, float person, long now) {
        return decide(detector.detectScore(luma, w, h, row, pixel), person, now);
    }

    /** @param person how sure the finder is of a person in this look, 0 when none */
    public TransitionAction decide(float raw, float person, long now) {
        if (openCv) raw = Math.min(1f, raw * 1.35f);
        ema = Float.isNaN(ema) ? raw : (raw >= ema ? 0.72f : 0.34f) * raw + (1f - (raw >= ema ? 0.72f : 0.34f)) * ema;
        float s = ema;
        boolean personRaw = person >= 0.24f;
        personHits = personRaw ? personHits + 1 : Math.max(0, personHits - 1);
        boolean personSeen = personRaw && personHits >= 2;
        if (personRaw && person >= 0.62f) personLikelyUntil = now + 2500L;
        if (!personSeen && personHits >= 2 && person >= 0.55f) personSeen = true;
        boolean likely = personSeen || personRaw && person >= 0.70f || now <= personLikelyUntil;
        float area = 0, strong = 0, mean = 0, most = 0;
        boolean all = false;
        if (detector instanceof MotionDebugInfoProvider) {
            MotionDebugInfoProvider d = (MotionDebugInfoProvider) detector;
            area = d.getLastChangedAreaRatio();
            strong = d.getLastStrongAreaRatio();
            mean = d.getLastMeanDelta();
            most = d.getLastMaxDelta();
            all = d.isLastGlobalMotionSuppressed();
        }
        MotionSessionState before = machine.getState();
        float start = policy.startThresholdFromSensitivity(settings.getSensitivity());
        float stop = policy.stopThresholdFromSensitivity(settings.getSensitivity());
        TransitionAction a = machine.onSignal(settings, new MotionSignal(now, s, personSeen));
        // A far person: little changes, but surely somebody.
        if (open(a) && !all && likely && person >= 0.70f && area >= 0.008f && mean >= 0.005f && strong >= 0.008f) {
            float f = Math.max(s, Math.min(1f, Math.max(stop + 0.02f, start * 0.88f)));
            if (f > s) {
                a = machine.onSignal(settings, new MotionSignal(now, f, true));
                s = f;
            }
        }
        // Something at the edge (OpenCV only).
        if (open(a) && !all && openCv && area >= 0.004f && area <= 0.085f && mean >= 0.007f && (strong >= 0.018f || most >= 0.58f) && raw >= 0.06f) {
            float f = Math.max(s, Math.min(1f, Math.max(stop + 0.03f, start * 0.90f)));
            if (f > s) {
                a = machine.onSignal(settings, new MotionSignal(now, f, likely));
                s = f;
            }
        }
        // A face or hand coming in (OpenCV only).
        if (open(a) && !all && openCv && likely && person >= 0.66f && mean >= 0.008f && most >= 0.48f && (area >= 0.003f || strong >= 0.010f)) {
            float f = Math.max(s, Math.min(1f, Math.max(stop + 0.045f, start * 0.94f)));
            if (f > s) {
                a = machine.onSignal(settings, new MotionSignal(now, f, true));
                s = f;
            }
        }
        // A person in low contrast.
        if (open(a) && !all && area >= 0.05f && mean >= 0.010f && strong >= 0.020f && likely) {
            float f = Math.max(s, Math.min(1f, Math.max(start * 0.84f, stop + 0.015f)));
            if (f > s) {
                a = machine.onSignal(settings, new MotionSignal(now, f, likely));
                s = f;
            }
        }
        // A person seen while waiting.
        if (a == TransitionAction.NONE && before == MotionSessionState.IDLE && personRaw && person >= (all ? 0.78f : 0.60f) && (!all || area < 0.45f)) {
            float f = Math.max(s, start + (all ? 0.08f : 0.03f));
            a = machine.onSignal(settings, new MotionSignal(now, Math.min(1f, f), true));
            if (a != TransitionAction.NONE) s = f;
        }
        score = s;
        return a;
    }

    private boolean open(TransitionAction a) {
        return a == TransitionAction.NONE && machine.getState() != MotionSessionState.RECORDING;
    }
}
