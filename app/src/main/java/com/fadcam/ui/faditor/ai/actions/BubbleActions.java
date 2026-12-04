package com.fadcam.ui.faditor.ai.actions;

import android.Manifest;
import android.content.Intent;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;

import com.fadcam.fadrec.ui.FloatingWebcamService;
import com.fadcam.ui.faditor.ai.AIChatState;
import com.fadcam.ui.faditor.ai.actions.ActionSpec.Effect;
import com.fadcam.ui.faditor.ai.joybot.CaptureRules;

/**
 * The floating camera bubble from Joybot (BOT-A29): show, hide, shrink, grow and move to a corner,
 * through the same service the screen recorder's floating menu starts. Rules in {@link CaptureRules}.
 */
final class BubbleActions {
    private BubbleActions() { }

    private static final java.util.List<String> STEPS = java.util.Arrays.asList(
            "status", "show", "hide", "shrink", "grow", "top_left", "top_right", "bottom_left", "bottom_right");

    static void register(@NonNull ActionRegistry<AppCtx> r) {
        r.add(ActionSpec.of("camera_bubble", "Show, hide, size or move the floating camera bubble")
                .help("The camera window that floats over everything, used while recording the screen."
                        + " step: status, show, hide, shrink (to a dot), grow, or a corner to move it to."
                        + " Showing it turns the camera on, so only when the person asked in their own words;"
                        + " the camera permission and drawing over other apps are theirs to allow.")
                .wing("APP", "capture").effect(Effect.EDIT)
                .where("Capture › Screen › the floating menu › Webcam")
                .choice("step", true, "What to do", STEPS)
                .build(), BubbleActions::run);
    }

    @NonNull
    private static ActionResult run(@NonNull AppCtx ctx, @NonNull Args a) throws ActionError {
        String step = a.choice("step", STEPS);
        boolean shown = FloatingWebcamService.isRunning;
        boolean overlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(ctx.app);
        switch (CaptureRules.decideBubble(step, shown, overlay,
                CaptureActions.granted(ctx, Manifest.permission.CAMERA), AIChatState.liveAsk)) {
            case STATUS:
                return ActionResult.unchanged(shown ? "The camera bubble is showing." : "The camera bubble is hidden.");
            case NOT_ASKED:
                throw new ActionError("Only you can turn the camera on.\nNot done: the person's own words didn't ask"
                        + " for the camera bubble. Ask them whether to show it.");
            case NO_OVERLAY:
                throw new ActionError("Joy Creator isn't allowed to draw over other apps yet.\nNot done: only the person"
                        + " can switch that on; offer to open Capture (open_room record).");
            case NO_PERMISSION:
                throw new ActionError("Joy Creator isn't allowed the camera yet.\nNot done: only the person can allow"
                        + " it; offer to open Capture (open_room record), where Android asks.");
            case WRONG_STATE:
                throw new ActionError(shown ? "The camera bubble is already showing." : "The camera bubble isn't showing.");
            case UNKNOWN:
                throw new ActionError("step is " + String.join(", ", STEPS) + ".");
            default:
                break;
        }
        Intent bubble = new Intent(ctx.app, FloatingWebcamService.class);
        if ("show".equals(step)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.app.startForegroundService(bubble);
            else ctx.app.startService(bubble);
            return done("The camera bubble is up.");
        }
        if ("hide".equals(step)) {
            ctx.app.stopService(bubble);
            return done("The camera bubble is gone.");
        }
        ctx.app.startService(bubble.setAction(FloatingWebcamService.ACTION_PLACE)
                .putExtra(FloatingWebcamService.EXTRA_PLACE, step));
        return done("shrink".equals(step) ? "Bubble shrunk." : "grow".equals(step) ? "Bubble back to size."
                : "Bubble moved.");
    }

    @NonNull
    private static ActionResult done(@NonNull String said) {
        return ActionResult.changed(said, new java.util.ArrayList<>());
    }
}
