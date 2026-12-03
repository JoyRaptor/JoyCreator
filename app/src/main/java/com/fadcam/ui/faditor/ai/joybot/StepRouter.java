package com.fadcam.ui.faditor.ai.joybot;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Which model carries out one step of a Joybot request (BOT-4 "model routing per step"). Pure Java,
 * tested in StepRouterTest.
 *
 * <ul>
 *   <li>{@link Step#PLAN} and {@link Step#ACT}: the person's own model, always.</li>
 *   <li>{@link Step#LOOK}: a model that can see. A text-only own model borrows the free router's
 *       eyes for this step only (this is the rule the agent used inline before).</li>
 *   <li>{@link Step#WRAP}: everything worked and only the words are left: the person's optional
 *       cheap pick, if they set one.</li>
 * </ul>
 * Routing never costs more than the person's own pick: a cheap pick must be free, and nothing is
 * ever routed away from OpenRouter or away from a model that is already free.
 */
public final class StepRouter {
    private StepRouter() { }

    public enum Step { PLAN, ACT, LOOK, WRAP }

    static final String FREE_ROUTER = "openrouter/free";

    public static boolean isFree(@Nullable String id) {
        return id != null && (FREE_ROUTER.equals(id) || id.endsWith(":free"));
    }

    /**
     * @param own        the person's model for this request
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
}
