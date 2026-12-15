package com.fadcam.ui.faditor.player;

import androidx.annotation.Nullable;

/**
 * STU-8d (B-1, the engine switch): a project becomes able to play on the gapless engine while the old single-clip
 * player is in charge (a reversed clip's bake lands, an edit takes the last transition out). The engine takes over,
 * and this says how.
 *
 * <p>Before, the old player was left as it was. It kept playing under the engine, out of sight but with its sound,
 * and from then on pause reached only the engine (the owner's "pause ignored" and "plays on after pause", 12-12 and
 * 12-13). With no place to resume from, the engine also sat at the start of the film. Now the old player always
 * stops; the engine goes on from the clip and moment the old player was on, and plays on only if it was playing.</p>
 *
 * <p>Pure: no Android types ({@code tools/jvm-harness/EngineHandoverTest}).</p>
 */
public final class EngineHandover {
    private EngineHandover() { }

    /** Where the engine starts and whether it plays. The old player always stops. */
    public static final class Plan {
        @Nullable public final String homeClipId;
        public final long homeMs;
        public final boolean play;
        public final boolean stopOldPlayer;

        Plan(@Nullable String homeClipId, long homeMs, boolean play, boolean stopOldPlayer) {
            this.homeClipId = homeClipId;
            this.homeMs = homeMs;
            this.play = play;
            this.stopOldPlayer = stopOldPlayer;
        }
    }

    /**
     * @param fromOldPlayer   the engine is new: the old single-clip player was in charge until now
     * @param oldPlaying      the old player was playing (it meant to play and had not reached the end)
     * @param oldClipId       the clip the old player had loaded, or null
     * @param oldMs           where in that clip it was (media ms from the in-point)
     * @param askedClipId     where the caller asked to resume, or null for "where the engine is"
     * @param askedMs         the caller's position in that clip
     * @param askedPlay       whether the caller asked to play after the rebuild
     */
    public static Plan plan(boolean fromOldPlayer, boolean oldPlaying, @Nullable String oldClipId, long oldMs,
                            @Nullable String askedClipId, long askedMs, boolean askedPlay) {
        if (!fromOldPlayer) return new Plan(askedClipId, askedMs, askedPlay, false);
        if (askedClipId != null) return new Plan(askedClipId, askedMs, askedPlay || oldPlaying, true);
        return new Plan(oldClipId, Math.max(0L, oldMs), askedPlay || oldPlaying, true);
    }

    /** The rule before the fix, kept for the test's control: the caller's word only, the old player left alone. */
    public static Plan oldPlan(boolean fromOldPlayer, boolean oldPlaying, @Nullable String oldClipId, long oldMs,
                               @Nullable String askedClipId, long askedMs, boolean askedPlay) {
        return new Plan(askedClipId, askedMs, askedPlay, false);
    }
}
