package com.fadcam.ui.faditor.ai.joybot;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The revision guard's picture of a room's own work (BOT3-c), for rooms whose work is not a Studio project:
 * JoyBrush's drawing (layers, boards, frames, the painted-on layer's line count) and VisLab's look on screen (its id and
 * the ids and order of its layers). Like {@link RevisionGuard#digest}, structure only: a stroke of paint or a slider nudge
 * does not stop Joybot, a layer added, removed or re-ordered (or a line drawn that "last 2 lines" would now pick) does.
 * Null = nothing to check (the room isn't open, or didn't answer); never a reason to stop.
 */
public final class RoomShape {

    private RoomShape() {}

    /** Whether this room's work has a shape to guard. */
    public static boolean guarded(@NonNull IdeaEngine.Room room) {
        return room == IdeaEngine.Room.JOYBRUSH || room == IdeaEngine.Room.VISLAB;
    }

    /** The shape now. Blocking (JoyBrush answers on its UI thread); call off the main thread. */
    @Nullable
    public static String now(@NonNull Context app, @NonNull IdeaEngine.Room room) {
        try {
            if (room == IdeaEngine.Room.JOYBRUSH) {
                return cc.joycreator.joybrush.android.JoybotHands.isOpen()
                        ? cc.joycreator.joybrush.android.JoybotHands.shape() : null;
            }
            if (room == IdeaEngine.Room.VISLAB) {
                return RevisionGuard.digest(com.fadcam.vislab.room.VisLabSession.get(app).currentLookJson());
            }
        } catch (Throwable t) {
            // A room that can't answer is not a reason to stop Joybot.
        }
        return null;
    }

    /**
     * The shape once the room has settled after one of Joybot's own steps: a canvas may finish applying a step a moment
     * after the tool answered, and reading too early would make Joybot's NEXT step look like someone else's change.
     */
    @Nullable
    public static String settled(@NonNull Context app, @NonNull IdeaEngine.Room room) {
        String last = now(app, room);
        for (int i = 0; i < 3 && last != null; i++) {
            try {
                Thread.sleep(200L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return last;
            }
            String again = now(app, room);
            if (last.equals(again)) return last;
            last = again;
        }
        return last;
    }

    /** What the model is told when a step is held back, with the read that brings it up to date. */
    @NonNull
    public static String refusal(@NonNull IdeaEngine.Room room) {
        if (room == IdeaEngine.Room.JOYBRUSH) {
            return "Error: The drawing changed while I was working (its layers, frames or lines), so I stopped before"
                    + " changing it. Read it again (joybrush_describe), then carry on from what it shows now.";
        }
        if (room == IdeaEngine.Room.VISLAB) {
            return "Error: The look changed while I was working (another look, or its layers moved), so I stopped"
                    + " before changing it. Read it again (vislab_describe), then carry on from what it shows now.";
        }
        return RevisionGuard.REFUSAL;
    }
}
