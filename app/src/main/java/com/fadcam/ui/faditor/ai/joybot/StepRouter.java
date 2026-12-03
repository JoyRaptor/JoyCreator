package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * BOT-4 per-step model routing: a cheap model for the simple steps, a seeing one for a step that
 * looks at a picture, a strong one for the first step of a job (where the plan is made).
 * Pure Java (tested in StepRouterTest, no Android).
 *
 * <p>The person chooses the three models (all optional). With none chosen every step uses their
 * own pick, exactly as before. A routed step can only ever fall back to the person's own model,
 * never to something dearer that they did not pick.</p>
 */
public final class StepRouter {

    private StepRouter() {}

    /** What kind of step this is. */
    public enum Role {
        /** The first step of a job: read the ask, plan, choose the tools. */
        PLAN("Planning", "The first step of a job, where Joybot works out what to do. Pick your strongest model."),
        /** A step that carries on after a tool ran: run the next tool, say it is done. */
        QUICK("Quick steps", "The steps after the first, which mostly run a tool and report. Pick a cheap, fast model."),
        /** A step that looks at a picture. */
        LOOK("Looking", "A step that looks at a picture or a frame. Pick a model that sees.");

        public final String label;
        public final String hint;
        Role(String label, String hint) { this.label = label; this.hint = hint; }
    }

    /** The role of a step. A picture always wins: only a seeing model can do it. */
    @NonNull
    public static Role roleOf(int round, boolean picture) {
        if (picture) return Role.LOOK;
        return round == 0 ? Role.PLAN : Role.QUICK;
    }

    /**
     * The model for this step. {@code chosen} is the person's model for the role (null or blank
     * = none); {@code own} is their main pick. A blank choice, or the free router standing in
     * for a dead model ({@code fellBack}), keeps {@code own}.
     */
    @NonNull
    public static String pick(@Nullable String chosen, @NonNull String own, boolean fellBack) {
        if (fellBack) return own;
        if (chosen == null) return own;
        String c = chosen.trim();
        return c.isEmpty() ? own : c;
    }

    /** A one-line description of the routing, for the chat's model row and the dialog. */
    @NonNull
    public static String summary(@Nullable String plan, @Nullable String quick, @Nullable String look) {
        int n = (blank(plan) ? 0 : 1) + (blank(quick) ? 0 : 1) + (blank(look) ? 0 : 1);
        if (n == 0) return "One model for every step";
        return n + (n == 1 ? " step uses" : " steps use") + " a model of your choice";
    }

    private static boolean blank(@Nullable String s) { return s == null || s.trim().isEmpty(); }
}
