package com.fadcam.ui.faditor.audio.bus;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.fadcam.ui.faditor.export.StemPlan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * W1-P020: how ONE export composition treats sound groups. Pure Java; {@code ExportManager}
 * builds one per composition and asks it, per source (a lane id or {@link AudioGroups#FILM}):
 *
 * <ul>
 *   <li>{@link #includes}: is this source in this file at all (stem filtering, group-aware);</li>
 *   <li>{@link #sourceGain}: the gain the source gets on its own, before mixing;</li>
 *   <li>{@link #sumGroup}: whose chain runs on this composition's SUM (a group's own pass);</li>
 *   <li>{@link #submixGroups}: in the normal mix, which groups arrive as one pre-rendered
 *       sub-mix instead of as their members.</li>
 * </ul>
 *
 * <p><b>Why a pre-rendered sub-mix.</b> Media3 mixes every sequence of a {@code Composition} in
 * one step; an effect can sit on an item or on the whole composition, never on a subset of
 * sequences. A group's echo or room must hear the SUM of its members (per-lane copies would
 * restart at every clip, cut each lane's tail on its own and bend each lane separately through
 * the soft limiter), so a group with a switched-on card is rendered first as its own audio-only
 * pass: the group's members only, mixed, then {@link AudioGroupChain} as the composition's
 * effects. That is exactly the group's STEM, so the stems export and the sub-mix are one path.
 * The normal mix then plays that file as one more lane and leaves the members out.</p>
 *
 * <p>A group with no switched-on card (volume or mute only) needs no pass: a gain is linear, so
 * each member turned down by g sums to the group turned down by g, and the member simply gets
 * the group's gain ({@link #sourceGain}). With no groups every answer is 1 / included / none,
 * which is the composition built before groups existed.</p>
 */
public final class AudioBusPlan {

    @NonNull private final AudioGroups groups;
    @Nullable private final String stem;

    private AudioBusPlan(@Nullable AudioGroups groups, @Nullable String stem) {
        this.groups = groups != null ? groups : new AudioGroups();
        this.stem = stem;
    }

    /** {@code stem} null = the normal mix, else a stem key ({@link StemPlan}). */
    @NonNull
    public static AudioBusPlan of(@Nullable AudioGroups groups, @Nullable String stem) {
        return new AudioBusPlan(groups, stem);
    }

    /** No source is routed to a live group: the plan without groups. */
    public boolean isInert() {
        for (AudioGroup g : groups.groups()) if (!groups.members(g.id).isEmpty()) return false;
        return true;
    }

    /** The live group {@code source} is routed to, or null. */
    @Nullable
    public String groupIdOf(@NonNull String source) {
        AudioGroup g = groups.groupOf(source);
        return g == null ? null : g.id;
    }

    /** Whether {@code source} belongs in this file (the stems rule, made group-aware). */
    public boolean includes(@NonNull String source) {
        if (stem != null) {
            return AudioGroups.FILM.equals(source)
                    ? StemPlan.takesFilm(stem, groupIdOf(source))
                    : StemPlan.takesLane(stem, source, groupIdOf(source));
        }
        return sourceGain(source) > 0f;
    }

    /**
     * The gain a source gets on its own in this composition. 1 when routed nowhere, and 1 in a
     * group's own pass (the group's volume runs once there, on the sum). In the normal mix: the
     * group's gain for a gain-only group, 0 for a muted group, and 0 for a group heard as a
     * pre-rendered sub-mix (the source is in that file instead).
     */
    public float sourceGain(@NonNull String source) {
        if (stem != null) return 1f;
        AudioGroup g = groups.groupOf(source);
        if (g == null) return 1f;
        if (g.needsSubmix()) return 0f;
        return g.gain();
    }

    /** The group whose chain runs on this composition's sum: the group of a group stem, else null. */
    @Nullable
    public AudioGroup sumGroup() {
        return groups.get(StemPlan.groupIdOf(stem));
    }

    /**
     * The groups the NORMAL mix needs rendered first, in group order: a switched-on card, not
     * muted, and at least one source routed to it. Empty for a stem (a stem never nests one).
     */
    @NonNull
    public List<AudioGroup> submixGroups() {
        if (stem != null) return Collections.emptyList();
        List<AudioGroup> out = new ArrayList<>();
        for (AudioGroup g : groups.groups()) {
            if (g.needsSubmix() && !groups.members(g.id).isEmpty()) out.add(g);
        }
        return out;
    }

    /** The groups as the stems plan takes them ({@code StemPlan.create}, with {@link AudioGroups#routes()}). */
    @NonNull
    public static List<StemPlan.Group> stemGroups(@Nullable AudioGroups groups) {
        List<StemPlan.Group> out = new ArrayList<>();
        if (groups == null) return out;
        for (AudioGroup g : groups.groups()) out.add(new StemPlan.Group(g.id, g.getName(), g.isMuted()));
        return out;
    }

    /** group id -> stem key of its sub-mix pass, for {@link #submixGroups()}. */
    @NonNull
    public Map<String, String> submixStemKeys() {
        Map<String, String> out = new LinkedHashMap<>();
        for (AudioGroup g : submixGroups()) out.put(g.id, StemPlan.groupKey(g.id));
        return out;
    }
}
