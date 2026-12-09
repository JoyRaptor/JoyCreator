package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Which model carries out one step of a Joybot request (BOT-4 "model routing per step"). Pure Java,
 * tested in StepRouterTest.
 *
 * <ul>
 *   <li>{@link Step#PLAN} and {@link Step#ACT}: the model the person chose for that kind of step,
 *       else their own model.</li>
 *   <li>{@link Step#LOOK}: a model that can see. A text-only model borrows the free router's eyes
 *       for this step only (this is the rule the agent used inline before).</li>
 *   <li>{@link Step#WRAP}: everything worked and only the words are left: the person's optional
 *       cheap pick, if they set one.</li>
 * </ul>
 * The person can choose a model per {@link Role} in the "Models for each step" sheet; a role left
 * blank uses their own pick. Routing never costs more than the person's own pick: a cheap pick must
 * be free, and nothing is ever routed away from OpenRouter or away from a model that is already
 * free.
 */
public final class StepRouter {
    private StepRouter() { }

    public enum Step { PLAN, ACT, LOOK, WRAP }

    /** What kind of step this is, as the person sees it in the "Models for each step" sheet. */
    public enum Role {
        /** The first step of a job: read the ask, plan, choose the tools. */
        PLAN("Planning", "The first step of a job, where Joybot works out what to do. Pick your strongest model."),
        /** A step that carries on after the first: run the next tool, say it is done. */
        QUICK("Quick steps", "The steps after the first, which mostly run a tool and report. Pick a cheap, fast model."),
        /** A step that looks at a picture. */
        LOOK("Looking", "A step that looks at a picture or a frame. Pick a model that sees.");

        public final String label;
        public final String hint;
        Role(String label, String hint) { this.label = label; this.hint = hint; }
    }

    static final String FREE_ROUTER = "openrouter/free";

    public static boolean isFree(@Nullable String id) {
        return id != null && (FREE_ROUTER.equals(id) || id.endsWith(":free"));
    }

    /**
     * The kind of step a round of a request is. A picture always looks; the first round plans (the
     * person's Planning model, BOT-4); a later round with nothing failed or waiting only wraps up;
     * anything else acts.
     */
    @NonNull
    public static Step stepOf(boolean picture, int round, boolean wrapReady) {
        if (picture) return Step.LOOK;
        if (round == 0) return Step.PLAN;
        return wrapReady ? Step.WRAP : Step.ACT;
    }

    /** The role of a step: a picture always wins, only a seeing model can do it. */
    @NonNull
    public static Role roleOf(int round, boolean picture) {
        if (picture) return Role.LOOK;
        return round == 0 ? Role.PLAN : Role.QUICK;
    }

    /** The role a {@link Step} belongs to, for looking up the model the person chose. */
    @NonNull
    public static Role roleFor(@NonNull Step step) {
        switch (step) {
            case LOOK: return Role.LOOK;
            case PLAN: return Role.PLAN;
            default:   return Role.QUICK;   // ACT and WRAP are the everyday steps
        }
    }

    /**
     * @param own        the person's model for this request (or the model they chose for this role)
     * @param openRouter true when the service is OpenRouter (only it has a free router)
     * @param ownBlind   true when the own model is known not to take pictures
     * @param cheap      the person's cheap pick, or null
     */
    @NonNull
    public static String pick(@NonNull String own, @NonNull Step step, boolean openRouter,
                              boolean ownBlind, @Nullable String cheap) {
        if (!openRouter || isFree(own) && step != Step.WRAP) return own;
        switch (step) {
            case LOOK:
                return ownBlind ? FREE_ROUTER : own;
            case WRAP:
                return !isFree(own) && cheap != null && !cheap.isEmpty() && isFree(cheap) ? cheap : own;
            default:
                return own;
        }
    }

    /** A one-line description of the routing, for the "Models for each step" sheet. */
    @NonNull
    public static String summary(@Nullable String plan, @Nullable String quick, @Nullable String look) {
        int n = (blank(plan) ? 0 : 1) + (blank(quick) ? 0 : 1) + (blank(look) ? 0 : 1);
        if (n == 0) return "One model for every step";
        return n + (n == 1 ? " step uses" : " steps use") + " a model of your choice";
    }

    private static boolean blank(@Nullable String s) { return s == null || s.trim().isEmpty(); }
}
