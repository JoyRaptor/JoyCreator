package com.fadcam.ui.faditor.ai.joybot.his;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * A room asks this right before Joybot presses its Undo: the step on top, whether Joybot made it (null = the room can't tell), and its name. False =
 * leave it (the person has not yet agreed to lose a change of their own).
 */
public interface WhoseStep {
    boolean may(@NonNull Object step, @Nullable Boolean his, @Nullable String what);
}
