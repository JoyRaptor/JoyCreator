package com.fadcam.ui.faditor.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.SharedPreferencesManager;
import com.fadcam.ui.faditor.ai.joybot.StudioSettingsTalk;
import com.fadcam.ui.faditor.audio.AudioLatency;
import com.fadcam.ui.faditor.tools.DrawerPlace;
import com.fadcam.ui.faditor.tools.ObjectDrawer;

/** Does a {@link StudioSettingsTalk.Ask}: what Joybot says, and how to take it back. */
final class SettingsOrder {

    /** {@code undo} is null where nothing was changed here; {@code editor} is work only the Studio can do, else null. */
    static final class Done {
        @NonNull final String said;
        @Nullable final Runnable undo;
        @Nullable final String editor;
        Done(@NonNull String said, @Nullable Runnable undo, @Nullable String editor) {
            this.said = said;
            this.undo = undo;
            this.editor = editor;
        }
    }

    private SettingsOrder() {}

    @NonNull
    static Done apply(@NonNull Context c, @NonNull StudioSettingsTalk.Ask a, boolean project) {
        SharedPreferencesManager p = SharedPreferencesManager.getInstance(c);
        boolean on = "on".equals(a.value);
        switch (a.setting) {
            case SEE_THROUGH: {
                int was = ObjectDrawer.Kit.seeThroughPct(c);
                int want = a.value.startsWith("+") || a.value.startsWith("-")
                        ? was + Integer.parseInt(a.value.replace("+", "")) : number(a.value);
                ObjectDrawer.Kit.setSeeThroughPct(c, Math.max(ObjectDrawer.Kit.SEE_THROUGH_MIN,
                        Math.min(ObjectDrawer.Kit.SEE_THROUGH_MAX, want)));
                return new Done("Drawers are now " + ObjectDrawer.Kit.seeThroughPct(c) + "% see-through.",
                        () -> ObjectDrawer.Kit.setSeeThroughPct(c, was), null);
            }
            case WIDE: {
                String was = DrawerPlace.mode(c);
                DrawerPlace.setMode(c, a.value);
                String word = DrawerPlace.BESIDE.equals(a.value) ? "beside the picture"
                        : DrawerPlace.DROP.equals(a.value) ? "dropping down" : "automatic";
                return new Done("Drawers on wide screens are now " + word + ".", () -> DrawerPlace.setMode(c, was), null);
            }
            case SECOND_SIDE: {
                boolean was = DrawerPlace.split(c);
                DrawerPlace.setSplit(c, on);
                return new Done("A second drawer on the other side is " + a.value + ".", () -> DrawerPlace.setSplit(c, was), null);
            }
            case LEFT: {
                boolean was = DrawerPlace.left(c);
                DrawerPlace.setLeft(c, on);
                return new Done("Drawers are now on the " + (on ? "left" : "right") + ".", () -> DrawerPlace.setLeft(c, was), null);
            }
            case COLUMN: {
                boolean was = DrawerPlace.column(c);
                DrawerPlace.setColumn(c, on);
                return new Done("The tall column is " + a.value + ".", () -> DrawerPlace.setColumn(c, was), null);
            }
            case SAFE_ZONE: {
                boolean was = p.isFaditorSafeZoneOverlayEnabled();
                p.setFaditorSafeZoneOverlayEnabled(on);
                return new Done("The 9:16 safe zone guide is " + a.value + ".",
                        () -> p.setFaditorSafeZoneOverlayEnabled(was), "safezone");
            }
            case TRANSCRIBE: {
                boolean was = p.isFaditorAskToTranscribeEnabled();
                p.setFaditorAskToTranscribeEnabled(on);
                return new Done(on ? "I'll ask to transcribe new videos." : "I'll stop asking to transcribe new videos.",
                        () -> p.setFaditorAskToTranscribeEnabled(was), null);
            }
            case LAYERS_AFTER: {
                String was = p.getStudioRippleCheckChoice();
                p.setStudioRippleCheckChoice(a.value);
                return new Done("MOVE".equals(a.value) ? "After a length change, layers will move with it."
                        : "LEAVE".equals(a.value) ? "After a length change, layers will stay where they are."
                        : "After a length change, I'll ask about the layers.", () -> p.setStudioRippleCheckChoice(was), null);
            }
            case ORPHANS: {
                String was = p.getFaditorOrphanAnchorPolicy();
                p.setFaditorOrphanAnchorPolicy(a.value);
                return new Done("reanchor".equals(a.value) ? "Objects on a clip you delete will be kept."
                        : "delete".equals(a.value) ? "Objects on a clip you delete will go with it."
                        : "When you delete a clip with objects on it, I'll ask.", () -> p.setFaditorOrphanAnchorPolicy(was), null);
            }
            case IN_STEP: {
                String was = com.fadcam.ui.faditor.audio.live.LiveLanesSetting.mode(c);
                com.fadcam.ui.faditor.audio.live.LiveLanesSetting.setMode(c, a.value);
                return new Done("Preview in step is " + ("auto".equals(a.value) ? "automatic: I use it when a project has many sounds."
                        : on ? "on, for every project." : "off: the preview plays as it did before."),
                        () -> com.fadcam.ui.faditor.audio.live.LiveLanesSetting.setMode(c, was), "instep");
            }
            case OVERLAP:
                if (!project) return needsProject();
                return new Done("Clips " + (on ? "overlap" : "no longer overlap")
                        + " at transitions in this project.", null, "overlap:" + on);
            case WAVEFORM:
                if (!project) return needsProject();
                return new Done("Opening the waveform visualizer.", null, "waveform");
            case SOUND_DELAY:
                if ("open".equals(a.value)) {
                    return project ? new Done("Opening this phone's sound delay.", null, "avsync") : needsProject();
                }
                int was = AudioLatency.userOffsetMs(c);
                AudioLatency.setUserOffsetMs(c, number(a.value));
                return new Done("This phone's sound delay is now " + AudioLatency.userOffsetMs(c) + " ms.",
                        () -> AudioLatency.setUserOffsetMs(c, was), null);
            default:
                if (!project) return needsProject();
                return new Done("The Studio will ask you before it copies this project's files into it.",
                        null, "selfcontained");
        }
    }

    @NonNull
    private static Done needsProject() {
        return new Done("Open a project first: that one belongs to the project in front of you.", null, null);
    }

    private static int number(@NonNull String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {   // more digits than a number holds: the largest that is clamped
            return s.startsWith("-") ? -10_000 : 10_000;
        }
    }
}
