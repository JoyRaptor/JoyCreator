package com.fadcam.motion.domain.trigger;

/**
 * When the camera recorder records (SHELL-51): all the time, only while something moves, or only while
 * something is heard. Stored as two switches so the older Smart Detection screen's motion switch keeps
 * meaning "on motion". Plain Java.
 */
public enum CaptureTrigger {
    ALWAYS, MOTION, SOUND;

    public static CaptureTrigger of(boolean motionSwitch, boolean soundSwitch) {
        if (motionSwitch) return MOTION;
        return soundSwitch ? SOUND : ALWAYS;
    }

    public boolean motionSwitch() {
        return this == MOTION;
    }

    public boolean soundSwitch() {
        return this == SOUND;
    }
}
